package net.lax1dude.eaglercraft.v1_8.internal;

import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.textures.GpuTexture;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.GlApi;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.CastleShaderPackPipeline;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.GlslFixer;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.ShaderVaryingPacker;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.WebGL2Texture;
import org.teavm.jso.webgl.WebGLTexture;

/**
 * Castle Client shader-pack GL bridge (phase three, step one). It compiles
 * already-translated GLSL ES programs through the browser's WebGL2 context.
 * No draw path is exposed yet; this verifies that the pack's generated shaders
 * link on the actual GPU and gives the runtime integer handles to use next.
 */
public final class CastleShaderRuntime {

	private static final int VERTEX_SHADER = 35633;
	private static final int FRAGMENT_SHADER = 35632;
	private static final int COMPILE_STATUS = 35713;
	private static final int LINK_STATUS = 35714;
	private static final int MAX_LOG = 4000;
	private static final Map<Integer, String> LOGS = new HashMap<>();
	private static int finalVao;
	private static volatile String LAST_ERROR = "";

	private CastleShaderRuntime() {
	}

	public static boolean available() {
		return GlApi.ready();
	}

	public static int compileProgram(String name, String vertex, String fragment) {
		if (!available() || vertex == null || fragment == null) {
			return 0;
		}
		int varyingBudget = varyingBudget();
		String[] packedVaryings = ShaderVaryingPacker.pack(vertex, fragment, varyingBudget);
		vertex = packedVaryings[0];
		fragment = packedVaryings[1];

		int vs = 0;
		int fs = 0;
		int program = 0;
		try {
			vs = compileShader(VERTEX_SHADER, vertex, "vertex");
			if (vs == 0) {
				return 0;
			}

			fs = compileShader(FRAGMENT_SHADER, fragment, "fragment");
			if (fs == 0) {
				return 0;
			}

			program = GlApi.glCreateProgram();
			GlApi.glAttachShader(program, vs);
			GlApi.glAttachShader(program, fs);
			// Pack world programs draw from vanilla's BLOCK vertex buffers, whose
			// attribute slots are Position, Color, UV0, UV2 (0..3). Pin the translated
			// inputs to those slots so one VAO works for both the vanilla and pack
			// programs. Entities use Position, Color, UV0, UV1, UV2, Normal (0..5).
			GlApi.glBindAttribLocation(program, 0, "iris_Position");
			GlApi.glBindAttribLocation(program, 1, "iris_Color");
			GlApi.glBindAttribLocation(program, 2, "iris_UV0");
			GlApi.glBindAttribLocation(program, 3, "iris_UV2i");
			GlApi.glBindAttribLocation(program, 4, "iris_Normal");
			GlApi.glBindAttribLocation(program, 5, "mc_midTexCoord");
			GlApi.glBindAttribLocation(program, 6, "mc_Entity");
			GlApi.glBindAttribLocation(program, 7, "at_tangent");
			GlApi.glLinkProgram(program);
			if (GlApi.glGetProgrami(program, LINK_STATUS) == 0) {
				LAST_ERROR = "link failed (varying budget " + varyingBudget + "): "
					+ trim(GlApi.glGetProgramInfoLog(program));
				LOGS.put(program, LAST_ERROR);
				GlApi.glDeleteProgram(program);
				return 0;
			}

			GlApi.glDetachShader(program, vs);
			GlApi.glDetachShader(program, fs);
			LOGS.remove(program);
			LAST_ERROR = "";
			return program;
		} catch (Throwable throwable) {
			if (program != 0) {
				GlApi.glDeleteProgram(program);
			}
			LAST_ERROR = String.valueOf(throwable);
			LOGS.put(program, LAST_ERROR);
			return 0;
		} finally {
			if (vs != 0) {
				GlApi.glDeleteShader(vs);
			}
			if (fs != 0) {
				GlApi.glDeleteShader(fs);
			}
		}
	}

	private static final int GL_MAX_VARYING_VECTORS = 0x8DFC;
	private static final int MIN_VARYING_BUDGET = 15;

	private static int varyingBudget() {
		try {
			int limit = GlApi.glGetInteger(GL_MAX_VARYING_VECTORS);
			return limit > 0 ? limit : MIN_VARYING_BUDGET;
		} catch (Throwable throwable) {
			return MIN_VARYING_BUDGET;
		}
	}

