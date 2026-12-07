package net.lax1dude.eaglercraft.v1_8.internal;

/** Desktop placeholder for the browser shader-pack GL bridge. */
public final class CastleShaderRuntime {

	private CastleShaderRuntime() {
	}

	public static boolean available() {
		return false;
	}

	public static int compileProgram(String name, String vertex, String fragment) {
		return 0;
	}

	public static int compileFullscreen(String name, String fragment) {
		return 0;
	}

	public static int compileFullscreen(String name, String vertex, String fragment) {
		return 0;
	}

	public static boolean drawFinal(Object input, Object output, int program, int width, int height, float seconds) {
		return false;
	}

	public static boolean linearizeForPreview(Object input, Object output, int width, int height) {
		return false;
	}

	public static boolean renderPack(Object mainColor, Object mainDepth, int width, int height,
			String targetSpec, String[] passSpecs, java.util.Map<String, float[]> uniforms,
			java.util.Map<String, byte[]> textures) {
		return false;
	}

	public static boolean beginPackWorld(int width, int height, String targetSpec, String[] passSpecs,
			String[] worldSpecs, java.util.Map<String, float[]> uniforms, java.util.Map<String, byte[]> textures,
			byte[] blockIdTable, int blockIdRows) {
		return false;
	}

	public static boolean beginPackWorld(int width, int height, String targetSpec, String[] passSpecs,
			String[] worldSpecs, java.util.Map<String, float[]> uniforms, java.util.Map<String, byte[]> textures,
			byte[] blockIdTable, int blockIdRows, boolean seedScene) {
		return false;
	}

	public static boolean renderPackWorld(Object mainColor, Object mainDepth, int width, int height) {
		return false;
	}

	public static boolean runPackShadow() {
		return false;
	}

	public static boolean captureWorldFrame(Object mainColor, Object mainDepth, int width, int height) {
		return false;
	}

	public static boolean packWorldActive() {
		return false;
	}

	public static String packWorldStatus() {
		return "";
	}

	public static boolean beforePackTranslucent(Object mainColor, int width, int height) {
		return false;
	}

	public static void resetPackPipeline() {
	}

	public static void disablePackWorld() {
	}

	public static String programLog(int program) {
		return "";
	}

	public static void deleteProgram(int program) {
	}
}
