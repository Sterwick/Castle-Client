package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * ANGLE enforces a small varying budget on some WebGL2 backends (as low as 15
 * vectors). Photon's deferred4 declares 52 flat float components plus the
 * screen-space uv, which exceeds it. When the declared varyings do not fit,
 * this packer flattens the float varyings into tightly packed vec4 arrays and
 * rebuilds them in the fragment shader. It is lossless and keeps the flat /
 * smooth interpolation group of every varying.
 */
public final class ShaderVaryingPacker {

	private static final int DEFAULT_VARYING_BUDGET = 15;
	private static final String COMPONENTS = "xyzw";

	private static final java.util.regex.Pattern VARYING_DECL = java.util.regex.Pattern.compile(
		"(?m)^[ \\t]*((?:(?:flat|smooth|noperspective|centroid|invariant|highp|mediump|lowp)\\s+)*)"
		+ "(in|out)\\s+([A-Za-z_]\\w*)\\s+([A-Za-z_]\\w*)\\s*(\\[[^\\]]*\\])?\\s*;");
	private static final java.util.regex.Pattern MAIN_BODY = java.util.regex.Pattern.compile(
		"(?m)^[ \\t]*void\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{");
	private static final java.util.regex.Pattern PRECISION_LINE = java.util.regex.Pattern.compile(
		"(?m)^precision[^\\n]*\\n");
	private static final java.util.regex.Pattern VERSION_LINE = java.util.regex.Pattern.compile(
		"(?m)^#version[^\\n]*\\n");

	private ShaderVaryingPacker() {
	}

	/**
	 * Returns {vertex, fragment}, packed only when their varyings exceed the
	 * supplied budget. A non-positive budget uses the WebGL2 minimum of 15.
	 */
	public static String[] pack(final String vertex, final String fragment, final int requestedBudget) {
		String[] result = { vertex, fragment };
		int budget = requestedBudget > 0 ? Math.min(requestedBudget, DEFAULT_VARYING_BUDGET)
			: DEFAULT_VARYING_BUDGET;

		List<Varying> vertexVaryings = collectVaryings(vertex, true);
		List<Varying> fragmentVaryings = collectVaryings(fragment, false);
		int vertexRows = estimateRows(vertexVaryings);
		// ANGLE also spends a varying row on the built-in fragment inputs
		// (gl_FragCoord/gl_PointCoord). Packs such as MakeUp use gl_FragCoord in
		// gbuffers_water, so ignoring it packs to exactly the limit and the link
		// still fails with "Could not pack varying gl_FragCoord".
		int fragmentRows = estimateRows(fragmentVaryings) + builtinFragmentRows(fragment);
		if (Math.max(vertexRows, fragmentRows) <= budget) {
			return result;
		}

		// If a shader still does not fit, drop varying components the fragment
		// never reads (for example MakeUp's water shader reads only lmcoord.y and
		// worldposition.xyz). This is lossless for the fragment and keeps the
		// vertex-side value alive in a local so vertex maths is unchanged.
		String[] shrunk = shrinkVaryings(vertex, fragment);
		if (shrunk != null) {
			return pack(shrunk[0], shrunk[1], requestedBudget);
		}

		Map<String, Varying> union = new TreeMap<>();
		for (Varying varying : vertexVaryings) {
			if (varying.packable) {
				union.put(varying.name, varying);
			}
		}
		for (Varying varying : fragmentVaryings) {
			if (varying.packable && !union.containsKey(varying.name)) {
				union.put(varying.name, varying);
			}
		}
		if (union.isEmpty()) {
			return result;
		}

		int flatComponents = 0;
		int smoothComponents = 0;
		int flatCurrentRows = 0;
		int smoothCurrentRows = 0;
		for (Varying varying : union.values()) {
			varying.offset = varying.flat ? flatComponents : smoothComponents;
			if (varying.flat) {
				flatComponents += varying.totalComponents();
				flatCurrentRows += varying.rows();
			} else {
				smoothComponents += varying.totalComponents();
				smoothCurrentRows += varying.rows();
			}
		}
		int flatRows = ceilDiv(flatComponents, 4);
		int smoothRows = ceilDiv(smoothComponents, 4);
		int otherRows = Math.max(0,
			Math.max(vertexRows - flatCurrentRows - smoothCurrentRows,
				fragmentRows - flatCurrentRows - smoothCurrentRows));

		boolean packFlat = flatComponents > 0 && flatRows < flatCurrentRows;
		boolean packSmooth = false;
		int postRows = (packFlat ? flatRows : flatCurrentRows) + smoothCurrentRows + otherRows;
		if (postRows > budget && smoothComponents > 0 && smoothRows < smoothCurrentRows) {
			packSmooth = true;
		}
		if (!packFlat && !packSmooth) {
			return result;
		}

		result[0] = apply(vertex, true, vertexVaryings, union, packFlat, packSmooth);
		result[1] = apply(fragment, false, fragmentVaryings, union, packFlat, packSmooth);
		return result;
	}

