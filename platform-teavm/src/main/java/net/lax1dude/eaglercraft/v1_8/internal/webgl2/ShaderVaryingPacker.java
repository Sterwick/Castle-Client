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
		int fragmentRows = estimateRows(fragmentVaryings);
		if (Math.max(vertexRows, fragmentRows) <= budget) {
			return result;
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