	private static int compileShader(int type, String source, String what) {
		if (type == FRAGMENT_SHADER) {
			source = packSamplers(source);
		}
		for (int round = 0; round < 10; round++) {
			int shader = GlApi.glCreateShader(type);
			try {
				GlApi.glShaderSourceRaw(shader, source);
				GlApi.glCompileShader(shader);
			} catch (Throwable throwable) {
				GlApi.glDeleteShader(shader);
				LAST_ERROR = what + ": " + firstLines(String.valueOf(throwable), 2);
				return 0;
			}
			if (GlApi.glGetShaderi(shader, COMPILE_STATUS) != 0) {
				return shader;
			}

			String log = GlApi.glGetShaderInfoLog(shader);
			GlApi.glDeleteShader(shader);
			String fixed = GlslFixer.fix(source, log);
			if (fixed == null) {
				LAST_ERROR = what + ": " + firstLines(log, 3);
				return 0;
			}
			source = fixed;
		}
		LAST_ERROR = what + ": still failing after 10 fix-up rounds";
		return 0;
	}

	/**
	 * WebGL2 has 16 fragment texture units. Photon's deferred4 declares 18 in
	 * two pairs (shadow depth+color, cloud history A+B). Each pair is packed into
	 * a sampler2DArray, which counts once.
	 */
	private static final java.util.regex.Pattern SAMPLER_DECL = java.util.regex.Pattern.compile(
		"\\buniform\\b[^;]*\\bsampler\\w*\\s+\\w+\\s*;");

	private static String packSamplers(String source) {
		java.util.List<String> names = new java.util.ArrayList<>();
		java.util.regex.Matcher m = java.util.regex.Pattern.compile(
			"\\buniform\\b[^;]*\\bsampler\\w*\\s+(\\w+)\\s*;").matcher(source);
		while (m.find()) {
			names.add(m.group(1));
		}
		int used = 0;
		for (String name : names) {
			if (countWord(source, name) > 1) {
				used++;
			}
		}
		if (used <= 16) {
			return source;
		}
		// Pack the cloud-history pair first; shadow textures stay real 2D so the
		// shadow map remains usable in the lighting pass whenever possible.
		if (source.contains("colortex11") && source.contains("colortex12")) {
			source = source.replaceAll("uniform\\s+(?:highp\\s+)?sampler2D\\s+colortex11\\s*;",
				"uniform highp sampler2DArray castle_cloud_pack;");
			source = source.replaceAll("uniform\\s+(?:highp\\s+)?sampler2D\\s+colortex12\\s*;", "");
			source = rewriteSamplerCalls(source, "colortex11", "castle_cloud_pack", "0");
			source = rewriteSamplerCalls(source, "colortex12", "castle_cloud_pack", "1");
			used--;
		}
		if (used <= 16) {
			return source;
		}
		if (source.contains("shadowtex0") && source.contains("shadowcolor0")) {
			source = source.replaceAll("uniform\\s+(?:highp\\s+)?sampler2D\\s+shadowtex0\\s*;",
				"uniform highp sampler2DArray castle_shadow_pack;");
			source = source.replaceAll("uniform\\s+(?:highp\\s+)?sampler2D\\s+shadowcolor0\\s*;", "");
			source = rewriteSamplerCalls(source, "shadowtex0", "castle_shadow_pack", "0");
			source = rewriteSamplerCalls(source, "shadowcolor0", "castle_shadow_pack", "1");
		}
		return source;
	}