	private static String[] shrinkVaryings(String vertex, String fragment) {
		boolean changed = false;
		while (true) {
			List<Varying> fragmentVaryings = collectVaryings(fragment, false);
			List<Varying> vertexVaryings = collectVaryings(vertex, true);
			Varying fragmentVarying = null;
			Varying vertexVarying = null;
			boolean[] used = null;
			for (Varying f : fragmentVaryings) {
				if (!f.packable || f.arraySize != 1 || !isScalarOrVector(f.type)) {
					continue;
				}
				Varying v = findVarying(vertexVaryings, f.name);
				if (v == null || !v.type.equals(f.type)) {
					continue;
				}
				boolean[] mask = new boolean[f.components];
				if (!markFragmentUses(fragment, f, mask)) {
					continue;
				}
				int kept = countUsed(mask);
				if (kept == 0 || kept == f.components) {
					continue;
				}
				fragmentVarying = f;
				vertexVarying = v;
				used = mask;
				break;
			}
			if (fragmentVarying == null) {
				break;
			}
			int[] keptIndices = usedIndices(used);
			String newType = keptIndices.length == 1 ? "float" : "vec" + keptIndices.length;
			String swizzle = swizzleOf(keptIndices);
			fragment = shrinkFragmentVarying(fragment, fragmentVarying, keptIndices, newType);
			vertex = shrinkVertexVarying(vertex, vertexVarying, newType, swizzle);
			changed = true;
		}
		return changed ? new String[] { vertex, fragment } : null;
	}

	private static Varying findVarying(final List<Varying> varyings, final String name) {
		for (Varying varying : varyings) {
			if (varying.name.equals(name)) {
				return varying;
			}
		}
		return null;
	}

	private static boolean isScalarOrVector(final String type) {
		return type.equals("float") || type.equals("vec2") || type.equals("vec3") || type.equals("vec4");
	}

