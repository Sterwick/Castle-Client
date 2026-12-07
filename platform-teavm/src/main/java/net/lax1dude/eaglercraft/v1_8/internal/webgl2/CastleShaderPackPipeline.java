package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import java.nio.ByteBuffer;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.lax1dude.eaglercraft.v1_8.internal.teavm.EaglerPngDecoder;

/**
 * Stage-three beta: runs a shader pack's post-processing chain over the vanilla
 * scene. The world is still drawn by vanilla, then this pipeline seeds the
 * pack's scene and depth buffers, runs prepare/deferred/composite/final and
 * presents the result. The pack's own G-buffer terrain and shadow passes are
 * the next step; until then the terrain pixels are restored from the vanilla
 * frame after the pack's deferred sky/cloud shading.
 */
public final class CastleShaderPackPipeline {

	private static final int GL_TEXTURE_2D = 3553;
	private static final int GL_TEXTURE_3D = 32879;
	private static final int GL_TEXTURE_2D_ARRAY = 35866;
	private static final int GL_RGBA = 6408;
	private static final int GL_RGB = 6407;
	private static final int GL_RED = 6403;
	private static final int GL_RGBA8 = 32856;
	private static final int GL_RGBA16F = 34842;
	private static final int GL_R8 = 33321;
	private static final int GL_RG8 = 33323;
	private static final int GL_R16F = 33325;
	private static final int GL_R32F = 33326;
	private static final int GL_RG16F = 33327;
	private static final int GL_R11F_G11F_B10F = 35898;
	private static final int GL_RG = 33319;
	private static final int GL_HALF_FLOAT = 5131;
	private static final int GL_UNSIGNED_BYTE = 5121;
	private static final int GL_FLOAT = 5126;
	private static final int GL_DEPTH_COMPONENT = 6402;
	private static final int GL_DEPTH_COMPONENT24 = 33190;
	private static final int GL_DEPTH_COMPONENT32F = 36012;

	private static final int GL_TEXTURE_MIN_FILTER = 10241;
	private static final int GL_TEXTURE_MAG_FILTER = 10240;
	private static final int GL_TEXTURE_WRAP_S = 10242;
	private static final int GL_TEXTURE_WRAP_T = 10243;
	private static final int GL_TEXTURE_WRAP_R = 32882;
	private static final int GL_NEAREST = 9728;
	private static final int GL_LINEAR = 9729;
	private static final int GL_LINEAR_MIPMAP_LINEAR = 9987;
	private static final int GL_CLAMP_TO_EDGE = 33071;
	private static final int GL_REPEAT = 10497;
	private static final int GL_TEXTURE_COMPARE_MODE = 34892;
	private static final int GL_TEXTURE_COMPARE_FUNC = 34893;
	private static final int GL_COMPARE_REF_TO_TEXTURE = 34894;
	private static final int GL_LEQUAL = 515;
	private static final int GL_ALWAYS = 519;

	private static final int GL_FRAMEBUFFER = 36160;
	private static final int GL_READ_FRAMEBUFFER = 36008;
	private static final int GL_DRAW_FRAMEBUFFER = 36009;
	private static final int GL_COLOR_ATTACHMENT0 = 36064;
	private static final int GL_DEPTH_ATTACHMENT = 36096;
	private static final int GL_FRAMEBUFFER_COMPLETE = 36053;
	private static final int GL_COLOR_BUFFER_BIT = 16384;
	private static final int GL_DEPTH_BUFFER_BIT = 256;
	private static final int GL_TRIANGLES = 4;
	private static final int GL_TEXTURE0 = 33984;
	private static final int GL_ARRAY_BUFFER = 34962;
	private static final int GL_STATIC_DRAW = 35044;
	private static final int GL_BLEND = 3042;
	private static final int GL_DEPTH_TEST = 2929;
	private static final int GL_CULL_FACE = 2884;
	private static final int GL_SCISSOR_TEST = 3089;
	private static final int GL_FLOAT_TYPE = 5126;
	private static final int GL_FUNC_ADD = 32774;
	private static final int GL_SRC_ALPHA = 770;
	private static final int GL_ONE_MINUS_SRC_ALPHA = 771;
	private static final int GL_ONE = 1;
	private static final int GL_ZERO = 0;
	private static final int GL_DST_ALPHA = 772;
	private static final int GL_ONE_MINUS_DST_ALPHA = 773;
	private static final int GL_SRC_COLOR = 768;
	private static final int GL_ONE_MINUS_SRC_COLOR = 769;
	private static final int GL_DST_COLOR = 774;
	private static final int GL_ONE_MINUS_DST_COLOR = 775;
	/** Iris MC_RENDER_STAGE_* values. */
	private static final int STAGE_TERRAIN_SOLID = 8;
	private static final int STAGE_TERRAIN_CUTOUT_MIPPED = 9;
	private static final int STAGE_TERRAIN_CUTOUT = 10;
	private static final int STAGE_TERRAIN_TRANSLUCENT = 17;

	private static final String SCALE_COPY_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D castle_source;\n" +
		"out vec4 castle_copy;\n" +
		"void main() { castle_copy = texture(castle_source, uv); }\n";

	private static final String COPY_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D castle_source;\n" +
		"out vec4 castle_copy;\n" +
		"void main() { castle_copy = texelFetch(castle_source, ivec2(gl_FragCoord.xy), 0); }\n";

	/** Converts the engine's reversed-Z world depth to the pack's normal-Z depth. */
	private static final String DEPTH_FLIP_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"precision highp sampler2D;\n" +
		"uniform sampler2D castle_depth;\n" +
		"out vec4 castle_depth_unused;\n" +
		"void main() {\n" +
		"  castle_depth_unused = vec4(0.0);\n" +
		"  gl_FragDepth = 1.0 - texelFetch(castle_depth, ivec2(gl_FragCoord.xy), 0).x;\n" +
		"}\n";

	private static final String COMPOSITE_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D castle_world;\n" +
		"uniform sampler2D castle_current;\n" +
		"uniform sampler2D castle_pack_depth;\n" +
		"uniform sampler2D castle_world_depth;\n" +
		"uniform sampler2D castle_hand_depth;\n" +
		"out vec4 castle_composite;\n" +
		"void main() {\n" +
		"  ivec2 p = ivec2(gl_FragCoord.xy);\n" +
		"  vec3 world = texelFetch(castle_world, p, 0).rgb;\n" +
		"  vec3 current = texelFetch(castle_current, p, 0).rgb;\n" +
		"  float pd = texelFetch(castle_pack_depth, p, 0).x;\n" +
		"  float wd = texelFetch(castle_world_depth, p, 0).x;\n" +
		"  float hd = texelFetch(castle_hand_depth, p, 0).x;\n" +
		"  vec3 color = vec3(0.0);\n" +
		"  float alpha = 0.0;\n" +
		"  // Reverse-Z: larger is closer. Overlay entities/particles in front of the\n" +
		"  // pack terrain and the held item, which the pack never renders.\n" +
		"  float wdNormal = 1.0 - wd;\n" +
		"  if (wdNormal < pd - 1.0e-4) { color = world; alpha = 1.0; }\n" +
		"  if (hd > 1.0e-6) { color = current; alpha = 1.0; }\n" +
		"  castle_composite = vec4(color, alpha);\n" +
		"}\n";

	private static final int MAX_TARGETS = 16;

	private static final String FULLSCREEN_VERTEX =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec3 iris_Position;\n" +
		"in vec2 iris_UV0;\n" +
		"out vec2 uv;\n" +
		"void main() {\n" +
		"  uv = iris_UV0;\n" +
		"  gl_Position = vec4(iris_Position.xy * 2.0 - 1.0, 0.0, 1.0);\n" +
		"}\n";

	private static final String LINEARIZE_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D colortex0;\n" +
		"out vec4 castle_linear_color;\n" +
		"vec3 castle_srgb_eotf_inv(vec3 srgb) {\n" +
		"  return srgb * (srgb * (srgb * 0.305306011 + 0.682171111) + 0.012522878);\n" +
		"}\n" +
		"void main() {\n" +
		"  castle_linear_color = vec4(castle_srgb_eotf_inv(texture(colortex0, uv).rgb), 1.0);\n" +
		"}\n";

	private static final String SEED_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"precision highp sampler2D;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D castle_seed_source;\n" +
		"uniform sampler2D castle_pack_depth;\n" +
		"out vec4 castle_seed;\n" +
		"vec3 castle_srgb_inv(vec3 c) {\n" +
		"  return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878);\n" +
		"}\n" +
		"void main() {\n" +
		"  ivec2 p = ivec2(gl_FragCoord.xy);\n" +
		"  float d = texelFetch(castle_pack_depth, p, 0).r;\n" +
		"  vec3 c = texelFetch(castle_seed_source, p, 0).rgb;\n" +
		"  castle_seed = vec4(castle_srgb_inv(c), step(0.9999, d));\n" +
		"}\n";

	private static final String TERRAIN_FRAGMENT =
		"#version 300 es\n" +
		"precision highp float;\n" +
		"in vec2 uv;\n" +
		"uniform sampler2D castle_scene_backup;\n" +
		"uniform sampler2D castle_scene_pack;\n" +
		"uniform sampler2D castle_depth;\n" +
		"out vec4 castle_scene_color;\n" +
		"void main() {\n" +
		"  ivec2 texel = ivec2(gl_FragCoord.xy);\n" +
		"  float depth = texelFetch(castle_depth, texel, 0).x;\n" +
		"  vec3 terrain = texelFetch(castle_scene_backup, texel, 0).rgb;\n" +
		"  vec3 sky = texelFetch(castle_scene_pack, texel, 0).rgb;\n" +
		"  castle_scene_color = vec4(depth < 1.0 ? terrain : sky, 1.0);\n" +
		"}\n";

	private static final class Target {
		int index;
		int width;
		int height;
		int texture;
		int framebuffer;
		boolean mipmap;
		boolean nearest;
		boolean clear;
		String format = "RGBA16F";
		Target scratch;
	}

	private static final class Pass {
		String name;
		int program;
		int[] drawBuffers;
	}

	private final Target[] targets = new Target[MAX_TARGETS];
	private Target sceneBackup;
	private int depthTexture;
	private int depthFramebuffer;
	private int white2D;
	private int noiseTexture;
	private int white2DArray;
	private int whiteCube;
	private int white3D;
	private int black2D;
	private int shadowPack;
	private int shadowDepth;
	private int shadowCompare;
	private int shadowColor;
	private int cloudPack;
	private int cloudPackWidth;
	private int cloudPackHeight;
	private boolean cloudPackReady;

	private int linearizeProgram;
	private int terrainProgram;
	private int copyProgram;
	private int scaleCopyProgram;
	private int compositeProgram;
	private int depthFlipProgram;
	private int packVao;
	private int packVbo;
	private int width;
	private int height;
	/** Size of vanilla's main target; {@link #width}/{@link #height} may be smaller. */
	private int frameWidth;
	private int frameHeight;
	/**
	 * Pack targets are capped at this pixel count (1280x720). On a 2x-DPR canvas
	 * the vanilla target is ~2560x1176, and 16 full-resolution HDR colortex
	 * targets plus the shadow/cloud arrays do not fit in the WebGL memory budget
	 * of Safari/WebKit (it surfaces as an out-of-memory crash). The final pass
	 * still fills the main target; only the G-buffer/post chain runs smaller.
	 */
	private static final long MAX_PACK_PIXELS = 1280L * 720L;
	private float targetScale = 1.0F;
	private boolean scaleRetryPending;
	private boolean useFloatTargets = true;
	private boolean initialized;
	private boolean failed;

	// ---- pack world (G-buffer terrain) state ----
	private boolean worldActive;
	private boolean worldCaptured;
	private boolean worldFailed;
	private int worldBeginFailures;
	private String[] targetBuildLines;
	private int targetBuildIndex;
	private boolean targetBuildActive;
	private boolean targetBuildFailed;
	private boolean worldDeferredDone;
	private boolean worldPrepareDone;
	private boolean seedSceneBase = true;
	private int seedProgram;
	private int debugWorldFrames;
	private long worldDrawCalls;
	private String debugStatus = "";
	private String[] worldChainPasses = new String[0];
	private final Map<String, Integer> worldProgramByKind = new HashMap<>();
	private final Map<String, int[]> worldBuffersByKind = new HashMap<>();
	private final Map<String, String> worldBlendByKind = new HashMap<>();
	private final Map<String, Float> worldScaleByKind = new HashMap<>();
	private final Map<String, String> worldAlphaTestByKind = new HashMap<>();
	private Map<String, float[]> worldUniforms = new HashMap<>();
	private final java.util.Set<Integer> worldUniformsApplied = new java.util.HashSet<>();
	private int worldSamplerProgram = -1;
	private boolean worldStartReported;
	private int worldFbo;
	private int blockIdTexture;
	private int blockIdTextureRows;
	private byte[] blockIdLastBytes;
	private int worldAtlasUnit = -1;
	private int worldLightmapUnit = -1;
	private Target worldCurrent;
	private int vanillaDepthTexture;
	private int vanillaDepthFramebuffer;