	private static int countWord(final String source, final String word) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
			"\\b" + java.util.regex.Pattern.quote(word) + "\\b").matcher(source);
		int count = 0;
		while (matcher.find()) {
			count++;
		}
		return count;
	}

	private static String rewriteSamplerCalls(String source, String oldName, String newName, String layer) {
		String[] functions = { "texelFetch", "textureLod", "textureGather", "texture" };
		for (String function : functions) {
			String needle = function + "(" + oldName + ",";
			int from = 0;
			while (true) {
				int at = source.indexOf(needle, from);
				if (at < 0) {
					break;
				}
				int open = at + function.length();
				int close = matchingParen(source, open);
				if (close < 0) {
					break;
				}
				String inside = source.substring(open + 1, close);
				java.util.List<String> args = splitArgs(inside);
				if (args.size() >= 2) {
					String coords = args.get(1).trim();
					String wrap = function.equals("texelFetch")
						? "ivec3(" + coords + ", " + layer + ")"
						: "vec3(" + coords + ", " + layer + ".0)";
					String call = function;
					if (function.equals("textureGather") && newName.equals("castle_cloud_pack")) {
						// ANGLE's GLES3 compiler rejects textureGather on the packed
						// 2D array. A plain sample is sufficient for the cloud
						// history min/max and keeps the link valid.
						call = "texture";
					}
					StringBuilder replacement = new StringBuilder(call).append('(').append(newName).append(", ").append(wrap);
					for (int i = 2; i < args.size(); i++) {
						if (call.equals("textureGather") || !function.equals("textureGather")) {
							replacement.append(", ").append(args.get(i).trim());
						}
					}
					replacement.append(')');
					source = source.substring(0, at) + replacement + source.substring(close + 1);
					from = at + replacement.length();
					continue;
				}
				from = at + needle.length();
			}
		}
		return source;
	}

	private static int matchingParen(String source, int open) {
		int depth = 0;
		for (int i = open; i < source.length(); i++) {
			char c = source.charAt(i);
			if (c == '(') {
				depth++;
			} else if (c == ')' && --depth == 0) {
				return i;
			}
		}
		return -1;
	}

	private static java.util.List<String> splitArgs(String inside) {
		java.util.List<String> out = new java.util.ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int i = 0; i < inside.length(); i++) {
			char c = inside.charAt(i);
			if (c == '(' || c == '[' || c == '{') {
				depth++;
			} else if (c == ')' || c == ']' || c == '}') {
				depth--;
			} else if (c == ',' && depth == 0) {
				out.add(inside.substring(start, i));
				start = i + 1;
			}
		}
		out.add(inside.substring(start));
		return out;
	}

	private static String firstLines(String text, int count) {
		if (text == null) {
			return "";
		}
		String[] lines = text.trim().split("\n");
		StringBuilder builder = new StringBuilder();
		for (int i = 0; i < Math.min(count, lines.length); i++) {
			builder.append(i > 0 ? " | " : "").append(lines[i].trim());
		}
		return builder.toString();
	}

	private static final String FULLSCREEN_VERTEX =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"precision highp int;\n" +
		"out vec2 uv;\n" +
		"void main() {\n" +
		"  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);\n" +
		"  uv = p;\n" +
		"  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n" +
		"}\n";

	/** Links a pack final-style fragment shader with a common fullscreen vertex shader. */
	public static int compileFullscreen(String name, String fragment) {
		return compileProgram(name, FULLSCREEN_VERTEX, fragment);
	}

	/**
	 * Links the pack's own {@code final.vsh} with its fragment shader. Iris draws
	 * post passes with a fullscreen triangle whose position/uv attributes are
	 * supplied by the runtime, so using the pack vertex keeps varying names such
	 * as {@code texCoord}/{@code texcoord}/{@code exposure} in sync instead of
	 * replacing them with the generated {@code uv}.
	 */
	public static int compileFullscreen(String name, String vertex, String fragment) {
		if (vertex == null || vertex.trim().isEmpty()) {
			return compileFullscreen(name, fragment);
		}
		return compileProgram(name, vertex, fragment);
	}

	private static final CastleShaderPackPipeline PACK_PIPELINE = new CastleShaderPackPipeline();

	/** The shared pack pipeline, for the WebGL2 encoder's world-draw interception. */
	public static CastleShaderPackPipeline pipeline() {
		return PACK_PIPELINE;
	}

	/** Runs the pack's post-processing chain over the vanilla scene (beta). */
	public static boolean renderPack(Object mainColor, Object mainDepth, int width, int height,
			String targetSpec, String[] passSpecs, Map<String, float[]> uniforms,
			Map<String, byte[]> textures) {
		if (!available()) {
			return false;
		}
		return PACK_PIPELINE.render(mainColor, mainDepth, width, height, targetSpec, passSpecs, uniforms,
			textures);
	}

	/** Prepares the pack G-buffer targets before the level draws this frame. */
	public static boolean beginPackWorld(int width, int height, String targetSpec, String[] passSpecs,
			String[] worldSpecs, Map<String, float[]> uniforms, Map<String, byte[]> textures,
			byte[] blockIdTable, int blockIdRows, boolean seedScene) {
		if (!available()) {
			return false;
		}
		return PACK_PIPELINE.beginWorld(width, height, targetSpec, passSpecs, worldSpecs, uniforms, textures,
			blockIdTable, blockIdRows, seedScene);
	}

	/** Runs the pack chain over the frame's G-buffer and composites the result. */
	public static boolean renderPackWorld(Object mainColor, Object mainDepth, int width, int height) {
		if (!available()) {
			return false;
		}
		return PACK_PIPELINE.renderWorld(mainColor, mainDepth, width, height);
	}

	/** Runs the queued opaque terrain draws into the pack's shadow map. */
	public static boolean runPackShadow() {
		return available() && PACK_PIPELINE.runShadowPass();
	}

	/** Saves the level colour/depth before the held item clears depth. */
	public static boolean captureWorldFrame(Object mainColor, Object mainDepth, int width, int height) {
		if (!available()) {
			return false;
		}
		return PACK_PIPELINE.captureWorldFrame(mainColor, mainDepth, width, height);
	}

	public static boolean packWorldActive() {
		return available() && PACK_PIPELINE.worldActive() && !PACK_PIPELINE.worldBroken();
	}

	public static String packWorldStatus() {
		return PACK_PIPELINE.debugStatus();
	}

	/** Runs the pack's prepare/deferred passes over opaque terrain before translucents. */
	public static boolean beforePackTranslucent(Object mainColor, int width, int height) {
		return available() && PACK_PIPELINE.beforeTranslucent(mainColor, width, height);
	}

	/** Drops the beta pipeline's GL objects; call when a pack is unloaded or replaced. */
	public static void resetPackPipeline() {
		PACK_PIPELINE.resetPackScale();
		PACK_PIPELINE.release();
	}

	/** Stops redirecting terrain into pack targets (used when a pack frame cannot be presented). */
	public static void disablePackWorld() {
		PACK_PIPELINE.disableWorld();
	}

	/**
	 * The preview feeds the pack's final pass the vanilla colour buffer, which is
	 * already display-referred. Packs expect linear HDR there and convert linear
	 * to sRGB themselves, so the preview first applies the inverse sRGB curve.
	 */
	private static final String LINEARIZE_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"precision highp int;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D colortex0;\n" +
		"out vec4 castle_linear_color;\n" +
		"vec3 castle_srgb_eotf_inv(vec3 srgb) {\n" +
		"  return srgb * (srgb * (srgb * 0.305306011 + 0.682171111) + 0.012522878);\n" +
		"}\n" +
		"void main() {\n" +
		"  castle_linear_color = vec4(castle_srgb_eotf_inv(texture(colortex0, uv).rgb), 1.0);\n" +
		"}\n";

	private static int previewLinearizeProgram;

	/** Converts the preview's sRGB input to linear before the pack final pass. */
	public static boolean linearizeForPreview(Object inputObject, Object outputObject, int width, int height) {
		if (!available() || !(inputObject instanceof GpuTexture) || !(outputObject instanceof GpuTexture)) {
			return false;
		}
		GpuTexture input = (GpuTexture)inputObject;
		GpuTexture output = (GpuTexture)outputObject;
		if (!(input instanceof WebGL2Texture) || !(output instanceof WebGL2Texture)) {
			return false;
		}
		if (previewLinearizeProgram == 0) {
			previewLinearizeProgram = compileProgram("castle_preview_linearize", FULLSCREEN_VERTEX,
				LINEARIZE_FRAGMENT);
		}
		if (previewLinearizeProgram == 0) {
			return false;
		}

		int inputTex = GlApi.registerExternalTexture(((WebGL2Texture)input).glId());
		int outputTex = GlApi.registerExternalTexture(((WebGL2Texture)output).glId());
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(36160, fbo);
			GlApi.glFramebufferTexture2D(36160, 36064, 3553, outputTex, 0);
			if (GlApi.glCheckFramebufferStatus(36160) != 36053) {
				return false;
			}
			GlApi.glDrawBuffers(new int[] { 36064 });
			GlApi.glViewport(0, 0, width, height);
			GlApi.glDisable(3042);
			GlApi.glDisable(2929);
			GlApi.glUseProgram(previewLinearizeProgram);

			int loc = GlApi.glGetUniformLocation(previewLinearizeProgram, "colortex0");
			if (loc >= 0) GlApi.glUniform1i(loc, 0);

			if (finalVao == 0) {
				finalVao = GlApi.glGenVertexArrays();
			}
			GlApi.glBindVertexArray(finalVao);
			GlApi.glActiveTexture(33984);
			GlApi.glBindTexture(3553, inputTex);
			GlApi.glDrawArrays(4, 0, 3);
			GlApi.glBindVertexArray(0);
			GlApi.glBindTexture(3553, 0);
			GlApi.glUseProgram(0);
			return true;
		} finally {
			GlApi.glBindFramebuffer(36160, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	/**
	 * Draws a pack's final pass from one render target into another. Other
	 * samplers default to unit 0; the final program only needs colortex0.
	 */
	public static boolean drawFinal(Object inputObject, Object outputObject, int program,
			int width, int height, float seconds) {
		if (!available() || program == 0 || !(inputObject instanceof GpuTexture) || !(outputObject instanceof GpuTexture)) {
			return false;
		}
		GpuTexture input = (GpuTexture)inputObject;
		GpuTexture output = (GpuTexture)outputObject;
		if (!(input instanceof WebGL2Texture) || !(output instanceof WebGL2Texture)) {
			return false;
		}

		int inputTex = GlApi.registerExternalTexture(((WebGL2Texture)input).glId());
		int outputTex = GlApi.registerExternalTexture(((WebGL2Texture)output).glId());
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(36160, fbo);
			GlApi.glFramebufferTexture2D(36160, 36064, 3553, outputTex, 0);
			if (GlApi.glCheckFramebufferStatus(36160) != 36053) {
				return false;
			}
			GlApi.glDrawBuffers(new int[] { 36064 });
			GlApi.glViewport(0, 0, width, height);
			GlApi.glDisable(3042);
			GlApi.glDisable(2929);
			GlApi.glUseProgram(program);

			int loc = GlApi.glGetUniformLocation(program, "colortex0");
			if (loc >= 0) GlApi.glUniform1i(loc, 0);
			loc = GlApi.glGetUniformLocation(program, "viewHeight");
			if (loc >= 0) GlApi.glUniform1f(loc, height);
			loc = GlApi.glGetUniformLocation(program, "viewWidth");
			if (loc >= 0) GlApi.glUniform1f(loc, width);
			loc = GlApi.glGetUniformLocation(program, "view_res");
			if (loc >= 0) GlApi.glUniform2f(loc, width, height);
			loc = GlApi.glGetUniformLocation(program, "frameTimeCounter");
			if (loc >= 0) GlApi.glUniform1f(loc, seconds);
			loc = GlApi.glGetUniformLocation(program, "taa_offset");
			if (loc >= 0) GlApi.glUniform2f(loc, 0.0F, 0.0F);

			if (finalVao == 0) {
				finalVao = GlApi.glGenVertexArrays();
			}
			GlApi.glBindVertexArray(finalVao);
			GlApi.glActiveTexture(33984);
			GlApi.glBindTexture(3553, inputTex);
			GlApi.glDrawArrays(4, 0, 3);
			GlApi.glBindVertexArray(0);
			GlApi.glBindTexture(3553, 0);
			GlApi.glUseProgram(0);
			return true;
		} finally {
			GlApi.glBindFramebuffer(36160, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	public static String programLog(int program) {
		if (program == 0) {
			return LAST_ERROR;
		}
		String log = LOGS.get(program);
		return log == null ? "" : log;
	}

	public static void deleteProgram(int program) {
		if (program != 0) {
			GlApi.glDeleteProgram(program);
			LOGS.remove(program);
		}
	}

	private static String trim(String log) {
		if (log == null) {
			return "";
		}
		String value = log.trim();
		return value.length() <= MAX_LOG ? value : value.substring(0, MAX_LOG);
	}
}