	/**
	 * Marks every component of {@code declaration.name} read by the fragment.
	 * Returns false when the varying is not referenced at all.
	 */
	private static boolean markFragmentUses(final String source, final Varying declaration,
			final boolean[] used) {
		java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
			"\\b" + java.util.regex.Pattern.quote(declaration.name)
			+ "\\b(?:\\s*\\.\\s*([xyzwrgba]{1,4}))?");
		java.util.regex.Matcher matcher = pattern.matcher(source);
		boolean referenced = false;
		while (matcher.find()) {
			if (matcher.start() >= declaration.start && matcher.start() < declaration.end) {
				continue;
			}
			if (insideComment(source, matcher.start())) {
				continue;
			}
			referenced = true;
			if (matcher.group(1) == null) {
				java.util.Arrays.fill(used, true);
				return true;
			}
			for (int i = 0; i < matcher.group(1).length(); i++) {
				int index = componentIndex(matcher.group(1).charAt(i));
				if (index >= 0 && index < used.length) {
					used[index] = true;
				}
			}
		}
		return referenced;
	}

	private static boolean insideComment(final String source, final int position) {
		int lineStart = source.lastIndexOf('\n', position) + 1;
		int lineComment = source.lastIndexOf("//", position);
		if (lineComment >= lineStart) {
			return true;
		}
		int blockStart = source.lastIndexOf("/*", position);
		int blockEnd = source.lastIndexOf("*/", position);
		return blockStart > blockEnd;
	}

	private static int countUsed(final boolean[] used) {
		int count = 0;
		for (boolean b : used) {
			if (b) {
				count++;
			}
		}
		return count;
	}

	private static int[] usedIndices(final boolean[] used) {
		int[] indices = new int[countUsed(used)];
		int at = 0;
		for (int i = 0; i < used.length; i++) {
			if (used[i]) {
				indices[at++] = i;
			}
		}
		return indices;
	}

	private static String swizzleOf(final int[] indices) {
		StringBuilder out = new StringBuilder(indices.length);
		for (int index : indices) {
			out.append(COMPONENTS.charAt(index));
		}
		return out.toString();
	}

	private static int componentIndex(final char c) {
		switch (c) {
			case 'x': case 'r': return 0;
			case 'y': case 'g': return 1;
			case 'z': case 'b': return 2;
			case 'w': case 'a': return 3;
			default: return -1;
		}
	}

	private static String shrinkFragmentVarying(final String source, final Varying declaration,
			final int[] kept, final String newType) {
		java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
			"\\b" + java.util.regex.Pattern.quote(declaration.name)
			+ "\\b(?:\\s*\\.\\s*([xyzwrgba]{1,4}))?");
		java.util.regex.Matcher matcher = pattern.matcher(source);
		String declarationText = source.substring(declaration.start, declaration.end);
		declarationText = declarationText.replaceFirst(
			"\\b" + java.util.regex.Pattern.quote(declaration.type) + "\\b", newType);
		StringBuilder out = new StringBuilder(source.length());
		int from = 0;
		boolean declarationDone = false;
		while (matcher.find()) {
			if (!declarationDone && matcher.start() >= declaration.start
					&& matcher.start() < declaration.end) {
				out.append(source, from, declaration.start).append(declarationText);
				from = declaration.end;
				declarationDone = true;
				continue;
			}
			String group = matcher.group(1);
			if (group == null) {
				continue;
			}
			out.append(source, from, matcher.start());
			out.append(declaration.name);
			// A float varying has no components: "lmcoord.y" shrinks to "lmcoord",
			// not "lmcoord.x" (which ANGLE rejects as field selection on a scalar).
			if (!newType.equals("float")) {
				out.append('.');
				for (int i = 0; i < group.length(); i++) {
					int oldIndex = componentIndex(group.charAt(i));
					int newIndex = indexOf(kept, oldIndex);
					out.append(newIndex >= 0 ? COMPONENTS.charAt(newIndex) : 'x');
				}
			}
			from = matcher.end();
		}
		out.append(source, from, source.length());
		if (!declarationDone) {
			return replaceDeclaration(out.toString(), declaration, newType);
		}
		return out.toString();
	}

	private static int indexOf(final int[] values, final int value) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == value) {
				return i;
			}
		}
		return -1;
	}

	private static String replaceDeclaration(final String source, final Varying declaration,
			final String newType) {
		String text = source.substring(declaration.start, declaration.end);
		text = text.replaceFirst("\\b" + java.util.regex.Pattern.quote(declaration.type) + "\\b", newType);
		return source.substring(0, declaration.start) + text + source.substring(declaration.end);
	}

	private static String shrinkVertexVarying(final String vertex, final Varying declaration,
			final String newType, final String swizzle) {
		// Keep the original type as a local so any vertex-side maths still sees the
		// full value; only the exported varying shrinks.
		String local = "castle_v_" + declaration.name;
		String replacement = declaration.type + " " + local + ";\n"
			+ (declaration.flat ? "flat " : "") + "out " + newType + " " + declaration.name + ";";
		String result = vertex.substring(0, declaration.start) + replacement
			+ vertex.substring(declaration.end);

		int declarationEnd = declaration.start + replacement.length();
		java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
			"\\b" + java.util.regex.Pattern.quote(declaration.name) + "\\b");
		java.util.regex.Matcher matcher = pattern.matcher(result);
		StringBuilder out = new StringBuilder(result.length());
		int from = 0;
		while (matcher.find()) {
			if (matcher.start() >= declaration.start && matcher.start() < declarationEnd) {
				continue;
			}
			out.append(result, from, matcher.start()).append(local);
			from = matcher.end();
		}
		out.append(result, from, result.length());
		result = out.toString();
		List<String> statements = new ArrayList<>(1);
		statements.add(declaration.name + " = " + local + "." + swizzle + ";");
		return insertIntoMain(result, statements, true);
	}

	private static List<Varying> collectVaryings(final String source, final boolean vertex) {
		List<Varying> out = new ArrayList<>();
		java.util.regex.Matcher matcher = VARYING_DECL.matcher(source);
		while (matcher.find()) {
			if (!isGlobalScope(source, matcher.start())) {
				continue;
			}
			String direction = matcher.group(2);
			if (vertex ? !direction.equals("out") : !direction.equals("in")) {
				continue;
			}
			String qualifiers = matcher.group(1) == null ? "" : matcher.group(1);
			String type = matcher.group(3);
			String name = matcher.group(4);
			String arrayText = matcher.group(5) == null ? "" : matcher.group(5);
			boolean flat = qualifiers.contains("flat");
			int arraySize = 1;
			boolean packableArray = true;
			if (!arrayText.isEmpty()) {
				String inner = arrayText.substring(1, arrayText.length() - 1).trim();
				if (inner.matches("\\d+")) {
					try {
						arraySize = Integer.parseInt(inner);
					} catch (NumberFormatException numberFormatException) {
						packableArray = false;
					}
				} else {
					packableArray = false;
				}
			}
			boolean packable = isFloatType(type) && packableArray
				&& !qualifiers.contains("centroid") && !qualifiers.contains("noperspective");
			out.add(new Varying(name, type, arrayText, flat, packable, arraySize, componentCount(type),
				matcher.start(), matcher.end()));
		}
		return out;
	}

	private static String apply(final String source, final boolean vertex, final List<Varying> declarations,
			final Map<String, Varying> union, final boolean packFlat, final boolean packSmooth) {
		StringBuilder rebuilt = new StringBuilder(source.length() + 4096);
		List<String> statements = new ArrayList<>();
		int from = 0;
		int flatComponents = 0;
		int smoothComponents = 0;
		for (Varying varying : union.values()) {
			if (varying.flat) {
				flatComponents += varying.totalComponents();
			} else {
				smoothComponents += varying.totalComponents();
			}
		}

		for (Varying declaration : declarations) {
			Varying packed = union.get(declaration.name);
			if (packed == null || (packed.flat ? !packFlat : !packSmooth)) {
				continue;
			}
			rebuilt.append(source, from, declaration.start);
			rebuilt.append(declaration.type).append(' ').append(declaration.name).append(declaration.arrayText)
				.append(';');
			from = declaration.end;

			String arrayName = packed.flat ? "castle_flat_varying" : "castle_smooth_varying";
			for (int element = 0; element < packed.arraySize; element++) {
				for (int component = 0; component < packed.components; component++) {
					int packedComponent = packed.offset + element * packed.components + component;
					int index = packedComponent / 4;
					String destination = arrayName + "[" + index + "]." + COMPONENTS.charAt(packedComponent % 4);
					String expression = varyingComponent(declaration.name, declaration.type, packed.arraySize,
						element, component);
					statements.add(vertex ? destination + " = " + expression + ";"
						: expression + " = " + destination + ";");
				}
			}
		}
		rebuilt.append(source, from, source.length());
		String result = rebuilt.toString();

		StringBuilder arrayDeclarations = new StringBuilder();
		if (packFlat && flatComponents > 0) {
			arrayDeclarations.append("flat ").append(vertex ? "out" : "in")
				.append(" vec4 castle_flat_varying[").append(ceilDiv(flatComponents, 4)).append("];\n");
		}
		if (packSmooth && smoothComponents > 0) {
			arrayDeclarations.append(vertex ? "out" : "in")
				.append(" vec4 castle_smooth_varying[").append(ceilDiv(smoothComponents, 4)).append("];\n");
		}
		if (arrayDeclarations.length() > 0) {
			java.util.regex.Matcher precision = PRECISION_LINE.matcher(result);
			int insertAt = -1;
			while (precision.find()) {
				insertAt = precision.end();
			}
			if (insertAt < 0) {
				java.util.regex.Matcher version = VERSION_LINE.matcher(result);
				insertAt = version.find() ? version.end() : 0;
			}
			result = result.substring(0, insertAt) + arrayDeclarations + result.substring(insertAt);
		}
		if (!statements.isEmpty()) {
			result = insertIntoMain(result, statements, vertex);
		}
		return result;
	}

	private static String varyingComponent(final String name, final String type, final int arraySize,
			final int element, final int component) {
		StringBuilder out = new StringBuilder(name);
		if (arraySize > 1) {
			out.append('[').append(element).append(']');
		}
		if (type.startsWith("mat")) {
			int rows = matrixRows(type);
			out.append('[').append(component / rows).append(']').append('.')
				.append(COMPONENTS.charAt(component % rows));
		} else if (componentCount(type) > 1) {
			out.append('.').append(COMPONENTS.charAt(component));
		}
		return out.toString();
	}

	private static String insertIntoMain(final String source, final List<String> statements, final boolean atEnd) {
		java.util.regex.Matcher main = MAIN_BODY.matcher(source);
		int open = -1;
		while (main.find()) {
			if (isGlobalScope(source, main.start())) {
				open = source.indexOf('{', main.start());
				break;
			}
		}
		if (open < 0) {
			return source;
		}
		int insertAt = atEnd ? matchingBrace(source, open) : open + 1;
		if (insertAt < 0) {
			return source;
		}
		StringBuilder block = new StringBuilder("\n");
		for (String statement : statements) {
			block.append("    ").append(statement).append('\n');
		}
		return source.substring(0, insertAt) + block + source.substring(insertAt);
	}

	private static int matchingBrace(final String source, final int open) {
		int depth = 0;
		boolean lineComment = false;
		boolean blockComment = false;
		boolean string = false;
		char quote = 0;
		for (int i = open; i < source.length(); i++) {
			char c = source.charAt(i);
			char next = i + 1 < source.length() ? source.charAt(i + 1) : 0;
			if (lineComment) {
				if (c == '\n') {
					lineComment = false;
				}
				continue;
			}
			if (blockComment) {
				if (c == '*' && next == '/') {
					blockComment = false;
					i++;
				}
				continue;
			}
			if (string) {
				if (c == '\\') {
					i++;
				} else if (c == quote) {
					string = false;
				}
				continue;
			}
			if (c == '/' && next == '/') {
				lineComment = true;
				i++;
				continue;
			}
			if (c == '/' && next == '*') {
				blockComment = true;
				i++;
				continue;
			}
			if (c == '"' || c == '\'') {
				string = true;
				quote = c;
				continue;
			}
			if (c == '{') {
				depth++;
			} else if (c == '}' && --depth == 0) {
				return i;
			}
		}
		return -1;
	}

	private static boolean isGlobalScope(final String source, final int position) {
		int depth = 0;
		boolean lineComment = false;
		boolean blockComment = false;
		boolean string = false;
		char quote = 0;
		for (int i = 0; i < position; i++) {
			char c = source.charAt(i);
			char next = i + 1 < position ? source.charAt(i + 1) : 0;
			if (lineComment) {
				if (c == '\n') {
					lineComment = false;
				}
				continue;
			}
			if (blockComment) {
				if (c == '*' && next == '/') {
					blockComment = false;
					i++;
				}
				continue;
			}
			if (string) {
				if (c == '\\') {
					i++;
				} else if (c == quote) {
					string = false;
				}
				continue;
			}
			if (c == '/' && next == '/') {
				lineComment = true;
				i++;
				continue;
			}
			if (c == '/' && next == '*') {
				blockComment = true;
				i++;
				continue;
			}
			if (c == '"' || c == '\'') {
				string = true;
				quote = c;
				continue;
			}
			if (c == '{') {
				depth++;
			} else if (c == '}') {
				depth--;
			}
		}
		return depth == 0 && !lineComment && !blockComment && !string;
	}

	private static int estimateRows(final List<Varying> varyings) {
		int rows = 0;
		for (Varying varying : varyings) {
			rows += varying.rows();
		}
		return rows;
	}

	private static int builtinFragmentRows(final String source) {
		int rows = 0;
		if (java.util.regex.Pattern.compile("\\bgl_FragCoord\\b").matcher(source).find()) {
			rows++;
		}
		if (java.util.regex.Pattern.compile("\\bgl_PointCoord\\b").matcher(source).find()) {
			rows++;
		}
		return rows;
	}

	private static boolean isFloatType(final String type) {
		return type.equals("float") || type.startsWith("vec") || type.startsWith("mat");
	}

	private static int componentCount(final String type) {
		if (type.startsWith("mat")) {
			return matrixColumns(type) * matrixRows(type);
		}
		if (type.startsWith("vec")) {
			return type.charAt(3) - '0';
		}
		return 1;
	}

	private static int rowCount(final String type) {
		if (type.startsWith("mat")) {
			return Math.max(matrixColumns(type), matrixRows(type));
		}
		return 1;
	}

	private static int matrixColumns(final String type) {
		return type.charAt(3) - '0';
	}

	private static int matrixRows(final String type) {
		return type.length() == 6 ? type.charAt(5) - '0' : type.charAt(3) - '0';
	}

	private static int ceilDiv(final int value, final int divisor) {
		return (value + divisor - 1) / divisor;
	}

	private static final class Varying {
		final String name;
		final String type;
		final String arrayText;
		final boolean flat;
		final boolean packable;
		final int arraySize;
		final int components;
		final int start;
		final int end;
		int offset;

		Varying(final String name, final String type, final String arrayText, final boolean flat,
				final boolean packable, final int arraySize, final int components, final int start, final int end) {
			this.name = name;
			this.type = type;
			this.arrayText = arrayText;
			this.flat = flat;
			this.packable = packable;
			this.arraySize = arraySize;
			this.components = components;
			this.start = start;
			this.end = end;
		}

		int totalComponents() {
			return components * arraySize;
		}

		int rows() {
			return rowCount(type) * arraySize;
		}
	}
}
