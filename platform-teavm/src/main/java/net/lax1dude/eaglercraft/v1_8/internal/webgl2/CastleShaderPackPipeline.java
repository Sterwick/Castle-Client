package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.nio.ByteBuffer;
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
	private static final int GL_CLAMP_TO_EDGE = 33071;
	private static final int GL_REPEAT = 10497;
	private static final int GL_TEXTURE_COMPARE_MODE = 34892;
	private static final int GL_TEXTURE_COMPARE_FUNC = 34893;
	private static final int GL_COMPARE_REF_TO_TEXTURE = 34894;
	private static final int GL_LEQUAL = 515;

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
	private int white3D;
	private int black2D;
	private int shadowPack;
	private int shadowDepth;
	private int shadowCompare;
	private int shadowColor;
	private int cloudPack;
	private int cloudPackWidth;
	private int cloudPackHeight;

	private int linearizeProgram;
	private int terrainProgram;
	private int packVao;
	private int packVbo;
	private int width;
	private int height;
	private boolean useFloatTargets = true;
	private boolean initialized;
	private boolean failed;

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
			if (!this.ensureTargets(frameWidth, frameHeight, targetSpec)) {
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

	private boolean ensureTargets(final int frameWidth, final int frameHeight, final String spec) {
		if (this.initialized && this.width == frameWidth && this.height == frameHeight) {
			return true;
		}
		this.release();
		this.width = frameWidth;
		this.height = frameHeight;

		String[] lines = spec == null ? new String[0] : spec.split(";");
		// First try float colour buffers, then fall back to RGBA8 when the
		// adapter cannot render to RGBA16F.
		this.useFloatTargets = true;
		if (!this.createAllTargets(lines)) {
			this.releaseTargets();
			this.useFloatTargets = false;
			if (!this.createAllTargets(lines)) {
				return false;
			}
		}
		this.initialized = true;
		return true;
	}

	private boolean createAllTargets(final String[] lines) {
		for (String line : lines) {
			if (line.isEmpty()) {
				continue;
			}
			String[] f = line.split(",");
			if (f.length < 7) {
				continue;
			}
			int index;
			float sizeW;
			float sizeH;
			boolean relative;
			boolean clear;
			boolean mipmap;
			boolean nearest;
			try {
				index = Integer.parseInt(f[0].trim());
				sizeW = Float.parseFloat(f[1].trim());
				sizeH = Float.parseFloat(f[2].trim());
				relative = f[3].trim().equals("1");
				clear = f[4].trim().equals("1");
				mipmap = f[5].trim().equals("1");
				nearest = f[6].trim().equals("1");
			} catch (NumberFormatException exception) {
				continue;
			}
			if (index < 0 || index >= MAX_TARGETS) {
				continue;
			}
			int w = relative ? Math.max(1, Math.round(this.width * sizeW)) : Math.max(1, (int)sizeW);
			int h = relative ? Math.max(1, Math.round(this.height * sizeH)) : Math.max(1, (int)sizeH);
			Target target = this.createColorTarget(index, w, h, mipmap, nearest);
			if (target == null) {
				return false;
			}
			target.clear = clear;
			this.targets[index] = target;
		}
		if (this.targets[0] == null) {
			this.targets[0] = this.createColorTarget(0, this.width, this.height, false, false);
			if (this.targets[0] == null) {
				return false;
			}
		}
		this.sceneBackup = this.createColorTarget(-1, this.targets[0].width, this.targets[0].height, false, false);
		if (this.sceneBackup == null) {
			return false;
		}
		return this.createDepthTarget();
	}

	private Target createColorTarget(final int index, final int w, final int h, final boolean mipmap,
			final boolean nearest) {
		int texture = GlApi.glGenTextures();
		int framebuffer = GlApi.glGenFramebuffers();
		GlApi.glBindTexture(GL_TEXTURE_2D, texture);
		GlApi.glTexImage2D(GL_TEXTURE_2D, 0, this.useFloatTargets ? GL_RGBA16F : GL_RGBA8, w, h, 0, GL_RGBA,
			this.useFloatTargets ? GL_HALF_FLOAT : GL_UNSIGNED_BYTE, (ByteBuffer)null);
		GlApi.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, nearest ? GL_NEAREST : GL_LINEAR);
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
		target.mipmap = mipmap;
		target.nearest = nearest;
		return target;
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
			this.black2D = this.createSolidTexture2D(0, 0, 0, 255);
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
	}

	private int createSolidTexture2D(final int r, final int g, final int b, final int a) {
		return this.createSolidTexture2D(1, r, g, b, a);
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
		int size = 2048;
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
		Target clouds = this.targets[11];
		Target data = this.targets[12];
		int w = this.width;
		int h = this.height;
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
		GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, source.framebuffer);
		GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, targetFbo);
		GlApi.glFramebufferTextureLayer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, this.cloudPack, 0, layer);
		if (GlApi.glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
			GlApi.glBlitFramebuffer(0, 0, source.width, source.height, 0, 0, this.cloudPackWidth,
				this.cloudPackHeight, GL_COLOR_BUFFER_BIT, GL_NEAREST);
		}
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
		int readFbo = GlApi.glGenFramebuffers();
		try {
			GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
			GlApi.glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D,
				mainDepthTexture, 0);
			GlApi.glReadBuffer(0);
			if (GlApi.glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
				return;
			}
			GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.depthFramebuffer);
			GlApi.glDrawBuffers(new int[] { 0 });
			GlApi.glBlitFramebuffer(0, 0, this.width, this.height, 0, 0, this.width, this.height,
				GL_DEPTH_BUFFER_BIT, GL_NEAREST);
		} finally {
			GlApi.glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
			GlApi.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
			GlApi.glDeleteFramebuffers(readFbo);
		}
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
		for (int buffer : buffers) {
			if (buffer >= 0) {
				Target target = this.targets[buffer];
				if (target != null && target.scratch != null) {
					this.copyTarget(target.scratch, target);
				} else if (target != null) {
					this.ensureScratch(target);
					if (target.scratch != null) {
						this.copyTarget(target.scratch, target);
					}
				}
			}
		}
		GlApi.glBindFramebuffer(GL_FRAMEBUFFER, first.framebuffer);
		int[] attachments = new int[buffers.length];
		for (int i = 0; i < buffers.length; i++) {
			attachments[i] = buffers[i] < 0 ? 0 : GL_COLOR_ATTACHMENT0 + buffers[i];
			if (buffers[i] >= 0) {
				Target target = this.targets[buffers[i]];
				if (target != null) {
					GlApi.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D,
						target.texture, 0);
				}
			}
		}
		GlApi.glDrawBuffers(attachments);
		GlApi.glViewport(0, 0, first.width, first.height);
		GlApi.glDisable(GL_BLEND);
		GlApi.glDisable(GL_DEPTH_TEST);
		GlApi.glDisable(GL_CULL_FACE);
		GlApi.glDisable(GL_SCISSOR_TEST);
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
			GlApi.glViewport(0, 0, this.width, this.height);
			GlApi.glDisable(GL_BLEND);
			GlApi.glDisable(GL_DEPTH_TEST);
			GlApi.glDisable(GL_CULL_FACE);
			GlApi.glDisable(GL_SCISSOR_TEST);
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
				texture = samplerTarget == GL_TEXTURE_3D ? this.white3D : this.white2D;
			}
			if (unit >= maxUnits) {
				break;
			}
			GlApi.glActiveTexture(GL_TEXTURE0 + unit);
			GlApi.glBindTexture(samplerTarget, texture);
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
			return noise == null ? this.white2D : noise;
		}
		if (sampler.equals("shadowtex0")) {
			return this.shadowDepth;
		}
		if (sampler.equals("shadowtex1")) {
			return samplerType == 35682 ? this.shadowCompare : this.shadowDepth;
		}
		if (sampler.equals("shadowcolor0")) {
			return this.shadowColor;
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
						if (writtenBuffers != null && contains(writtenBuffers, index) && target.scratch != null) {
							return target.scratch.texture;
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
		target.scratch = this.createColorTarget(-2, target.width, target.height, false, false);
	}

	private void copyTarget(final Target destination, final Target source) {
		if (destination == null || source == null) {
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

	public void release() {
		this.releaseTargets();
		if (this.white2D != 0) {
			GlApi.glDeleteTextures(this.white2D);
			this.white2D = 0;
		}
		if (this.white3D != 0) {
			GlApi.glDeleteTextures(this.white3D);
			this.white3D = 0;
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
		this.initialized = false;
		this.width = 0;
		this.height = 0;
		this.failed = false;
	}
}