	/** Must match PackPrograms.SHADOW_RESOLUTION (pack shaders are clamped to it). */
	private static final int SHADOW_RES = 1024;
	private int shadowFbo;
	private int shadowDepthTexture;
	private int shadowColorTexture;
	private int shadowCompareSampler;
	private boolean shadowCleared;
	private boolean inShadowPass;
	private boolean shadowValid;
	private int shadowFrame = -1;
	private int shadowSamplerProgram = -1;
	private Map<String, float[]> shadowUniforms = new HashMap<>();
	private final java.util.Set<Integer> shadowUniformsApplied = new java.util.HashSet<>();
	private final List<ShadowDraw> shadowDraws = new ArrayList<>();

	private final Map<String, Integer> imageTextures = new HashMap<>();
	private final java.util.Set<String> failedImages = new java.util.HashSet<>();
	private final Map<Integer, Map<String, Integer>> uniformLocations = new HashMap<>();
	private final Map<Integer, List<Object[]>> activeUniformCache = new HashMap<>();

	public boolean render(final Object mainColorObject, final Object mainDepthObject, final int frameWidth,
			final int frameHeight, final String targetSpec, final String[] passSpecs,
			final Map<String, float[]> uniforms, final Map<String, byte[]> textures) {
		if (failed || !(mainColorObject instanceof WebGL2Texture)) {
			return false;
		}
		WebGL2Texture mainColor = (WebGL2Texture)mainColorObject;
		WebGL2Texture mainDepth = mainDepthObject instanceof WebGL2Texture ? (WebGL2Texture)mainDepthObject : null;
		if (frameWidth <= 0 || frameHeight <= 0) {
			return false;
		}

		try {
			this.updateRenderSize(frameWidth, frameHeight);
			if (!this.ensureTargets(this.width, this.height, targetSpec)) {
				if (this.targetBuildActive) {
					this.debugStatus = "world: building targets " + this.targetBuildIndex
						+ "/" + (this.targetBuildLines == null ? 0 : this.targetBuildLines.length);
				} else if (!this.scaleRetryPending) {
					this.debugStatus = "world: target build failed (" + this.width + "x"
						+ this.height + ", float=" + this.useFloatTargets + ")";
					System.out.println("[shaderpack] " + this.debugStatus);
				}
				return false;
			}
			this.uploadImages(textures);
			this.ensureHelpers();
			if (this.linearizeProgram == 0) {
				return false;
			}

			int mainColorTexture = GlApi.registerExternalTexture(mainColor.glId());
			int mainDepthTexture = mainDepth == null ? 0 : GlApi.registerExternalTexture(mainDepth.glId());

			this.clearTargets();
			this.linearizeFrame(mainColorTexture);
			if (mainDepthTexture != 0) {
				this.copyDepthFrame(mainDepthTexture);
			}

			List<Pass> passes = this.parsePasses(passSpecs);
			boolean terrainCombined = false;
			for (Pass pass : passes) {
				if (pass.program == 0) {
					continue;
				}
				if ("final".equals(pass.name)) {
					if (!terrainCombined) {
						this.combineTerrain();
						terrainCombined = true;
					}
					this.drawFinal(pass.program, mainColorTexture, uniforms);
				} else {
					if (!terrainCombined && pass.name.startsWith("composite")) {
						this.combineTerrain();
						terrainCombined = true;
					}
					this.drawPass(pass, uniforms);
					if ("deferred4".equals(pass.name)) {
						this.combineTerrain();
						terrainCombined = true;
					}
				}
			}
			GlApi.glUseProgram(0);
			GlApi.glBindVertexArray(0);
			GlApi.glActiveTexture(GL_TEXTURE0);
			GlApi.glBindTexture(GL_TEXTURE_2D, 0);
			return true;
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] pipeline failed: " + throwable);
			throwable.printStackTrace();
			this.release();
			this.failed = true;
			return false;
		}
	}

	// ---- pack world (G-buffer terrain) ----

	public boolean worldActive() {
		return this.worldActive;
	}

	public boolean worldBroken() {
		return this.failed || this.worldFailed;
	}

	public boolean beginWorld(final int frameWidth, final int frameHeight, final String targetSpec,
			final String[] passSpecs, final String[] worldSpecs, final Map<String, float[]> uniforms,
			final Map<String, byte[]> textures, final byte[] blockIdTable, final int blockIdRows) {
		return this.beginWorld(frameWidth, frameHeight, targetSpec, passSpecs, worldSpecs, uniforms,
			textures, blockIdTable, blockIdRows, true);
	}

	public boolean beginWorld(final int frameWidth, final int frameHeight, final String targetSpec,
			final String[] passSpecs, final String[] worldSpecs, final Map<String, float[]> uniforms,
			final Map<String, byte[]> textures, final byte[] blockIdTable, final int blockIdRows,
			final boolean seedScene) {
		this.seedSceneBase = seedScene;
		// The pack world is explicitly re-armed every frame. If anything below
		// fails, the encoder must fall back to vanilla terrain instead of drawing
		// into a pack target that no final pass will present (that made blocks
		// disappear while the vanilla sky/entities still showed).
		this.worldActive = false;
		this.worldDeferredDone = false;
		this.worldPrepareDone = false;
		if (this.failed || this.worldFailed || frameWidth <= 0 || frameHeight <= 0) {
			return false;
		}
		try {
			this.updateRenderSize(frameWidth, frameHeight);
			if (!this.ensureTargets(this.width, this.height, targetSpec)) {
				if (this.targetBuildActive) {
					this.debugStatus = "world: building targets " + this.targetBuildIndex
						+ "/" + (this.targetBuildLines == null ? 0 : this.targetBuildLines.length);
				} else if (!this.scaleRetryPending) {
					this.debugStatus = "world: target build failed (" + this.width + "x"
						+ this.height + ", float=" + this.useFloatTargets + ")";
					System.out.println("[shaderpack] " + this.debugStatus);
				}
				return false;
			}
			this.uploadImages(textures);
			this.ensureHelpers();
			if (this.copyProgram == 0 || this.compositeProgram == 0 || this.linearizeProgram == 0) {
				this.debugStatus = "world: helper programs failed copy=" + this.copyProgram
					+ " composite=" + this.compositeProgram + " linearize=" + this.linearizeProgram;
				System.out.println("[shaderpack] " + this.debugStatus + " log="
					+ net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.programLog(0));
				return false;
			}
			this.worldUniforms = uniforms == null ? new HashMap<>() : uniforms;
			this.worldUniformsApplied.clear();
			this.worldSamplerProgram = -1;
			this.buildShadowUniforms();
			this.shadowCleared = false;
			this.shadowFrame++;
			this.shadowSamplerProgram = -1;
			this.inShadowPass = false;
			this.shadowUniformsApplied.clear();
			this.shadowDraws.clear();
			this.worldChainPasses = passSpecs == null ? new String[0] : passSpecs;
			this.parseWorldSpecs(worldSpecs);
			if (!this.worldProgramByKind.containsKey("solid")) {
				this.debugStatus = "world: no solid terrain program";
				System.out.println("[shaderpack] " + this.debugStatus);
				return false;
			}
			this.worldDrawCalls = 0;
			this.cloudPackReady = false;
			this.createBlockIdTexture(blockIdTable, blockIdRows);
			this.ensureWorldTargets();
			this.clearWorldTargets();
			this.worldCaptured = false;
			this.worldDeferredDone = false;
			this.worldPrepareDone = false;
			this.worldActive = true;
			// prepare* runs before the terrain G-buffer in Iris. Running it after
			// terrain made MakeUp's fullscreen sky overwrite colortex1 (the scene),
			// leaving only sky, particles and block entities visible.
			this.runPreparePasses();
			this.debugStatus = "world: active kinds=" + this.worldProgramByKind.keySet()
				+ " passes=" + this.worldChainPasses.length;
			if (!this.worldStartReported) {
				this.worldStartReported = true;
				Integer solid = this.worldProgramByKind.get("solid");
				if (solid != null) {
					System.out.println("[shaderpack] solid attribs pos="
						+ GlApi.glGetAttribLocation(solid, "iris_Position")
						+ " color=" + GlApi.glGetAttribLocation(solid, "iris_Color")
						+ " uv0=" + GlApi.glGetAttribLocation(solid, "iris_UV0")
						+ " uv2=" + GlApi.glGetAttribLocation(solid, "iris_UV2i")
						+ " normal=" + GlApi.glGetAttribLocation(solid, "iris_Normal"));
				}
				System.out.println("[shaderpack] world start: kinds=" + this.worldProgramByKind.keySet()
					+ " passes=" + this.worldChainPasses.length
					+ " floatTargets=" + this.useFloatTargets
					+ " scene=" + this.sceneTargetIndex
					+ " globalsBinding=" + this.packUboBindings.get(solid + ":iris_Globals")
					+ " chunkBinding=" + this.packUboBindings.get(solid + ":iris_ChunkSection"));
			}
			return true;
		} catch (OutOfMemoryError oom) {
			// Do not retry at the same size: a full-resolution target set can
			// exhaust the browser's WebGL/heap budget on the first frame. Drop
			// it and come back smaller; fallbackTargetScale stops after three
			// reductions and keeps vanilla from then on.
			this.worldActive = false;
			this.releaseTargets();
			this.debugStatus = "world: out of memory; retrying smaller";
			System.err.println("[shaderpack] " + this.debugStatus);
			this.fallbackTargetScale();
			return false;
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] world begin failed: " + throwable);
			this.worldActive = false;
			// Do not retry a failing target/helper build every frame; that turns a
			// transient failure into a permanent stall loop.
			if (++this.worldBeginFailures >= 3) {
				this.failed = true;
				this.worldFailed = true;
				this.debugStatus = "world: disabled after repeated begin failures";
				System.out.println("[shaderpack] " + this.debugStatus);
			}
			return false;
		}
	}

	private void parseWorldSpecs(final String[] specs) {
		this.worldProgramByKind.clear();
		this.worldBuffersByKind.clear();
		this.worldBlendByKind.clear();
		this.worldScaleByKind.clear();
		this.worldAlphaTestByKind.clear();
		if (specs == null) {
			return;
		}
		for (String spec : specs) {
			if (spec == null || spec.isEmpty()) {
				continue;
			}
			String[] parts = spec.split("\\|", -1);
			if (parts.length < 4) {
				continue;
			}
			String kind = parts[0];
			int program;
			try {
				program = Integer.parseInt(parts[1].trim());
			} catch (NumberFormatException ignored) {
				continue;
			}
			if (program == 0) {
				continue;
			}
			int[] buffers;
			if (parts[2].isEmpty()) {
				buffers = new int[] { 0 };
			} else {
				String[] text = parts[2].split(",");
				buffers = new int[text.length];
				try {
					for (int i = 0; i < text.length; i++) {
						buffers[i] = Integer.parseInt(text[i].trim());
					}
				} catch (NumberFormatException ignored) {
					buffers = new int[] { 0 };
				}
			}
			this.worldProgramByKind.put(kind, program);
			this.worldBuffersByKind.put(kind, buffers);
			if ("solid".equals(kind) && buffers.length > 0) {
				this.sceneTargetIndex = buffers[0];
			}
			this.worldBlendByKind.put(kind, parts[3]);
			float scaleX = parts.length > 4 ? parseFloat(parts[4], 1.0F) : 1.0F;
			float scaleY = parts.length > 5 ? parseFloat(parts[5], 1.0F) : scaleX;
			this.worldScaleByKind.put(kind, Math.min(scaleX, scaleY));
			this.worldAlphaTestByKind.put(kind, parts.length > 6 ? parts[6] : "");
		}
	}

	private static float parseFloat(final String value, final float fallback) {
		try {
			return Float.parseFloat(value.trim());
		} catch (RuntimeException ignored) {
			return fallback;
		}
	}

	private void createBlockIdTexture(final byte[] bytes, final int rows) {
		if (bytes == null) {
			return;
		}
		if (this.blockIdTexture != 0 && this.blockIdTextureRows == rows && this.blockIdLastBytes == bytes) {
			return;
		}
		this.blockIdLastBytes = bytes;
		if (this.blockIdTexture != 0 && this.blockIdTextureRows == rows) {
			GlApi.glBindTexture(GL_TEXTURE_2D, this.blockIdTexture);
			GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, rows, 0, GL_RGBA, GL_UNSIGNED_BYTE,
				ByteBuffer.wrap(bytes));
			return;
		}
		if (this.blockIdTexture != 0) {
			GlApi.glDeleteTextures(this.blockIdTexture);
		}
		this.blockIdTexture = GlApi.glGenTextures();
		this.blockIdTextureRows = rows;
		GlApi.glBindTexture(GL_TEXTURE_2D, this.blockIdTexture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, rows, 0, GL_RGBA, GL_UNSIGNED_BYTE,
			ByteBuffer.wrap(bytes));
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
	}

	private void ensureWorldTargets() {
		if (this.worldFbo == 0) {
			this.worldFbo = GlApi.glGenFramebuffers();
		}
		if (this.worldCurrent == null || this.worldCurrent.width != this.width
			|| this.worldCurrent.height != this.height) {
			this.destroyTarget(this.worldCurrent);
			this.worldCurrent = this.createColorTarget(-4, this.width, this.height, false, false, "RGBA8");
		}
		if (this.vanillaDepthTexture == 0) {
			this.vanillaDepthTexture = GlApi.glGenTextures();
			GlApi.glBindTexture(GL_TEXTURE_2D, this.vanillaDepthTexture);
			GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, this.width, this.height, 0,
				GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer)null);
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
			this.vanillaDepthFramebuffer = GlApi.glGenFramebuffers();
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.vanillaDepthFramebuffer);
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D,
				this.vanillaDepthTexture, 0);
			GlApi.glDrawBuffers(new int[] { 0 });
			GlApi.glReadBuffer(0);
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		}
	}

	private void buildShadowUniforms() {
		this.shadowUniforms = new HashMap<>(this.worldUniforms);
		float[] smv = this.worldUniforms.get("shadowModelView");
		float[] sp = this.worldUniforms.get("shadowProjection");
		if (smv == null || sp == null || smv.length < 16 || sp.length < 16) {
			return;
		}
		float[] smvInv = this.worldUniforms.get("shadowModelViewInverse");
		float[] spInv = this.worldUniforms.get("shadowProjectionInverse");
		Matrix4f mv = new Matrix4f().set(smv);
		Matrix4f pr = new Matrix4f().set(sp);
		float[] mvp = new float[16];
		new Matrix4f(pr).mul(mv).get(mvp);
		float[] normal = new float[9];
		Matrix3f n3 = new Matrix3f(mv);
		if (Math.abs(n3.determinant()) > 1.0E-8F) {
			n3.invert().transpose();
		}
		n3.get(normal);
		this.shadowUniforms.put("gbufferModelView", smv);
		this.shadowUniforms.put("iris_gbModelView", smv);
		this.shadowUniforms.put("gbufferProjection", sp);
		this.shadowUniforms.put("iris_gbProjection", sp);
		this.shadowUniforms.put("gbufferModelViewInverse", smvInv);
		this.shadowUniforms.put("iris_gbModelViewInverse", smvInv);
		this.shadowUniforms.put("gbufferProjectionInverse", spInv);
		this.shadowUniforms.put("iris_gbProjectionInverse", spInv);
		this.shadowUniforms.put("gbufferModelViewProjection", mvp);
		this.shadowUniforms.put("iris_gbModelViewProjection", mvp);
		this.shadowUniforms.put("shadowModelViewProjection", mvp);
		this.shadowUniforms.put("iris_gbNormalMatrix", normal);
		this.shadowUniforms.put("iris_NormalMatrix", normal);
	}

	private void ensureShadowTargets() {
		if (this.shadowDepthTexture != 0) {
			return;
		}
		this.shadowDepthTexture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, this.shadowDepthTexture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, SHADOW_RES, SHADOW_RES, 0,
			GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer)null);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

		this.shadowColorTexture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, this.shadowColorTexture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SHADOW_RES, SHADOW_RES, 0, GL_RGBA,
			GL_UNSIGNED_BYTE, (ByteBuffer)null);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

		this.shadowFbo = GlApi.glGenFramebuffers();
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.shadowFbo);
		GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D,
			this.shadowColorTexture, 0);
		GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D,
			this.shadowDepthTexture, 0);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			System.err.println("[shaderpack] shadow framebuffer incomplete");
			this.shadowFbo = 0;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);

		this.shadowCompareSampler = GlApi.glGenSamplers();
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_COMPARE_MODE,
			GL_COMPARE_REF_TO_TEXTURE);
		GlApi.glSamplerParameteri(this.shadowCompareSampler, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
	}

	private static final class ShadowDraw {
		final String kind;
		final WebGL2Program vanillaProgram;
		final int atlasTexture;
		final int lightmapTexture;
		final Runnable draw;

		ShadowDraw(final String kind, final WebGL2Program vanillaProgram, final int atlasTexture,
				final int lightmapTexture, final Runnable draw) {
			this.kind = kind;
			this.vanillaProgram = vanillaProgram;
			this.atlasTexture = atlasTexture;
			this.lightmapTexture = lightmapTexture;
			this.draw = draw;
		}
	}

	/**
	 * Queues one opaque terrain group for the frame's shadow pass. The shadow
	 * map must be complete before deferred lighting, so groups are replayed once
	 * after all opaque terrain has been recorded instead of per-group (the old
	 * interleaved pass only ever contained the group currently being drawn).
	 */
	public void queueShadowDraw(final String kind, final WebGL2Program vanillaProgram,
			final int atlasTexture, final int lightmapTexture, final Runnable draw) {
		if (this.worldActive && draw != null) {
			this.shadowDraws.add(new ShadowDraw(kind, vanillaProgram, atlasTexture, lightmapTexture, draw));
		}
	}

	/** Runs the complete terrain shadow pass once per shadow frame. */
	public boolean runShadowPass() {
		if (!this.worldActive) {
			this.shadowDraws.clear();
			return false;
		}
		if ((this.shadowFrame & 1) != 0 || this.shadowDraws.isEmpty()) {
			this.shadowDraws.clear();
			return false;
		}
		this.ensureShadowTargets();
		if (this.shadowFbo == 0) {
			return false;
		}
		boolean drew = false;
		try {
			for (ShadowDraw draw : this.shadowDraws) {
				if (this.beginShadowDraw(draw.kind, draw.vanillaProgram, draw.atlasTexture,
						draw.lightmapTexture)) {
					draw.draw.run();
					drew = true;
				}
			}
			this.endShadowDraw();
		} catch (Throwable throwable) {
			this.endShadowDraw();
			System.err.println("[shaderpack] shadow replay failed: " + throwable);
		} finally {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glViewport(0, 0, this.width, this.height);
			GlApi.glActiveTexture(GL_TEXTURE0);
		}
		this.shadowDraws.clear();
		return drew;
	}

	/** Redirects a solid/cutout section group into the pack's shadow map. */
	public boolean beginShadowDraw(final String kind, final WebGL2Program vanillaProgram,
			final int atlasTexture, final int lightmapTexture) {
		if (!this.worldActive || (this.shadowFrame & 1) != 0) {
			return false;
		}
		// The shadow pass and the world pass use different sampler layouts on the
		// same units; force the world pass to rebind after this.
		this.worldSamplerProgram = -1;
		Integer programBoxed = this.worldProgramByKind.get("shadow_" + kind);
		if (programBoxed == null || programBoxed == 0) {
			programBoxed = this.worldProgramByKind.get("shadow");
		}
		if (programBoxed == null || programBoxed == 0) {
			return false;
		}
		this.ensureShadowTargets();
		if (this.shadowFbo == 0) {
			return false;
		}
		int program = programBoxed;
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.shadowFbo);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, SHADOW_RES, SHADOW_RES);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glEnable(GL_DEPTH_TEST);
		GlApi.glDepthFunc(GL_LEQUAL);
		GlApi.glDepthMask(true);
		GlApi.glColorMask(true, true, true, true);
		if (!this.shadowCleared) {
			GlApi.glClearColor(1.0F, 1.0F, 1.0F, 1.0F);
			GlApi.glClearDepth(1.0D);
			GlApi.glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
			this.shadowCleared = true;
			this.shadowValid = true;
		}
		GlApi.glUseProgram(program);
		this.currentWorldProgram = program;
		this.mapWorldUbo(program, vanillaProgram, "iris_Globals", "Globals");
		this.mapWorldUbo(program, vanillaProgram, "iris_ChunkSection", "ChunkSection");
		this.inShadowPass = true;
		if (program != this.shadowSamplerProgram) {
			this.bindWorldSamplers(program, atlasTexture, lightmapTexture, null);
			this.shadowSamplerProgram = program;
		}
		if (this.shadowUniformsApplied.add(program)) {
			this.applyUniforms(program, this.shadowUniforms);
		}
		boolean cutout = "cutout".equals(kind);
		this.setIntUniform(program, "renderStage", cutout ? STAGE_TERRAIN_CUTOUT : STAGE_TERRAIN_SOLID);
		float alphaRef = cutout ? 0.1F : 0.0F;
		this.setFloatUniform(program, "alphaTestRef", alphaRef);
		this.setFloatUniform(program, "iris_AlphaTestRef", alphaRef);
		return true;
	}

	public void endShadowDraw() {
		this.inShadowPass = false;
	}

	private void clearWorldTargets() {
		GlApi.glDisable(GL_SCISSOR_TEST);
		for (Target target : this.targets) {
			if (target == null || (!target.clear && target.index != 0)) {
				continue;
			}
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			GlApi.glColorMask(true, true, true, true);
			GlApi.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
			GlApi.glClear(GL_COLOR_BUFFER_BIT);
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.depthFramebuffer);
		GlApi.glDrawBuffers(new int[] { 0 });
		GlApi.glDepthMask(true);
		GlApi.glClearDepth(1.0D);
		GlApi.glClear(GL_DEPTH_BUFFER_BIT);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	/**
	 * Redirects the current vanilla terrain draw into the pack G-buffer. The encoder
	 * has already run the vanilla pipeline setup (VAO, Globals UBO, textures); this
	 * binds the pack FBO/program and rebinds the sampled inputs the pack expects.
	 */
	public boolean beginWorldDraw(final String kind, final WebGL2Program vanillaProgram,
			final int atlasTexture, final int lightmapTexture) {
		this.shadowSamplerProgram = -1;
		Integer programBoxed = this.worldProgramByKind.get(kind);
		if (!this.worldActive || programBoxed == null || programBoxed == 0) {
			return false;
		}
		int program = programBoxed;
		int[] buffers = this.worldBuffersByKind.get(kind);
		if (buffers == null || buffers.length == 0) {
			buffers = new int[] { 0 };
		}
		boolean water = "water".equals(kind);

		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.worldFbo);
		int bufferCount = Math.min(buffers.length, 8);
		int[] attachments = new int[bufferCount];
		for (int i = 0; i < bufferCount; i++) {
			int index = buffers[i];
			Target target = index >= 0 && index < MAX_TARGETS ? this.targets[index] : null;
			if (target != null) {
				GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D,
					target.texture, 0);
			} else {
				GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, 0, 0);
			}
			attachments[i] = index >= 0 ? GL_COLOR_ATTACHMENT0 + i : 0;
		}
		for (int i = bufferCount; i < 8; i++) {
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, 0, 0);
		}
		GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D,
			this.depthTexture, 0);
		GlApi.glDrawBuffers(attachments);
		GlApi.glViewport(0, 0, this.width, this.height);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glEnable(GL_DEPTH_TEST);
		GlApi.glDepthFunc(GL_LEQUAL);
		GlApi.glDepthMask(!water);
		GlApi.glColorMask(true, true, true, true);
		// Match the reference runtime: only blend when the pack declares a blend
		// override. Photon's gbuffers_water has blend=off; its composite pass does
		// the water transparency using the colour target's alpha.
		String blend = this.worldBlendByKind.getOrDefault(kind, "");
		if (blend != null && !blend.isEmpty()) {
			GlApi.glEnable(GL_BLEND);
			this.applyWorldBlend(blend, water);
		} else {
			GlApi.glDisable(GL_BLEND);
		}

		GlApi.glUseProgram(program);
		this.mapWorldUbo(program, vanillaProgram, "iris_Globals", "Globals");
		this.mapWorldUbo(program, vanillaProgram, "iris_ChunkSection", "ChunkSection");
		if (program != this.worldSamplerProgram) {
			this.bindWorldSamplers(program, atlasTexture, lightmapTexture, buffers);
			this.worldSamplerProgram = program;
		}
		// Uniform values are program state and survive useProgram switches, so
		// applying the per-frame set once per program avoids hundreds of calls per
		// section group (64 groups/frame on a normal view).
		if (this.worldUniformsApplied.add(program)) {
			this.applyUniforms(program, this.worldUniforms);
		}
		String alpha = this.worldAlphaTestByKind.get(kind);
		float alphaRef = water || "cutout".equals(kind) ? 0.1F : 0.0F;
		if (alpha != null && !alpha.isEmpty()) {
			try {
				alphaRef = Float.parseFloat(alpha.trim());
			} catch (NumberFormatException ignored) {
				// keep the default
			}
		}
		this.setFloatUniform(program, "alphaTestRef", alphaRef);
		this.setFloatUniform(program, "iris_AlphaTestRef", alphaRef);
		return true;
	}

	private void applyWorldBlend(final String spec, final boolean water) {
		int src = GL_SRC_ALPHA;
		int dst = GL_ONE_MINUS_SRC_ALPHA;
		int srcAlpha = GL_ONE;
		int dstAlpha = GL_ONE_MINUS_SRC_ALPHA;
		if (spec != null && !spec.isEmpty()) {
			String[] tokens = spec.trim().toUpperCase(java.util.Locale.ROOT).split("[\\s,]+");
			if (tokens.length >= 2) {
				src = blendFactor(tokens[0], src);
				dst = blendFactor(tokens[1], dst);
			}
			if (tokens.length >= 4) {
				srcAlpha = blendFactor(tokens[2], srcAlpha);
				dstAlpha = blendFactor(tokens[3], dstAlpha);
			} else {
				srcAlpha = src;
				dstAlpha = dst;
			}
		}
		if (water && spec != null && spec.isEmpty()) {
			dstAlpha = GL_ONE_MINUS_SRC_ALPHA;
		}
		GlApi.glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
		GlApi.glBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
	}

	private static int blendFactor(final String name, final int fallback) {
		switch (name) {
			case "ZERO": return GL_ZERO;
			case "ONE": return GL_ONE;
			case "SRC_COLOR": return GL_SRC_COLOR;
			case "ONE_MINUS_SRC_COLOR": return GL_ONE_MINUS_SRC_COLOR;
			case "DST_COLOR": return GL_DST_COLOR;
			case "ONE_MINUS_DST_COLOR": return GL_ONE_MINUS_DST_COLOR;
			case "SRC_ALPHA": return GL_SRC_ALPHA;
			case "ONE_MINUS_SRC_ALPHA": return GL_ONE_MINUS_SRC_ALPHA;
			case "DST_ALPHA": return GL_DST_ALPHA;
			case "ONE_MINUS_DST_ALPHA": return GL_ONE_MINUS_DST_ALPHA;
			default: return fallback;
		}
	}

	private void mapWorldUbo(final int program, final WebGL2Program vanillaProgram,
			final String packName, final String vanillaName) {
		int block = GlApi.glGetUniformBlockIndex(program, packName);
		if (block < 0) {
			return;
		}
		int binding = -1;
		if (vanillaProgram != null) {
			WebGL2Uniform uniform = vanillaProgram.getUniform(vanillaName);
			if (uniform instanceof WebGL2Uniform.Ubo ubo) {
				binding = ubo.blockBinding();
			}
		}
		if (binding < 0) {
			// The vanilla program may not expose the built-in block on this path.
			// Give the pack block a dedicated binding and bind the slice directly
			// in bindWorldUbo() below instead of leaving it at the default 0.
			binding = packName.equals("iris_Globals") ? 14 : 15;
		}
		GlApi.glUniformBlockBinding(program, block, binding);
		this.packUboBindings.put(program + ":" + packName, binding);
	}

	/** Binds a per-draw UBO slice to the pack program's own block binding. */
	public void bindWorldUbo(final String vanillaName, final GpuBufferSlice slice) {
		if (slice == null || this.currentWorldProgram == 0) {
			return;
		}
		String packName = "Globals".equals(vanillaName) ? "iris_Globals"
			: "ChunkSection".equals(vanillaName) ? "iris_ChunkSection" : null;
		if (packName == null) {
			return;
		}
		Integer binding = this.packUboBindings.get(this.currentWorldProgram + ":" + packName);
		if (binding == null) {
			return;
		}
		WebGL2Buffer buffer = (WebGL2Buffer) slice.buffer();
		GlApi.glBindBufferRange(0x8A31, binding, buffer.handle(), slice.offset(), slice.length());
	}

	private int currentWorldProgram;
	private int sceneTargetIndex;
	private final java.util.Map<String, Integer> packUboBindings = new java.util.HashMap<>();

	/** Sets the per-draw stage uniforms; the chunk row itself comes from the ChunkSection UBO. */
	public void setWorldChunk(final String kind) {
		Integer programBoxed = this.worldProgramByKind.get(kind);
		if (programBoxed == null || programBoxed == 0) {
			return;
		}
		int program = programBoxed;
		int stage;
		switch (kind) {
			case "water": stage = STAGE_TERRAIN_TRANSLUCENT; break;
			case "cutout": stage = STAGE_TERRAIN_CUTOUT; break;
			default: stage = STAGE_TERRAIN_SOLID; break;
		}
		this.setIntUniform(program, "renderStage", stage);
	}

	private void bindWorldSamplers(final int program, final int atlasTexture, final int lightmapTexture,
			final int[] writtenBuffers) {
		this.worldAtlasUnit = -1;
		this.worldLightmapUnit = -1;
		List<Object[]> active = this.activeUniforms(program);
		int unit = 0;
		int maxUnits = GlApi.glGetInteger(34930);
		if (maxUnits <= 0) {
			maxUnits = 16;
		}
		for (Object[] info : active) {
			String name = (String)info[0];
			int type = (Integer)info[1];
			int samplerTarget = samplerTarget(type);
			if (samplerTarget == 0) {
				continue;
			}
			String base = stripArray(name);
			int texture = this.resolveWorldTexture(program, base, type, writtenBuffers,
				atlasTexture, lightmapTexture);
			if (texture == 0) {
				texture = this.fallbackTexture(samplerTarget);
			}
			if (unit >= maxUnits) {
				break;
			}
			GlApi.glActiveTexture(GL_TEXTURE0 + unit);
			GlApi.glBindTexture(samplerTarget, texture);
			boolean compare = type == 35682
				&& (base.equals("shadowtex1") || base.equals("watershadow"))
				&& this.shadowCompareSampler != 0;
			GlApi.glBindSampler(unit, compare ? this.shadowCompareSampler : 0);
			GlApi.glUniform1i(this.location(program, name), unit);
			if (base.equals("gtexture") || base.equals("texture") || base.equals("tex")) {
				this.worldAtlasUnit = unit;
			} else if (base.equals("lightmap")) {
				this.worldLightmapUnit = unit;
			}
			unit++;
		}
		GlApi.glActiveTexture(GL_TEXTURE0);
	}

	public int worldAtlasUnit() {
		return this.worldAtlasUnit;
	}

	public int worldLightmapUnit() {
		return this.worldLightmapUnit;
	}

	private int resolveWorldTexture(final int program, final String sampler, final int samplerType,
			final int[] writtenBuffers, final int atlasTexture, final int lightmapTexture) {
		if (sampler.startsWith("depthtex")) {
			// The depth texture is attached to the draw FBO; sampling it would form
			// a feedback loop. Terrain/water never need the current depth.
			return 0;
		}
		if (sampler.equals("shadowtex0") || sampler.equals("shadowtex1")
				|| sampler.equals("watershadow") || sampler.equals("shadowcolor0")
				|| sampler.equals("castle_shadow_pack")) {
			if (this.inShadowPass) {
				return 0; // the shadow map is the current draw target
			}
			return this.resolveTexture(program, sampler, samplerType, null);
		}
		if (sampler.startsWith("colortex")) {
			try {
				int index = Integer.parseInt(sampler.substring("colortex".length()));
				if (writtenBuffers != null && contains(writtenBuffers, index)) {
					return 0; // attached to the draw FBO
				}
				return this.resolveTexture(program, sampler, samplerType, null);
			} catch (NumberFormatException ignored) {
				return 0;
			}
		}
		if (sampler.startsWith("gaux")) {
			return 0;
		}
		switch (sampler) {
			case "gtexture":
			case "texture":
			case "tex":
			case "gaux4":
				return atlasTexture;
			case "lightmap":
				return lightmapTexture;
			case "iris_BlockIdTable":
				return this.blockIdTexture;
			default:
				return this.resolveTexture(program, sampler, samplerType, writtenBuffers);
		}
	}

	private void setIntUniform(final int program, final String name, final int value) {
		int location = this.location(program, name);
		if (location >= 0) {
			GlApi.glUniform1i(location, value);
		}
	}

	private void setFloatUniform(final int program, final String name, final float value) {
		int location = this.location(program, name);
		if (location >= 0) {
			GlApi.glUniform1f(location, value);
		}
	}

	/** Saves the level colour/depth before the held item clears depth. */
	public boolean captureWorldFrame(final Object mainColorObject, final Object mainDepthObject,
			final int frameWidth, final int frameHeight) {
		if (!this.worldActive || !this.initialized || this.targets[0] == null
				|| this.sceneBackup == null || !(mainColorObject instanceof WebGL2Texture)) {
			return false;
		}
		try {
			WebGL2Texture mainColor = (WebGL2Texture)mainColorObject;
			WebGL2Texture mainDepth = mainDepthObject instanceof WebGL2Texture
				? (WebGL2Texture)mainDepthObject : null;
			int colorTexture = GlApi.registerExternalTexture(mainColor.glId());
			this.copyColorToTarget(this.sceneBackup, colorTexture, frameWidth, frameHeight);
			if (mainDepth != null) {
				int depthTexture = GlApi.registerExternalTexture(mainDepth.glId());
				this.copyDepthTexture(depthTexture, frameWidth, frameHeight);
			}
			this.worldCaptured = true;
			return true;
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] world capture failed: " + throwable);
			return false;
		}
	}

	private void copyColorToTarget(final Target destination, final int sourceTexture, final int w,
			final int h) {
		if (destination == null || this.copyProgram == 0) {
			return;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, destination.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, destination.width, destination.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glColorMask(true, true, true, true);
		int program = this.scaleCopyProgram != 0 ? this.scaleCopyProgram : this.copyProgram;
		GlApi.glUseProgram(program);
		int location = this.location(program, "castle_source");
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, sourceTexture);
		GlApi.glBindSampler(0, 0);
		GlApi.glUniform1i(location, 0);
		this.drawFullscreen(program);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	private void copyDepthTexture(final int sourceTexture, final int w, final int h) {
		if (this.vanillaDepthFramebuffer == 0 || this.vanillaDepthTexture == 0) {
			return;
		}
		int readFbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
			GlApi.glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D,
				sourceTexture, 0);
			GlApi.glReadBuffer(0);
			if (GlApi.glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
				return;
			}
			GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.vanillaDepthFramebuffer);
			GlApi.glDrawBuffers(new int[] { 0 });
			GlApi.glBlitFramebuffer(0, 0, w, h, 0, 0, this.width, this.height,
				GL_DEPTH_BUFFER_BIT, GL_NEAREST);
		} finally {
			GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
			GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(readFbo);
		}
	}

	/**
	 * Runs the pack's prepare/deferred passes over the opaque G-buffer before
	 * translucent terrain, matching Iris's ordering (water is then shaded once).
	 */
	public boolean beforeTranslucent(final Object mainColorObject, final int frameWidth,
			final int frameHeight) {
		if (!this.worldActive || this.worldDeferredDone || !this.initialized
				|| this.targets[0] == null || this.worldUniforms == null
				|| this.worldChainPasses.length == 0) {
			return false;
		}
		try {
			this.seedSceneBase(mainColorObject);
			for (Pass pass : this.parsePasses(this.worldChainPasses)) {
				if (pass.program != 0 && isDeferredPass(pass.name)) {
					this.drawPass(pass, this.worldUniforms);
				}
			}
			GlApi.glUseProgram(0);
			GlApi.glBindVertexArray(0);
			GlApi.glActiveTexture(GL_TEXTURE0);
			GlApi.glBindTexture(GL_TEXTURE_2D, 0);
			this.worldDeferredDone = true;
			return true;
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] deferred-before-translucent failed: " + throwable);
			return false;
		}
	}

	/**
	 * Iris packs render the sky/entities into colortex0 before deferred. Castle
	 * draws terrain into the pack's material target (Photon uses colortex1) and
	 * skips the vanilla sky program, so seed colortex0 with the vanilla sky when
	 * the terrain program does not write there. Without this, deferred reads a
	 * cleared black scene and the frame stays black.
	 */
	private void seedSceneBase(final Object mainColorObject) {
		if (!this.seedSceneBase || !(mainColorObject instanceof WebGL2Texture)) {
			return;
		}
		if (this.targets[0] == null) {
			return;
		}
		int texture = GlApi.registerExternalTexture(((WebGL2Texture)mainColorObject).glId());
		// Keep the vanilla sky as a background for packs that do not draw their
		// own sky, but never overwrite pixels where the pack G-buffer already has
		// opaque geometry. Writing the whole vanilla frame here erased blocks for
		// packs whose scene target is colortex0 (Solas/Complementary).
		if (this.seedProgram != 0) {
			this.seedSceneWithDepth(texture);
		} else if (this.linearizeProgram != 0 && this.sceneBackup != null) {
			int[] solidBuffers = this.worldBuffersByKind.get("solid");
			if (solidBuffers != null) {
				for (int buffer : solidBuffers) {
					if (buffer == 0) {
						return;
					}
				}
			}
			this.linearizeFrame(texture);
		}
	}

	private void runPreparePasses() {
		if (this.worldPrepareDone || !this.worldActive) {
			return;
		}
		this.worldPrepareDone = true;
		for (Pass pass : this.parsePasses(this.worldChainPasses)) {
			if (pass.program != 0 && isPreparePass(pass.name)) {
				this.drawPass(pass, this.worldUniforms);
			}
		}
		GlApi.glUseProgram(0);
		GlApi.glBindVertexArray(0);
	}

	private void seedSceneWithDepth(final int sourceTexture) {
		Target target = this.targets[0];
		if (this.seedProgram == 0 || target == null) {
			return;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, this.width, this.height);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glEnable(GL_BLEND);
		GlApi.glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
		GlApi.glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
		GlApi.glUseProgram(this.seedProgram);
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, sourceTexture);
		GlApi.glBindSampler(0, 0);
		int location = this.location(this.seedProgram, "castle_seed_source");
		if (location >= 0) {
			GlApi.glUniform1i(location, 0);
		}
		GlApi.glActiveTexture(GL_TEXTURE0 + 1);
		GlApi.glBindTexture(GL_TEXTURE_2D, this.depthTexture);
		GlApi.glBindSampler(1, 0);
		location = this.location(this.seedProgram, "castle_pack_depth");
		if (location >= 0) {
			GlApi.glUniform1i(location, 1);
		}
		this.drawFullscreen(this.seedProgram);
		GlApi.glDisable(GL_BLEND);
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	private static boolean isDeferredPass(final String name) {
		return name.startsWith("deferred");
	}

	private static boolean isPreparePass(final String name) {
		return name.startsWith("prepare");
	}

	/** Runs the pack's deferred/composite/final chain over the G-buffer, then composites. */
	public boolean renderWorld(final Object mainColorObject, final Object mainDepthObject,
			final int frameWidth, final int frameHeight) {
		if (!this.worldActive || this.failed || this.worldFailed || !this.initialized
				|| this.targets[0] == null || !(mainColorObject instanceof WebGL2Texture)) {
			this.worldActive = false;
			return false;
		}
		try {
			WebGL2Texture mainColor = (WebGL2Texture)mainColorObject;
			WebGL2Texture mainDepth = mainDepthObject instanceof WebGL2Texture
				? (WebGL2Texture)mainDepthObject : null;
			int mainColorTexture = GlApi.registerExternalTexture(mainColor.glId());
			int mainDepthTexture = mainDepth == null ? 0
				: GlApi.registerExternalTexture(mainDepth.glId());
			if (!this.worldCaptured && mainDepth != null) {
				this.captureWorldFrame(mainColorObject, mainDepthObject, frameWidth, frameHeight);
			}
			// Keep the post-hand frame for the held item, which the pack never draws.
			this.copyColorToTarget(this.worldCurrent, mainColorTexture, frameWidth, frameHeight);

			if (!this.worldPrepareDone) {
				this.runPreparePasses();
			}
			List<Pass> passes = this.parsePasses(this.worldChainPasses);
			boolean finalRan = false;
			for (Pass pass : passes) {
				if (pass.program == 0 || isPreparePass(pass.name)) {
					continue;
				}
				if ("final".equals(pass.name)) {
					this.drawFinal(pass.program, mainColorTexture, this.worldUniforms);
					finalRan = true;
				} else if (this.worldDeferredDone && isDeferredPass(pass.name)) {
					// already shaded over the opaque G-buffer before translucents
				} else {
					this.drawPass(pass, this.worldUniforms);
				}
			}
			if (!finalRan) {
				this.copySceneToMain(mainColorTexture);
			}

			this.compositeWorld(mainColorTexture, mainDepthTexture, frameWidth, frameHeight);
			if (this.debugWorldFrames < 3) {
				this.debugWorldFrames++;
				this.printWorldSample();
			}
			GlApi.glUseProgram(0);
			GlApi.glBindVertexArray(0);
			GlApi.glActiveTexture(GL_TEXTURE0);
			GlApi.glBindTexture(GL_TEXTURE_2D, 0);
			this.worldActive = false;
			return true;
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] world render failed, disabling the world path: " + throwable);
			throwable.printStackTrace();
			this.worldActive = false;
			return false;
		}
	}

	private void copySceneToMain(final int mainColorTexture) {
		int scene = 0;
		int[] solid = this.worldBuffersByKind.get("solid");
		if (solid != null && solid.length > 0 && solid[0] >= 0 && solid[0] < MAX_TARGETS) {
			scene = solid[0];
		}
		Target source = this.targets[scene];
		int program = this.copyProgram != 0 ? this.copyProgram : this.scaleCopyProgram;
		if (source == null || program == 0) {
			return;
		}
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D,
				mainColorTexture, 0);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			GlApi.glViewport(0, 0, this.width, this.height);
			GlApi.glDisable(GL_BLEND);
			GlApi.glDisable(GL_DEPTH_TEST);
			GlApi.glDisable(GL_CULL_FACE);
			GlApi.glDisable(GL_SCISSOR_TEST);
			GlApi.glColorMask(true, true, true, true);
			GlApi.glUseProgram(program);
			int location = this.location(program, "castle_source");
			GlApi.glActiveTexture(GL_TEXTURE0);
			GlApi.glBindTexture(GL_TEXTURE_2D, source.texture);
			GlApi.glBindSampler(0, 0);
			GlApi.glUniform1i(location, 0);
			this.drawFullscreen(program);
		} finally {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	private void compositeWorld(final int mainColorTexture, final int mainDepthTexture, final int w,
			final int h) {
		if (this.compositeProgram == 0 || this.sceneBackup == null || this.worldCurrent == null) {
			return;
		}
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D,
				mainColorTexture, 0);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			GlApi.glViewport(0, 0, w, h);
			GlApi.glDisable(GL_DEPTH_TEST);
			GlApi.glDisable(GL_CULL_FACE);
			GlApi.glDisable(GL_SCISSOR_TEST);
			GlApi.glColorMask(true, true, true, true);
			// The pack final already wrote the scene to the main target. Overlay
			// vanilla entities/hand only where the composite shader selects them;
			// alpha 0 keeps the pack pixel, so no extra full-res result buffer.
			GlApi.glEnable(GL_BLEND);
			GlApi.glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
			GlApi.glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
			GlApi.glUseProgram(this.compositeProgram);
			this.bindCompositeTexture("castle_world", this.sceneBackup.texture, 0);
			this.bindCompositeTexture("castle_current", this.worldCurrent.texture, 1);
			this.bindCompositeTexture("castle_pack_depth", this.depthTexture, 2);
			this.bindCompositeTexture("castle_world_depth", this.vanillaDepthTexture, 3);
			this.bindCompositeTexture("castle_hand_depth", mainDepthTexture, 4);
			this.drawFullscreen(this.compositeProgram);
			GlApi.glDisable(GL_BLEND);
		} finally {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	private void bindCompositeTexture(final String name, final int texture, final int unit) {
		int location = this.location(this.compositeProgram, name);
		GlApi.glActiveTexture(GL_TEXTURE0 + unit);
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		GlApi.glBindSampler(unit, 0);
		GlApi.glUniform1i(location, unit);
	}

	private void printWorldSample() {
		try {
			int x = this.width / 2;
			int y = Math.max(1, this.height / 3);
			boolean nan = this.useFloatTargets && this.targetHasNaN(this.targets[0], x, y);
			int scene = 0;
			int[] solid = this.worldBuffersByKind.get("solid");
			if (solid != null && solid.length > 0 && solid[0] >= 0) {
				scene = solid[0];
			}
			this.debugStatus = "world: draws=" + this.worldDrawCalls
				+ " scene" + scene + "=" + readTarget(this.targets[scene], x, y)
				+ " scene0=" + readTarget(this.targets[0], x, y)
				+ " passes=" + this.worldChainPasses.length
				+ (nan ? " (NaN at scene0; continuing)" : "");
		} catch (Throwable throwable) {
			this.debugStatus = "world: sample failed " + throwable;
		}
	}

	public String debugStatus() {
		return this.debugStatus;
	}

	private boolean targetHasNaN(final Target target, final int x, final int y) {
		if (target == null) {
			return false;
		}
		float[] pixel = new float[4];
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, target.framebuffer);
		GlApi.glReadBuffer(GL_COLOR_ATTACHMENT0);
		GlApi.glReadPixels(x, y, 1, 1, GL_RGBA, GL_FLOAT, pixel);
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
		return Float.isNaN(pixel[0]) || Float.isNaN(pixel[1]) || Float.isNaN(pixel[2]);
	}

	private String readTarget(final Target target, final int x, final int y) {
		if (target == null) {
			return "null";
		}
		float[] pixel = new float[4];
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, target.framebuffer);
		GlApi.glReadBuffer(GL_COLOR_ATTACHMENT0);
		GlApi.glReadPixels(x, y, 1, 1, GL_RGBA, GL_FLOAT, pixel);
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
		return "(" + pixel[0] + "," + pixel[1] + "," + pixel[2] + "," + pixel[3] + ")";
	}

	public void noteDrawGroup(final int count) {
		this.worldDrawCalls += count;
	}

	/** Chooses the pack G-buffer size: vanilla's size capped at {@link #MAX_PACK_PIXELS}. */
	private void updateRenderSize(final int frameWidth, final int frameHeight) {
		this.frameWidth = frameWidth;
		this.frameHeight = frameHeight;
		long pixels = Math.max(1L, (long)frameWidth * (long)frameHeight);
		double scale = Math.sqrt((double)MAX_PACK_PIXELS / (double)pixels);
		if (scale > 1.0D) {
			scale = 1.0D;
		}
		scale *= this.targetScale;
		this.width = Math.max(1, (int)Math.round(frameWidth * scale));
		this.height = Math.max(1, (int)Math.round(frameHeight * scale));
	}

	/**
	 * Drops the half-built target set and retries smaller. WebGL memory limits are
	 * not queryable, so target creation failure is the only reliable signal; the
	 * old code disabled the pack permanently at the first failure.
	 */
	private void fallbackTargetScale() {
		float next = this.targetScale * 0.6F;
		String previous = this.debugStatus;
		this.release();
		if (next >= 0.3F) {
			this.targetScale = next;
			this.scaleRetryPending = true;
			this.debugStatus = "world: targets too large; retrying at "
				+ Math.round(next * 100.0F) + "% (" + previous + ")";
			System.out.println("[shaderpack] " + this.debugStatus);
		} else {
			this.failed = true;
			this.worldFailed = true;
			this.targetBuildFailed = true;
			this.debugStatus = "world: targets do not fit in GPU memory; using vanilla";
			System.err.println("[shaderpack] " + this.debugStatus);
		}
	}

	private boolean ensureTargets(final int frameWidth, final int frameHeight, final String spec) {
		if (this.initialized && this.width == frameWidth && this.height == frameHeight) {
			return true;
		}
		if (this.targetBuildFailed) {
			return false;
		}
		if (!this.targetBuildActive || this.width != frameWidth || this.height != frameHeight) {
			// Incremental build (reference ShaderPackRuntime.buildSteps): allocating
			// 16 targets in one frame is the peak that OOM'd the wasm heap.
			this.release();
			this.width = frameWidth;
			this.height = frameHeight;
			this.targetBuildLines = spec == null ? new String[0] : spec.split(";");
			this.targetBuildIndex = 0;
			this.useFloatTargets = true;
			this.targetBuildActive = true;
		}
		this.buildTargetsStep();
		return this.initialized;
	}

	public boolean buildingTargets() {
		return this.targetBuildActive;
	}

	private void buildTargetsStep() {
		if (!this.targetBuildActive) {
			return;
		}
		int made = 0;
		while (this.targetBuildIndex < this.targetBuildLines.length && made < 2) {
			String line = this.targetBuildLines[this.targetBuildIndex++];
			if (!line.isEmpty() && !this.createTargetFromLine(line)) {
				if (this.useFloatTargets) {
					System.out.println("[shaderpack] target format failed; retrying RGBA8");
					this.releaseTargets();
					this.useFloatTargets = false;
					this.targetBuildIndex = 0;
					made = 0;
					continue;
				}
				System.out.println("[shaderpack] RGBA8 target build failed");
				this.fallbackTargetScale();
				return;
			}
			made++;
		}
		if (this.targetBuildIndex < this.targetBuildLines.length) {
			return; // continue next frame
		}
		if (this.targets[0] == null) {
			this.targets[0] = this.createColorTarget(0, this.width, this.height, false, false, "RGBA16F");
			if (this.targets[0] == null) {
				this.fallbackTargetScale();
				return;
			}
		}
		if (this.sceneBackup == null) {
			this.sceneBackup = this.createColorTarget(-1, this.targets[0].width, this.targets[0].height,
				false, false, this.targets[0].format);
			if (this.sceneBackup == null) {
				this.fallbackTargetScale();
				return;
			}
		}
		if (this.depthTexture == 0 && !this.createDepthTarget()) {
			this.fallbackTargetScale();
			return;
		}
		this.initialized = true;
		this.targetBuildActive = false;
		this.scaleRetryPending = false;
	}

	private boolean createTargetFromLine(final String line) {
		String[] f = line.split(",");
		if (f.length < 7) {
			return true;
		}
		int index;
		float sizeW;
		float sizeH;
		boolean relative;
		boolean clear;
		boolean mipmap;
		boolean nearest;
		String format = f.length >= 8 ? f[7].trim() : "RGBA16F";
		try {
			index = Integer.parseInt(f[0].trim());
			sizeW = Float.parseFloat(f[1].trim());
			sizeH = Float.parseFloat(f[2].trim());
			relative = f[3].trim().equals("1");
			clear = f[4].trim().equals("1");
			mipmap = f[5].trim().equals("1");
			nearest = f[6].trim().equals("1");
		} catch (NumberFormatException exception) {
			return true;
		}
		if (index < 0 || index >= MAX_TARGETS) {
			return true;
		}
		int w = relative ? Math.max(1, Math.round(this.width * sizeW)) : Math.max(1, (int)sizeW);
		int h = relative ? Math.max(1, Math.round(this.height * sizeH)) : Math.max(1, (int)sizeH);
		Target target = this.createColorTarget(index, w, h, mipmap, nearest, format);
		if (target == null) {
			System.out.println("[shaderpack] color target " + index + " " + w + "x" + h
				+ " format=" + format + " failed (float=" + this.useFloatTargets + ")");
			return false;
		}
		target.clear = clear;
		this.targets[index] = target;
		return true;
	}

	private Target createColorTarget(final int index, final int w, final int h, final boolean mipmap,
			final boolean nearest) {
		return this.createColorTarget(index, w, h, mipmap, nearest, "RGBA16F");
	}

	private Target createColorTarget(final int index, final int w, final int h, final boolean mipmap,
			final boolean nearest, final String formatName) {
		int internal = this.internalFormat(formatName);
		int format = this.pixelFormat(internal);
		int type = this.pixelType(internal);
		int texture = GlApi.glGenTextures();
		int framebuffer = GlApi.glGenFramebuffers();
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (ByteBuffer)null);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER,
			mipmap ? GL_LINEAR_MIPMAP_LINEAR : (nearest ? GL_NEAREST : GL_LINEAR));
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, nearest ? GL_NEAREST : GL_LINEAR);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
		GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(framebuffer);
			GlApi.glDeleteTextures(texture);
			return null;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		Target target = new Target();
		target.index = index;
		target.width = w;
		target.height = h;
		target.texture = texture;
		target.framebuffer = framebuffer;
		target.format = formatName;
		target.mipmap = mipmap;
		target.nearest = nearest;
		return target;
	}

	private int internalFormat(final String name) {
		if (!this.useFloatTargets) {
			return GL_RGBA8;
		}
		if (name == null) {
			return GL_RGBA16F;
		}
		switch (name) {
			case "R11F_G11F_B10F": return GL_R11F_G11F_B10F;
			case "RGBA8": case "RGB8": case "RGB8_SNORM": case "RGBA8_SNORM": return GL_RGBA8;
			case "R8": return GL_R8;
			case "RG8": return GL_RG8;
			case "R16F": return GL_R16F;
			case "R32F": return GL_R32F;
			case "RG16F": return GL_RG16F;
			case "RGB16F": case "RGBA16F": case "RGBA16": case "RGB16": return GL_RGBA16F;
			default: return GL_RGBA16F;
		}
	}

	private int pixelFormat(final int internal) {
		if (!this.useFloatTargets) {
			return GL_RGBA;
		}
		switch (internal) {
			case GL_R8: case GL_R16F: case GL_R32F: return GL_RED;
			case GL_RG8: case GL_RG16F: return GL_RG;
			case GL_R11F_G11F_B10F: return GL_RGB;
			default: return GL_RGBA;
		}
	}

	private int pixelType(final int internal) {
		if (!this.useFloatTargets) {
			return GL_UNSIGNED_BYTE;
		}
		switch (internal) {
			case GL_R8: case GL_RG8: case GL_RGBA8: return GL_UNSIGNED_BYTE;
			case GL_R32F: return GL_FLOAT;
			default: return GL_HALF_FLOAT;
		}
	}

	private boolean createDepthTarget() {
		this.depthTexture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, this.depthTexture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, this.width, this.height, 0,
			GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer)null);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		this.depthFramebuffer = GlApi.glGenFramebuffers();
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.depthFramebuffer);
		GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, this.depthTexture, 0);
		GlApi.glDrawBuffers(new int[] { 0 });
		GlApi.glReadBuffer(0);
		if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			return false;
		}
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glClear(GL_DEPTH_BUFFER_BIT);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		return true;
	}

	private void ensureHelpers() {
		if (this.packVao == 0) {
			this.packVao = GlApi.glGenVertexArrays();
			this.packVbo = GlApi.glGenBuffers();
			GlApi.glBindVertexArray(this.packVao);
			GlApi.glBindBuffer(GL_ARRAY_BUFFER, this.packVbo);
			float[] vertices = {
				0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
				2.0F, 0.0F, 0.0F, 2.0F, 0.0F,
				0.0F, 2.0F, 0.0F, 0.0F, 2.0F
			};
			GlApi.glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
			GlApi.glEnableVertexAttribArray(0);
			GlApi.glVertexAttribPointer(0, 3, GL_FLOAT_TYPE, false, 20, 0L);
			GlApi.glEnableVertexAttribArray(1);
			GlApi.glVertexAttribPointer(1, 2, GL_FLOAT_TYPE, false, 20, 12L);
			GlApi.glBindVertexArray(0);
		}
		if (this.white2D == 0) {
			this.white2D = this.createSolidTexture2D(255, 255, 255, 255);
			this.noiseTexture = this.createNoiseTexture2D(256);
			this.black2D = this.createSolidTexture2D(0, 0, 0, 255);
			this.white2DArray = this.createSolidTexture2DArray();
			this.whiteCube = this.createSolidTextureCube();
			this.white3D = this.createSolidTexture3D(255, 255, 255, 255);
			this.shadowDepth = this.createSolidTexture2D(2048, 255, 255, 255, 255);
			this.shadowCompare = this.createDepthTexture1x1(true);
			this.shadowColor = this.createSolidTexture2D(2048, 0, 0, 0, 255);
			this.shadowPack = this.createShadowPack();
			this.cloudPack = 0;
		}
		if (this.linearizeProgram == 0) {
			this.linearizeProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_preview_linearize", FULLSCREEN_VERTEX, LINEARIZE_FRAGMENT);
		}
		if (this.terrainProgram == 0) {
			this.terrainProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_terrain_combine", FULLSCREEN_VERTEX, TERRAIN_FRAGMENT);
		}
		if (this.copyProgram == 0) {
			this.copyProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_copy", FULLSCREEN_VERTEX, COPY_FRAGMENT);
		}
		if (this.scaleCopyProgram == 0) {
			this.scaleCopyProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_scale_copy", FULLSCREEN_VERTEX, SCALE_COPY_FRAGMENT);
		}
		if (this.compositeProgram == 0) {
			this.compositeProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_composite", FULLSCREEN_VERTEX, COMPOSITE_FRAGMENT);
		}
		if (this.depthFlipProgram == 0) {
			this.depthFlipProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_depth_flip", FULLSCREEN_VERTEX, DEPTH_FLIP_FRAGMENT);
		}
		if (this.seedProgram == 0) {
			this.seedProgram = net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime
				.compileProgram("castle_seed", FULLSCREEN_VERTEX, SEED_FRAGMENT);
		}
	}

	private int createSolidTexture2D(final int r, final int g, final int b, final int a) {
		return this.createSolidTexture2D(1, r, g, b, a);
	}

	/** Iris's built-in noise texture: random RGB, linear filtering, repeat wrap. */
	private int createNoiseTexture2D(final int size) {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		ByteBuffer data = ByteBuffer.allocateDirect(size * size * 4);
		java.util.Random random = new java.util.Random(0L);
		for (int i = 0; i < size * size; i++) {
			int value = random.nextInt();
			data.put((byte)value).put((byte)(value >>> 8)).put((byte)(value >>> 16)).put((byte)255);
		}
		data.flip();
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, size, size, 0, GL_RGBA,
			GL_UNSIGNED_BYTE, data);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
		GlApi.glBindTexture(GL_TEXTURE_2D, 0);
		return texture;
	}

	private int createSolidTexture2D(final int size, final int r, final int g, final int b, final int a) {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		int length = Math.max(1, size * size * 4);
		ByteBuffer data = ByteBuffer.allocateDirect(length);
		for (int i = 0; i < length; i += 4) {
			data.put((byte)r).put((byte)g).put((byte)b).put((byte)a);
		}
		data.flip();
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, Math.max(1, size), Math.max(1, size), 0, GL_RGBA,
			GL_UNSIGNED_BYTE, data);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		return texture;
	}

	private int createSolidTexture2DArray() {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
		ByteBuffer data = ByteBuffer.allocateDirect(4);
		data.put((byte)255).put((byte)255).put((byte)255).put((byte)255).flip();
		GlApi.glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		return texture;
	}

	private int createSolidTextureCube() {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(34067, texture);
		ByteBuffer data = ByteBuffer.allocateDirect(4);
		data.put((byte)255).put((byte)255).put((byte)255).put((byte)255).flip();
		for (int face = 0; face < 6; face++) {
			GlApi.glTexImage2D(34069 + face, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
			data.rewind();
		}
		GlApi.glTexParameteri(34067, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(34067, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(34067, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(34067, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		return texture;
	}

	private int fallbackTexture(final int samplerTarget) {
		if (samplerTarget == GL_TEXTURE_3D) {
			return this.white3D;
		}
		if (samplerTarget == GL_TEXTURE_2D_ARRAY) {
			return this.white2DArray;
		}
		if (samplerTarget == 34067) {
			return this.whiteCube;
		}
		return this.white2D;
	}

	private int createSolidTexture3D(final int r, final int g, final int b, final int a) {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_3D, texture);
		ByteBuffer data = ByteBuffer.allocateDirect(4);
		data.put((byte)r).put((byte)g).put((byte)b).put((byte)a).flip();
		GlApi.glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, 1, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
		GlApi.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
		return texture;
	}

	private int createDepthTexture1x1(final boolean compare) {
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		ByteBuffer data = ByteBuffer.allocateDirect(4);
		data.putFloat(1.0F).flip();
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, 1, 1, 0, GL_DEPTH_COMPONENT, GL_FLOAT, data);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		if (compare) {
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
			GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
		}
		return texture;
	}

	private int createShadowPack() {
		int size = 1024;
		int texture = GlApi.glGenTextures();
		GlApi.glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
		GlApi.glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, size, size, 2, 0, GL_RGBA, GL_UNSIGNED_BYTE,
			null);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		int fbo = GlApi.glGenFramebuffers();
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		for (int layer = 0; layer < 2; layer++) {
			GlApi.glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, texture, 0, layer);
			if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
				break;
			}
			if (layer == 0) {
				GlApi.glClearColor(1.0F, 1.0F, 1.0F, 1.0F);
			} else {
				GlApi.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
			}
			GlApi.glClear(GL_COLOR_BUFFER_BIT);
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		GlApi.glDeleteFramebuffers(fbo);
		return texture;
	}

	private void ensureCloudPack() {
		if (this.cloudPackReady) {
			return;
		}
		this.cloudPackReady = true;
		Target clouds = this.targets[11];
		Target data = this.targets[12];
		// Half-resolution packed cloud array: the pack samples it with normalized
		// UVs, and this saves three quarters of the array's VRAM.
		int w = Math.max(1, (this.width + 1) / 2);
		int h = Math.max(1, (this.height + 1) / 2);
		if (this.cloudPack == 0 || this.cloudPackWidth != w || this.cloudPackHeight != h) {
			if (this.cloudPack != 0) {
				GlApi.glDeleteTextures(this.cloudPack);
			}
			this.cloudPack = GlApi.glGenTextures();
			this.cloudPackWidth = w;
			this.cloudPackHeight = h;
			GlApi.glBindTexture(GL_TEXTURE_2D_ARRAY, this.cloudPack);
			GlApi.glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, this.useFloatTargets ? GL_RGBA16F : GL_RGBA8, w, h, 2, 0, GL_RGBA, this.useFloatTargets ? GL_HALF_FLOAT : GL_UNSIGNED_BYTE, (ByteBuffer)null);
			GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
			GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
			GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
			GlApi.glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		}
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			this.copyToArrayLayer(clouds, 0, fbo);
			this.copyToArrayLayer(data, 1, fbo);
			GlApi.glBindTexture(GL_TEXTURE_2D_ARRAY, this.cloudPack);
			GlApi.glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
		} finally {
			GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
			GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	private void copyToArrayLayer(final Target source, final int layer, final int targetFbo) {
		if (source == null) {
			return;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, targetFbo);
		GlApi.glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, this.cloudPack, 0, layer);
		if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			return;
		}
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, this.cloudPackWidth, this.cloudPackHeight);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		int program = this.scaleCopyProgram != 0 ? this.scaleCopyProgram : this.copyProgram;
		GlApi.glUseProgram(program);
		int location = this.location(program, "castle_source");
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, source.texture);
		GlApi.glBindSampler(0, 0);
		GlApi.glUniform1i(location, 0);
		this.drawFullscreen(program);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	private void clearTargets() {
		GlApi.glDisable(GL_SCISSOR_TEST);
		for (Target target : this.targets) {
			if (target == null || !target.clear) {
				continue;
			}
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			GlApi.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
			GlApi.glClear(GL_COLOR_BUFFER_BIT);
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	private void linearizeFrame(final int mainColorTexture) {
		Target backup = this.sceneBackup;
		if (backup == null || this.targets[0] == null || this.linearizeProgram == 0) {
			return;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, backup.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, backup.width, backup.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glUseProgram(this.linearizeProgram);
		int location = this.location(this.linearizeProgram, "colortex0");
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, mainColorTexture);
		GlApi.glUniform1i(location, 0);
		this.drawFullscreen(this.linearizeProgram);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		this.copyTarget(this.targets[0], backup);
		if (this.targets[0].mipmap) {
			GlApi.glBindTexture(GL_TEXTURE_2D, this.targets[0].texture);
			GlApi.glGenerateMipmap(GL_TEXTURE_2D);
			GlApi.glBindTexture(GL_TEXTURE_2D, 0);
		}
	}

	private void copyDepthFrame(final int mainDepthTexture) {
		// The engine's main depth is reversed-Z; the pack chain expects the standard
		// Iris/OpenGL near=0 convention, so flip it while copying.
		if (this.depthFlipProgram == 0) {
			return;
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, this.depthFramebuffer);
		GlApi.glDrawBuffers(new int[] { 0 });
		GlApi.glViewport(0, 0, this.width, this.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glEnable(GL_DEPTH_TEST);
		GlApi.glDepthFunc(GL_ALWAYS);
		GlApi.glDepthMask(true);
		GlApi.glUseProgram(this.depthFlipProgram);
		int location = this.location(this.depthFlipProgram, "castle_depth");
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, mainDepthTexture);
		GlApi.glBindSampler(0, 0);
		GlApi.glUniform1i(location, 0);
		this.drawFullscreen(this.depthFlipProgram);
		GlApi.glDepthFunc(GL_LEQUAL);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	private void combineTerrain() {
		if (this.terrainProgram == 0 || this.targets[0] == null) {
			return;
		}
		Target scene = this.targets[0];
		this.ensureScratch(scene);
		this.copyTarget(scene.scratch, scene);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, scene.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glViewport(0, 0, scene.width, scene.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glUseProgram(this.terrainProgram);
		int location = this.location(this.terrainProgram, "castle_scene_backup");
		GlApi.glActiveTexture(GL_TEXTURE0);
		GlApi.glBindTexture(GL_TEXTURE_2D, this.sceneBackup.texture);
		GlApi.glUniform1i(location, 0);
		location = this.location(this.terrainProgram, "castle_scene_pack");
		GlApi.glActiveTexture(GL_TEXTURE0 + 1);
		GlApi.glBindTexture(GL_TEXTURE_2D, scene.scratch.texture);
		GlApi.glUniform1i(location, 1);
		location = this.location(this.terrainProgram, "castle_depth");
		GlApi.glActiveTexture(GL_TEXTURE0 + 2);
		GlApi.glBindTexture(GL_TEXTURE_2D, this.depthTexture);
		GlApi.glUniform1i(location, 2);
		this.drawFullscreen(this.terrainProgram);
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		if (scene.mipmap) {
			GlApi.glBindTexture(GL_TEXTURE_2D, scene.texture);
			GlApi.glGenerateMipmap(GL_TEXTURE_2D);
			GlApi.glBindTexture(GL_TEXTURE_2D, 0);
		}
	}

	private void drawPass(final Pass pass, final Map<String, float[]> uniforms) {
		this.currentPassName = pass.name;
		int[] buffers = pass.drawBuffers;
		if (buffers == null || buffers.length == 0) {
			return;
		}
		Target first = buffers[0] >= 0 ? this.targets[buffers[0]] : null;
		if (first == null) {
			return;
		}
		if (this.programUsesSampler(pass.program, "castle_cloud_pack")) {
			this.ensureCloudPack();
		}
		// Only targets this pass both writes and samples need a scratch copy.
		// Allocating one for every written buffer doubled the pack's VRAM and
		// caused an OutOfMemoryError on the web build.
		for (int buffer : buffers) {
			if (buffer < 0) {
				continue;
			}
			Target target = this.targets[buffer];
			if (target == null
					|| !this.programUsesSampler(pass.program, "colortex" + buffer)) {
				continue;
			}
			this.ensureScratch(target);
			if (target.scratch != null) {
				this.copyTarget(target.scratch, target);
			}
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, first.framebuffer);
		int[] attachments = new int[buffers.length];
		for (int i = 0; i < buffers.length; i++) {
			// glDrawBuffers wants the attachment slot (output location i), not the
			// colortex index. Using the index broke multi-output passes and left
			// colortex0 full of NaNs.
			attachments[i] = buffers[i] < 0 ? 0 : GL_COLOR_ATTACHMENT0 + i;
			if (buffers[i] >= 0) {
				Target target = this.targets[buffers[i]];
				if (target != null) {
					GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D,
						target.texture, 0);
				}
			}
		}
		for (int i = buffers.length; i < 8; i++) {
			// Stale attachments from an earlier pass can still be sampled by this
			// one, forming a feedback loop even when not in glDrawBuffers.
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, 0, 0);
		}
		GlApi.glDrawBuffers(attachments);
		if (GlApi.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			System.out.println("[shaderpack] pass " + pass.name + " framebuffer incomplete, skipped");
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			return;
		}
		GlApi.glViewport(0, 0, first.width, first.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
		GlApi.glColorMask(true, true, true, true);
		GlApi.glUseProgram(pass.program);
		this.bindSamplers(pass.program, buffers);
		this.applyUniforms(pass.program, uniforms);
		this.drawFullscreen(pass.program);

		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
		for (int buffer : buffers) {
			if (buffer < 0) {
				continue;
			}
			Target target = this.targets[buffer];
			if (target != null && target.mipmap) {
				GlApi.glBindTexture(GL_TEXTURE_2D, target.texture);
				GlApi.glGenerateMipmap(GL_TEXTURE_2D);
			}
		}
		GlApi.glBindTexture(GL_TEXTURE_2D, 0);
	}

	private void drawFinal(final int program, final int mainColorTexture, final Map<String, float[]> uniforms) {
		this.currentPassName = "final";
		int fbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
			GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, mainColorTexture, 0);
			GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
			GlApi.glViewport(0, 0, this.frameWidth > 0 ? this.frameWidth : this.width,
				this.frameHeight > 0 ? this.frameHeight : this.height);
			GlApi.glDisable(GL_BLEND);
			GlApi.glDisable(GL_DEPTH_TEST);
			GlApi.glDisable(GL_CULL_FACE);
			GlApi.glDisable(GL_SCISSOR_TEST);
			GlApi.glColorMask(true, true, true, true);
			GlApi.glUseProgram(program);
			this.bindSamplers(program, null);
			this.applyUniforms(program, uniforms);
			this.drawFullscreen(program);
		} finally {
			GlApi.glBindFramebuffer(GL_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(fbo);
		}
	}

	private void bindSamplers(final int program, final int[] writtenBuffers) {
		List<Object[]> active = this.activeUniforms(program);
		int unit = 0;
		int maxUnits = GlApi.glGetInteger(34930); // GL_MAX_TEXTURE_IMAGE_UNITS
		if (maxUnits <= 0) {
			maxUnits = 16;
		}
		for (Object[] info : active) {
			String name = (String)info[0];
			int type = (Integer)info[1];
			int samplerTarget = samplerTarget(type);
			if (samplerTarget == 0) {
				continue;
			}
			String base = stripArray(name);
			int texture = this.resolveTexture(program, base, type, writtenBuffers);
			if (texture == 0) {
				texture = this.fallbackTexture(samplerTarget);
			}
			if (unit >= maxUnits) {
				break;
			}
			GlApi.glActiveTexture(GL_TEXTURE0 + unit);
			GlApi.glBindTexture(samplerTarget, texture);
			// Do not inherit a compare/mipmap sampler object from the world draw,
			// except the hardware-compare sampler that shadowtex1 requires.
			boolean compare = type == 35682
				&& (base.equals("shadowtex1") || base.equals("watershadow"))
				&& this.shadowCompareSampler != 0;
			GlApi.glBindSampler(unit, compare ? this.shadowCompareSampler : 0);
			GlApi.glUniform1i(this.location(program, name), unit);
			unit++;
		}
		GlApi.glActiveTexture(GL_TEXTURE0);
	}

	private int resolveTexture(final int program, final String sampler, final int samplerType,
			final int[] writtenBuffers) {
		String programName = this.programName(program);
		boolean threeD = samplerType == 35679;
		boolean isThreeDOverride = sampler.equals("depthtex0") || sampler.equals("colortex6")
			|| sampler.equals("colortex7") || (sampler.equals("colortex0") && programName.startsWith("composite"));
		if (isThreeDOverride == threeD) {
			// exact program override
			Integer exact = this.imageTextures.get(programName + "|" + sampler);
			if (exact != null) {
				return exact;
			}
			if (programName.startsWith("deferred")) {
				Integer deferred = this.imageTextures.get("deferred|" + sampler);
				if (deferred != null) {
					return deferred;
				}
			}
		}
		Integer global = this.imageTextures.get("*|" + sampler);
		if (global != null) {
			return global;
		}
		if (sampler.equals("depthtex1")) {
			return this.depthTexture;
		}
		if (sampler.equals("depthtex0")) {
			if (threeD) {
				Integer lut = this.imageTextures.get("deferred|depthtex0");
				return lut == null ? this.white3D : lut;
			}
			return this.depthTexture;
		}
		if (sampler.equals("noisetex")) {
			Integer noise = this.imageTextures.get("*|noisetex");
			if (noise != null) {
				return noise;
			}
			return this.noiseTexture != 0 ? this.noiseTexture : this.white2D;
		}
		if (sampler.equals("shadowtex0")) {
			return this.shadowValid && this.shadowDepthTexture != 0 ? this.shadowDepthTexture : this.shadowDepth;
		}
		if (sampler.equals("shadowtex1") || sampler.equals("watershadow")) {
			if (this.shadowValid && this.shadowDepthTexture != 0) {
				return this.shadowDepthTexture;
			}
			return samplerType == 35682 ? this.shadowCompare : this.shadowDepth;
		}
		if (sampler.equals("shadowcolor0")) {
			return this.shadowValid && this.shadowColorTexture != 0 ? this.shadowColorTexture : this.shadowColor;
		}
		if (sampler.equals("castle_shadow_pack")) {
			return this.shadowPack;
		}
		if (sampler.equals("castle_cloud_pack")) {
			return this.cloudPack;
		}
		if (sampler.startsWith("colortex")) {
			try {
				int index = Integer.parseInt(sampler.substring("colortex".length()));
				if (index >= 0 && index < MAX_TARGETS) {
					Target target = this.targets[index];
					if (target != null) {
						if (writtenBuffers != null && contains(writtenBuffers, index)) {
							// Reading a target this pass writes needs the scratch copy.
							// Without one, bind white instead of creating a feedback loop.
							return target.scratch != null ? target.scratch.texture : 0;
						}
						return target.texture;
					}
				}
			} catch (NumberFormatException ignored) {
				// fall through
			}
		}
		return threeD ? this.white3D : this.white2D;
	}

	private static boolean contains(final int[] values, final int value) {
		if (values == null) {
			return false;
		}
		for (int v : values) {
			if (v == value) {
				return true;
			}
		}
		return false;
	}

	private String programName(final int program) {
		// The pass name is encoded in the pass spec; the render loop sets this
		// before each pass. Keeping a field avoids re-parsing the spec here.
		return this.currentPassName;
	}

	private String currentPassName = "";

	private void applyUniforms(final int program, final Map<String, float[]> uniforms) {
		if (uniforms == null || uniforms.isEmpty()) {
			return;
		}
		for (Object[] info : this.activeUniforms(program)) {
			String name = (String)info[0];
			int type = (Integer)info[1];
			if (samplerTarget(type) != 0) {
				continue;
			}
			String base = stripArray(name);
			float[] value = uniforms.get(base);
			if (value == null) {
				continue;
			}
			int location = this.location(program, name);
			if (location < 0) {
				continue;
			}
			this.setUniform(location, type, value);
		}
	}

	private void setUniform(final int location, final int type, final float[] value) {
		switch (type) {
			case 5126:
				GlApi.glUniform1f(location, f(value, 0));
				break;
			case 35664:
				GlApi.glUniform2f(location, f(value, 0), f(value, 1));
				break;
			case 35665:
				GlApi.glUniform3f(location, f(value, 0), f(value, 1), f(value, 2));
				break;
			case 35666:
				GlApi.glUniform4f(location, f(value, 0), f(value, 1), f(value, 2), f(value, 3));
				break;
			case 5124:
			case 35670:
				GlApi.glUniform1i(location, (int)f(value, 0));
				break;
			case 35667:
			case 35671:
				GlApi.glUniform2i(location, (int)f(value, 0), (int)f(value, 1));
				break;
			case 35668:
			case 35672:
				GlApi.glUniform3i(location, (int)f(value, 0), (int)f(value, 1), (int)f(value, 2));
				break;
			case 35669:
			case 35673:
				GlApi.glUniform4i(location, (int)f(value, 0), (int)f(value, 1), (int)f(value, 2),
					(int)f(value, 3));
				break;
			case 35675:
				GlApi.glUniformMatrix3fv(location, false, value);
				break;
			case 35676:
				GlApi.glUniformMatrix4fv(location, false, value);
				break;
			default:
				break;
		}
	}

	private static float f(final float[] values, final int index) {
		return values != null && index < values.length ? values[index] : 0.0F;
	}

	private static int samplerTarget(final int type) {
		switch (type) {
			case 35678:
			case 35682:
			case 36298:
			case 36302:
				return GL_TEXTURE_2D;
			case 35679:
			case 36299:
			case 36303:
				return GL_TEXTURE_3D;
			case 35680:
			case 36297:
			case 36301:
				return 34067;
			case 36289:
			case 36292:
				return GL_TEXTURE_2D_ARRAY;
			default:
				return 0;
		}
	}

	private static String stripArray(final String name) {
		int bracket = name.indexOf('[');
		return bracket >= 0 ? name.substring(0, bracket) : name;
	}

	private List<Object[]> activeUniforms(final int program) {
		List<Object[]> cached = this.activeUniformCache.get(program);
		if (cached == null) {
			cached = GlApi.activeUniforms(program);
			this.activeUniformCache.put(program, cached);
		}
		return cached;
	}

	private int location(final int program, final String name) {
		Map<String, Integer> locations = this.uniformLocations.get(program);
		if (locations == null) {
			locations = new HashMap<>();
			this.uniformLocations.put(program, locations);
		}
		Integer location = locations.get(name);
		if (location == null) {
			location = GlApi.glGetUniformLocation(program, name);
			locations.put(name, location);
		}
		return location;
	}

	private List<Pass> parsePasses(final String[] passSpecs) {
		List<Pass> passes = new ArrayList<>();
		if (passSpecs == null) {
			return passes;
		}
		for (String spec : passSpecs) {
			if (spec == null || spec.isEmpty()) {
				continue;
			}
			String[] parts = spec.split("\\|", -1);
			if (parts.length < 3) {
				continue;
			}
			Pass pass = new Pass();
			pass.name = parts[0];
			try {
				pass.program = Integer.parseInt(parts[1].trim());
			} catch (NumberFormatException exception) {
				continue;
			}
			if (parts[2].isEmpty()) {
				pass.drawBuffers = new int[0];
			} else {
				String[] bufferText = parts[2].split(",");
				pass.drawBuffers = new int[bufferText.length];
				try {
					for (int i = 0; i < bufferText.length; i++) {
						pass.drawBuffers[i] = Integer.parseInt(bufferText[i].trim());
					}
				} catch (NumberFormatException exception) {
					continue;
				}
			}
			passes.add(pass);
		}
		return passes;
	}

	private void drawFullscreen(final int program) {
		GlApi.glBindVertexArray(this.packVao);
		GlApi.glBindBuffer(GL_ARRAY_BUFFER, this.packVbo);
		int position = GlApi.glGetAttribLocation(program, "iris_Position");
		if (position >= 0) {
			GlApi.glEnableVertexAttribArray(position);
			GlApi.glVertexAttribPointer(position, 3, GL_FLOAT_TYPE, false, 20, 0L);
		}
		int uv = GlApi.glGetAttribLocation(program, "iris_UV0");
		if (uv >= 0) {
			GlApi.glEnableVertexAttribArray(uv);
			GlApi.glVertexAttribPointer(uv, 2, GL_FLOAT_TYPE, false, 20, 12L);
		}
		GlApi.glDrawArrays(GL_TRIANGLES, 0, 3);
		GlApi.glBindVertexArray(0);
	}

	private boolean programUsesSampler(final int program, final String sampler) {
		for (Object[] info : this.activeUniforms(program)) {
			if (samplerTarget((Integer)info[1]) != 0 && sampler.equals(stripArray((String)info[0]))) {
				return true;
			}
		}
		return false;
	}

	private void ensureScratch(final Target target) {
		if (target == null || target.scratch != null) {
			return;
		}
		target.scratch = this.createColorTarget(-2, target.width, target.height, false, false, target.format);
	}

	private void copyTarget(final Target destination, final Target source) {
		if (destination == null || source == null) {
			return;
		}
		// A shader copy works for every colortex format; blitting R11F/RG16F/
		// R32F is rejected by some ANGLE/D3D configurations and silently produced
		// a black scene buffer.
		if (this.copyProgram != 0) {
			this.copyColorToTarget(destination, source.texture, source.width, source.height);
			return;
		}
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, source.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, destination.framebuffer);
		GlApi.glDrawBuffers(new int[] { GL_COLOR_ATTACHMENT0 });
		GlApi.glBlitFramebuffer(0, 0, source.width, source.height, 0, 0, destination.width,
			destination.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
		GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
	}

	private void uploadImages(final Map<String, byte[]> images) {
		if (images == null || images.isEmpty()) {
			return;
		}
		for (Map.Entry<String, byte[]> entry : images.entrySet()) {
			String key = entry.getKey();
			if (this.imageTextures.containsKey(keyForImage(key)) || this.failedImages.contains(key)
				|| entry.getValue() == null) {
				continue;
			}
			int texture = this.uploadImage(key, entry.getValue());
			if (texture != 0) {
				this.imageTextures.put(keyForImage(key), texture);
			} else {
				this.failedImages.add(key);
			}
		}
	}

	private static String keyForImage(final String key) {
		int third = key.indexOf('|', key.indexOf('|') + 1);
		return third < 0 ? key : key.substring(0, third);
	}

	private int uploadImage(final String key, final byte[] bytes) {
		String[] parts = key.split("\\|");
		if (parts.length < 3) {
			return 0;
		}
		String program = parts[0];
		String sampler = parts[1];
		String kind = parts[2];
		String mapKey = program + "|" + sampler;
		Integer existing = this.imageTextures.get(mapKey);
		if (existing != null) {
			return existing;
		}
		try {
			if (kind.equals("PNG")) {
				EaglerPngDecoder.Result result = EaglerPngDecoder.decode(bytes, 0, bytes.length, 4);
				int texture = GlApi.glGenTextures();
				GlApi.glBindTexture(GL_TEXTURE_2D, texture);
				ByteBuffer pixels = ByteBuffer.wrap(result.pixels);
				GlApi.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, result.width, result.height, 0, GL_RGBA,
					GL_UNSIGNED_BYTE, pixels);
				GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
				GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
				GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
				GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
				return texture;
			}
			if (kind.equals("RAW") && parts.length >= 9) {
				int target = Integer.parseInt(parts[3]);
				int w = Integer.parseInt(parts[4]);
				int h = Integer.parseInt(parts[5]);
				int d = Integer.parseInt(parts[6]);
				int internal = Integer.parseInt(parts[7]);
				int format = Integer.parseInt(parts[8]);
				int type = parts.length >= 10 ? Integer.parseInt(parts[9]) : GL_UNSIGNED_BYTE;
				int texture = GlApi.glGenTextures();
				GlApi.glBindTexture(target, texture);
				ByteBuffer data = ByteBuffer.wrap(bytes);
				if (target == GL_TEXTURE_3D) {
					GlApi.glTexImage3D(target, 0, internal, w, h, d, 0, format, type, data);
				} else {
					GlApi.glTexImage2D(target, 0, internal, w, h, 0, format, type, data);
				}
				GlApi.glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
				GlApi.glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
				GlApi.glTexParameteri(target, GL_TEXTURE_WRAP_S, sampler.equals("depthtex0") ? GL_CLAMP_TO_EDGE : GL_REPEAT);
				GlApi.glTexParameteri(target, GL_TEXTURE_WRAP_T, sampler.equals("depthtex0") ? GL_CLAMP_TO_EDGE : GL_REPEAT);
				if (target == GL_TEXTURE_3D) {
					GlApi.glTexParameteri(target, GL_TEXTURE_WRAP_R, sampler.equals("depthtex0") ? GL_CLAMP_TO_EDGE : GL_REPEAT);
				}
				return texture;
			}
		} catch (Throwable throwable) {
			System.err.println("[shaderpack] texture upload failed for " + key + ": " + throwable);
		}
		return 0;
	}

	private void releaseTargets() {
		for (int i = 0; i < MAX_TARGETS; i++) {
			this.destroyTarget(this.targets[i]);
			this.targets[i] = null;
		}
		this.destroyTarget(this.sceneBackup);
		this.sceneBackup = null;
		if (this.depthTexture != 0) {
			GlApi.glDeleteTextures(this.depthTexture);
			this.depthTexture = 0;
		}
		if (this.depthFramebuffer != 0) {
			GlApi.glDeleteFramebuffers(this.depthFramebuffer);
			this.depthFramebuffer = 0;
		}
	}

	private void destroyTarget(final Target target) {
		if (target == null) {
			return;
		}
		this.destroyTarget(target.scratch);
		target.scratch = null;
		GlApi.glDeleteFramebuffers(target.framebuffer);
		GlApi.glDeleteTextures(target.texture);
	}

	public void disableWorld() {
		this.worldActive = false;
		this.worldDeferredDone = false;
		this.worldPrepareDone = true;
		this.currentWorldProgram = 0;
		this.packUboBindings.clear();
	}

	public void release() {
		this.releaseTargets();
		if (this.white2D != 0) {
			GlApi.glDeleteTextures(this.white2D);
			this.white2D = 0;
		}
		if (this.noiseTexture != 0) {
			GlApi.glDeleteTextures(this.noiseTexture);
			this.noiseTexture = 0;
		}
		if (this.white3D != 0) {
			GlApi.glDeleteTextures(this.white3D);
			this.white3D = 0;
		}
		if (this.white2DArray != 0) {
			GlApi.glDeleteTextures(this.white2DArray);
			this.white2DArray = 0;
		}
		if (this.whiteCube != 0) {
			GlApi.glDeleteTextures(this.whiteCube);
			this.whiteCube = 0;
		}
		if (this.black2D != 0) {
			GlApi.glDeleteTextures(this.black2D);
			this.black2D = 0;
		}
		if (this.shadowPack != 0) {
			GlApi.glDeleteTextures(this.shadowPack);
			this.shadowPack = 0;
		}
		if (this.shadowDepth != 0) {
			GlApi.glDeleteTextures(this.shadowDepth);
			this.shadowDepth = 0;
		}
		if (this.shadowCompare != 0) {
			GlApi.glDeleteTextures(this.shadowCompare);
			this.shadowCompare = 0;
		}
		if (this.shadowColor != 0) {
			GlApi.glDeleteTextures(this.shadowColor);
			this.shadowColor = 0;
		}
		if (this.cloudPack != 0) {
			GlApi.glDeleteTextures(this.cloudPack);
			this.cloudPack = 0;
		}
		for (int texture : this.imageTextures.values()) {
			GlApi.glDeleteTextures(texture);
		}
		this.imageTextures.clear();
		this.failedImages.clear();
		if (this.packVao != 0) {
			GlApi.glDeleteVertexArrays(this.packVao);
			this.packVao = 0;
		}
		if (this.packVbo != 0) {
			GlApi.glDeleteBuffers(this.packVbo);
			this.packVbo = 0;
		}
		if (this.linearizeProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.linearizeProgram);
			this.linearizeProgram = 0;
		}
		if (this.terrainProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.terrainProgram);
			this.terrainProgram = 0;
		}
		if (this.copyProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.copyProgram);
			this.copyProgram = 0;
		}
		if (this.scaleCopyProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.scaleCopyProgram);
			this.scaleCopyProgram = 0;
		}
		if (this.compositeProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.compositeProgram);
			this.compositeProgram = 0;
		}
		if (this.depthFlipProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.depthFlipProgram);
			this.depthFlipProgram = 0;
		}
		if (this.seedProgram != 0) {
			net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime.deleteProgram(this.seedProgram);
			this.seedProgram = 0;
		}
		if (this.blockIdTexture != 0) {
			GlApi.glDeleteTextures(this.blockIdTexture);
			this.blockIdTexture = 0;
		}
		this.destroyTarget(this.worldCurrent);
		this.worldCurrent = null;
		if (this.vanillaDepthTexture != 0) {
			GlApi.glDeleteTextures(this.vanillaDepthTexture);
			this.vanillaDepthTexture = 0;
		}
		if (this.vanillaDepthFramebuffer != 0) {
			GlApi.glDeleteFramebuffers(this.vanillaDepthFramebuffer);
			this.vanillaDepthFramebuffer = 0;
		}
		if (this.worldFbo != 0) {
			GlApi.glDeleteFramebuffers(this.worldFbo);
			this.worldFbo = 0;
		}
		if (this.shadowFbo != 0) {
			GlApi.glDeleteFramebuffers(this.shadowFbo);
			this.shadowFbo = 0;
		}
		if (this.shadowDepthTexture != 0) {
			GlApi.glDeleteTextures(this.shadowDepthTexture);
			this.shadowDepthTexture = 0;
		}
		if (this.shadowColorTexture != 0) {
			GlApi.glDeleteTextures(this.shadowColorTexture);
			this.shadowColorTexture = 0;
		}
		if (this.shadowCompareSampler != 0) {
			GlApi.glDeleteSamplers(this.shadowCompareSampler);
			this.shadowCompareSampler = 0;
		}
		this.worldActive = false;
		this.worldDeferredDone = false;
		this.worldPrepareDone = false;
		this.worldFailed = false;
		this.shadowValid = false;
		this.shadowFrame = -1;
		this.worldBeginFailures = 0;
		this.worldDrawCalls = 0;
		this.targetBuildLines = null;
		this.targetBuildIndex = 0;
		this.targetBuildActive = false;
		this.targetBuildFailed = false;
		this.initialized = false;
		this.width = 0;
		this.height = 0;
		this.failed = false;
		this.scaleRetryPending = false;
	}

	/** Restores the full pack resolution; called when a different pack is selected. */
	public void resetPackScale() {
		this.targetScale = 1.0F;
		this.scaleRetryPending = false;
	}
}
