package net.lax1dude.eaglercraft.v1_8.internal;

import java.util.HashMap;
import java.util.Map;
import net.lax1dude.eaglercraft.v1_8.internal.webgl2.GlApi;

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

		int vs = 0;
		int fs = 0;
		int program = 0;
		try {
			vs = GlApi.glCreateShader(VERTEX_SHADER);
			GlApi.glShaderSource(vs, vertex);
			GlApi.glCompileShader(vs);
			if (GlApi.glGetShaderi(vs, COMPILE_STATUS) == 0) {
				LAST_ERROR = "vertex compile failed: " + trim(GlApi.glGetShaderInfoLog(vs));
				LOGS.put(program, LAST_ERROR);
				return 0;
			}

			fs = GlApi.glCreateShader(FRAGMENT_SHADER);
			GlApi.glShaderSource(fs, fragment);
			GlApi.glCompileShader(fs);
			if (GlApi.glGetShaderi(fs, COMPILE_STATUS) == 0) {
				LAST_ERROR = "fragment compile failed: " + trim(GlApi.glGetShaderInfoLog(fs));
				LOGS.put(program, LAST_ERROR);
				return 0;
			}

			program = GlApi.glCreateProgram();
			GlApi.glAttachShader(program, vs);
			GlApi.glAttachShader(program, fs);
			bindWorldAttributes(program);
			GlApi.glLinkProgram(program);
			if (GlApi.glGetProgrami(program, LINK_STATUS) == 0) {
				LAST_ERROR = "link failed: " + trim(GlApi.glGetProgramInfoLog(program));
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

	private static void bindWorldAttributes(int program) {
		String[] names = { "vaPosition", "vaColor", "vaUV0", "vaUV1", "vaUV2", "vaNormal", "mc_Entity" };
		for (int i = 0; i < names.length; i++) {
			GlApi.glBindAttribLocation(program, i, names[i]);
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
