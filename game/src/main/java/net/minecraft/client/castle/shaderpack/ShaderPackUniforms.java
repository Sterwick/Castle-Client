package net.minecraft.client.castle.shaderpack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector4f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Builds the Iris uniform map for the beta post-processing pipeline. The pack's
 * shaders.properties uniform/variable expressions are evaluated with the same
 * PackExpression language the pack loader already uses, so custom uniforms such
 * as sun_dir, light_dir, day_factor and the biome flags follow Photon exactly.
 */
public final class ShaderPackUniforms {

	private static final class ExprDef {
		final String name;
		final PackExpression expression;

		ExprDef(final String name, final PackExpression expression) {
			this.name = name;
			this.expression = expression;
		}
	}

	private final Map<String, ExprDef> expressions = new HashMap<>();
	private final List<String> uniformNames = new ArrayList<>();
	private final Map<String, float[]> computed = new HashMap<>();
	private final Set<String> evaluating = new HashSet<>();
	private final PackExpression.Context context = new PackExpression.Context();
	private final Map<String, float[]> standard = new HashMap<>();
	private final PackPrograms pack;

	private Matrix4f previousModelView = new Matrix4f();
	private Matrix4f previousProjection = new Matrix4f();
	private Vec3 previousCameraPosition = Vec3.ZERO;
	private long lastMillis;
	private float frameTimeCounter;
	private float smoothedWetness = -1.0F;
	private int frameCounter;
	private float frameTime = 0.05F;

	public ShaderPackUniforms(final PackPrograms pack) {
		this.pack = pack;
		this.context.scope = this::resolve;
		this.parseExpressions();
		this.context.frameTime = this.frameTime;
	}

	private void parseExpressions() {
		for (Map.Entry<String, String> entry : this.pack.properties.asMap().entrySet()) {
			String key = entry.getKey();
			if (!key.startsWith("uniform.") && !key.startsWith("variable.")) {
				continue;
			}
			String[] parts = key.split("\\.", 3);
			if (parts.length < 3) {
				continue;
			}
			String name = parts[2];
			try {
				PackExpression expression = PackExpression.parse(entry.getValue());
				this.expressions.put(name, new ExprDef(name, expression));
				if (parts[0].equals("uniform")) {
					this.uniformNames.add(name);
				}
			} catch (RuntimeException ignored) {
				// unsupported expression: the shader will see its default value
			}
		}
	}

	public Map<String, float[]> build(final Minecraft minecraft, final GameRenderer renderer, final int width,
			final int height, final float partialTick) {
		this.standard.clear();
		this.computed.clear();
		this.evaluating.clear();

		GameRenderState state = renderer.gameRenderState();
		CameraRenderState camera = state.levelRenderState.cameraRenderState;
		SkyRenderState sky = state.levelRenderState.skyRenderState;
		Player player = minecraft.player;

		long now = System.currentTimeMillis();
		if (this.lastMillis != 0L) {
			this.frameTime = Mth.clamp((now - this.lastMillis) / 1000.0F, 0.001F, 0.25F);
		}
		this.lastMillis = now;
		this.frameTimeCounter += this.frameTime;
		this.frameCounter++;
		this.context.frameTime = this.frameTimeCounter;

		Matrix4f modelView = new Matrix4f(camera.viewRotationMatrix);
		Matrix4f modelViewInverse = new Matrix4f(modelView).invert();
		// Packs/Iris expect a standard OpenGL (-1..1, near=0) projection and a
		// normal-Z depth buffer. The engine's projection is reversed-Z, so flip Z
		// once here; the G-buffer draws and the post chain both use this convention.
		Matrix4f projection = new Matrix4f().scaling(1.0F, 1.0F, -1.0F)
			.mul(new Matrix4f(camera.projectionMatrix));
		Matrix4f projectionInverse = new Matrix4f(projection).invert();
		Matrix4f shadowModelView = new Matrix4f();
		Matrix4f shadowProjection = new Matrix4f();

		float far = camera.depthFar > 0.0F ? camera.depthFar
			: Math.max(32.0F, minecraft.options.getEffectiveRenderDistance() * 16.0F * 1.5F);
		float near = 0.05F;
		float aspect = height == 0 ? 1.0F : (float)width / (float)height;

		this.put("viewWidth", width);
		this.put("viewHeight", height);
		this.put("aspectRatio", aspect);
		this.put("near", near);
		this.put("far", far);
		this.put("dhRenderDistance", far);
		this.put("frameCounter", this.frameCounter);
		this.put("frameTime", this.frameTime);
		this.put("frameTimeCounter", this.frameTimeCounter);
		this.put("taa_offset", 0.0F, 0.0F);
		this.put("view_pixel_size", 1.0F / Math.max(1, width), 1.0F / Math.max(1, height));

		this.putMatrix("gbufferModelView", modelView);
		this.putMatrix("gbufferModelViewInverse", modelViewInverse);
		this.putMatrix("gbufferProjection", projection);
		this.putMatrix("gbufferProjectionInverse", projectionInverse);
		// Iris/core aliases the translated world programs reference directly.
		this.putMatrix("iris_gbModelView", modelView);
		this.putMatrix("iris_gbModelViewInverse", modelViewInverse);
		this.putMatrix("iris_gbProjection", projection);
		this.putMatrix("iris_gbProjectionInverse", projectionInverse);
		this.putMatrix("iris_gbModelViewProjection", new Matrix4f(projection).mul(modelView));
		this.putMatrix("iris_ModelViewMatrix", new Matrix4f());
		this.putMatrix("iris_ProjectionMatrix", new Matrix4f().setOrtho(0.0F, 1.0F, 0.0F, 1.0F, 0.0F, 1.0F));
		this.putMatrix("iris_ModelViewMatrixInverse", new Matrix4f());
		this.putMatrix("dhProjection", projection);
		this.putMatrix("dhProjectionInverse", projectionInverse);
		this.putMatrix("iris_TextureMatrix0", new Matrix4f());
		this.putMatrix("iris_TextureMatrix1", new Matrix4f().scaling(1.0F / 256.0F).translate(8.0F, 8.0F, 8.0F));
		this.putMatrix("iris_TextureMatrix2", new Matrix4f().scaling(1.0F / 256.0F).translate(8.0F, 8.0F, 8.0F));
		float[] normalMatrix = new float[9];
		Matrix3f modelView3 = new Matrix3f(modelView);
		if (Math.abs(modelView3.determinant()) > 1.0E-8F) {
			modelView3.invert().transpose();
		}
		modelView3.get(normalMatrix);
		this.standard.put("iris_gbNormalMatrix", normalMatrix);
		this.standard.put("iris_NormalMatrix", normalMatrix);
		this.putMatrix("gbufferPreviousModelView", this.previousModelView);
		this.putMatrix("gbufferPreviousProjection", this.previousProjection);
		this.putMatrix("shadowModelView", shadowModelView);
		this.putMatrix("shadowModelViewInverse", new Matrix4f(shadowModelView).invert());
		this.putMatrix("shadowProjection", shadowProjection);
		this.putMatrix("shadowProjectionInverse", new Matrix4f(shadowProjection).invert());

		this.put("cameraPosition", (float)camera.pos.x, (float)camera.pos.y, (float)camera.pos.z);
		this.put("previousCameraPosition", (float)this.previousCameraPosition.x,
			(float)this.previousCameraPosition.y, (float)this.previousCameraPosition.z);
		this.put("relativeEyePosition", 0.0F, 0.0F, 0.0F);

		// Vanilla sky.sunAngle is radians; Iris sunAngle is 0.25 at noon, 0.75 at
		// midnight. Derive the celestial angle and the sun/moon view positions the
		// same way the reference ShaderUniforms does.
		boolean hasSun = sky.skybox == net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD;
		float celestial = hasSun ? (float)(sky.sunAngle / (Math.PI * 2.0)) : 0.0F;
		celestial -= (float)Math.floor(celestial);
		float sunAngle = celestial < 0.75F ? celestial + 0.25F : celestial - 0.75F;
		float shadowAngle = sunAngle <= 0.5F ? sunAngle : sunAngle - 0.5F;
		this.put("sunAngle", sunAngle);
		this.put("shadowAngle", shadowAngle);
		this.put("moonPhase", sky.moonPhase.index());
		long clock = minecraft.level == null ? 6000L : minecraft.level.getDefaultClockTime();
		this.put("worldTime", (float)Math.floorMod(clock, 24000L));
		this.put("worldDay", (float)Math.floorDiv(clock, 24000L));

		float sunPathRotation = this.pack.directives.constFloat("sunPathRotation", 0.0F);
		Matrix4f celestialMatrix = new Matrix4f(modelView)
			.rotateY((float)Math.toRadians(-90.0))
			.rotateZ((float)Math.toRadians(sunPathRotation))
			.rotateX(celestial * (float)(Math.PI * 2.0));
		Vector4f sunView = celestialMatrix.transform(new Vector4f(0.0F, 100.0F, 0.0F, 0.0F));
		Vector4f moonView = celestialMatrix.transform(new Vector4f(0.0F, -100.0F, 0.0F, 0.0F));
		Vector4f upView = modelView.transform(new Vector4f(0.0F, 100.0F, 0.0F, 0.0F));
		this.put("sunPosition", sunView.x, sunView.y, sunView.z);
		this.put("moonPosition", moonView.x, moonView.y, moonView.z);
		this.put("upPosition", upView.x, upView.y, upView.z);
		Vector4f light = sunAngle <= 0.5F ? sunView : moonView;
		this.put("shadowLightPosition", light.x, light.y, light.z);

		float shadowDistance = this.pack.directives.constFloat("shadowDistance", 160.0F);
		float shadowHalfDepth = Math.max(128.0F, shadowDistance * 1.25F);
		shadowProjection.setOrthoSymmetric(shadowDistance * 2.0F, shadowDistance * 2.0F, 0.05F,
			shadowHalfDepth * 2.0F);
		float skyAngle = shadowAngle - 0.25F;
		if (skyAngle < 0.0F) {
			skyAngle += 1.0F;
		}
		shadowModelView.identity()
			.translate(0.0F, 0.0F, -shadowHalfDepth)
			.rotateX((float)(Math.PI / 2.0))
			.rotateZ(-skyAngle * (float)(Math.PI * 2.0))
			.rotateX((float)Math.toRadians(sunPathRotation));
		float shadowInterval = this.pack.directives.constFloat("shadowIntervalSize", 2.0F);
		if (shadowInterval > 0.0F) {
			double div = shadowInterval;
			float mx = (float)(camera.pos.x - Math.floor(camera.pos.x / div) * div) - shadowInterval * 0.5F;
			float my = (float)(camera.pos.y - Math.floor(camera.pos.y / div) * div) - shadowInterval * 0.5F;
			float mz = (float)(camera.pos.z - Math.floor(camera.pos.z / div) * div) - shadowInterval * 0.5F;
			shadowModelView.translate(mx, my, mz);
		}
		this.putMatrix("shadowModelView", shadowModelView);
		this.putMatrix("shadowModelViewInverse", new Matrix4f(shadowModelView).invert());
		this.putMatrix("shadowProjection", shadowProjection);
		this.putMatrix("shadowProjectionInverse", new Matrix4f(shadowProjection).invert());

		float[] sunColor = color(sky.skyColor, 0.5F, 0.7F, 1.0F);
		this.put("skyColor", sunColor[0], sunColor[1], sunColor[2]);
		this.put("fogColor", camera.fogData.color.x, camera.fogData.color.y, camera.fogData.color.z);
		this.put("fogStart", camera.fogData.renderDistanceStart);
		this.put("fogEnd", camera.fogData.renderDistanceEnd);
		this.put("fogDensity", 0.0F);
		this.put("fogShape", 1.0F);
		this.put("fogMode", 9729.0F);
		this.put("thunderStrength", minecraft.level == null ? 0.0F : minecraft.level.getThunderLevel(partialTick));
		float camIntX = (float)Math.floor(camera.pos.x);
		float camIntY = (float)Math.floor(camera.pos.y);
		float camIntZ = (float)Math.floor(camera.pos.z);
		this.put("cameraPositionInt", camIntX, camIntY, camIntZ);
		this.put("cameraPositionFract", (float)(camera.pos.x - camIntX), (float)(camera.pos.y - camIntY),
			(float)(camera.pos.z - camIntZ));
		float prevIntX = (float)Math.floor(this.previousCameraPosition.x);
		float prevIntY = (float)Math.floor(this.previousCameraPosition.y);
		float prevIntZ = (float)Math.floor(this.previousCameraPosition.z);
		this.put("previousCameraPositionInt", prevIntX, prevIntY, prevIntZ);
		this.put("previousCameraPositionFract", (float)(this.previousCameraPosition.x - prevIntX),
			(float)(this.previousCameraPosition.y - prevIntY), (float)(this.previousCameraPosition.z - prevIntZ));
		float centerDepth = 1.0F;
		if (minecraft.hitResult != null) {
			double hitDistance = minecraft.hitResult.getLocation().distanceTo(camera.pos);
			centerDepth = Mth.clamp((float)(hitDistance / Math.max(1.0, far)), 0.0F, 1.0F);
		}
		this.put("centerDepthSmooth", centerDepth);
		this.put("playerMood", 0.0F);
		this.put("colorModulator", 1.0F, 1.0F, 1.0F, 1.0F);
		this.put("entityColor", 0.0F, 0.0F, 0.0F, 0.0F);
		this.put("entityId", 0.0F);
		this.put("blockEntityId", -1.0F);
		this.put("currentRenderedItemId", -1.0F);
		this.put("dhNearPlane", near);
		this.put("dhFarPlane", far);
		this.put("shadowDistance", this.pack.directives.constFloat("shadowDistance", 160.0F));
		this.put("shadowIntervalSize", this.pack.directives.constFloat("shadowIntervalSize", 2.0F));
		this.put("sunPathRotation", this.pack.directives.constFloat("sunPathRotation", 0.0F));
		this.put("eyeBrightnessHalflife", this.pack.directives.constFloat("eyeBrightnessHalflife", 10.0F));
		this.put("centerDepthHalflife", this.pack.directives.constFloat("centerDepthHalflife", 1.0F));
		this.put("wetnessHalflife", this.pack.directives.constFloat("wetnessHalflife", 600.0F));
		this.put("drynessHalflife", this.pack.directives.constFloat("drynessHalflife", 200.0F));

		this.put("lightningBoltPosition", 0.0F, 0.0F, 0.0F, 0.0F);
		this.put("endFlashIntensity", sky.endFlashIntensity);
		this.put("endFlashPosition", 0.0F, 0.0F, 0.0F);

		float rain = minecraft.level == null ? 0.0F : minecraft.level.getRainLevel(partialTick);
		this.put("rainStrength", rain);
		float wetnessHalflife = this.pack.directives.constFloat("wetnessHalflife", 600.0F);
		float drynessHalflife = this.pack.directives.constFloat("drynessHalflife", 200.0F);
		if (this.smoothedWetness < 0.0F) {
			this.smoothedWetness = rain;
		}
		this.smoothedWetness = halflifeStep(this.smoothedWetness, rain,
			rain > this.smoothedWetness ? wetnessHalflife : drynessHalflife, this.frameTime);
		this.put("wetness", this.smoothedWetness);
		switch (camera.fogType) {
			case WATER: this.put("isEyeInWater", 1.0F); break;
			case LAVA: this.put("isEyeInWater", 2.0F); break;
			case POWDER_SNOW: this.put("isEyeInWater", 3.0F); break;
			default: this.put("isEyeInWater", 0.0F); break;
		}
		this.put("clouds_offset", 0.0F, 0.0F);
		this.put("cloudHeight", state.levelRenderState.cloudHeight);
		this.put("heightLimit", 320.0F);
		this.put("logicalHeightLimit", 256.0F);
		this.put("bedrockLevel", 0.0F);
		this.put("hasSkylight", 1.0F);
		this.put("hasCeiling", 0.0F);
		this.put("renderStage", 0.0F);
		float atlasWidth = 1024.0F;
		float atlasHeight = 1024.0F;
		try {
			com.mojang.blaze3d.textures.GpuTextureView atlasView = minecraft.getTextureManager()
				.getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS).getTextureView();
			if (atlasView != null) {
				atlasWidth = atlasView.getWidth(0);
				atlasHeight = atlasView.getHeight(0);
			}
		} catch (RuntimeException ignored) {
			// atlas not stitched yet
		}
		this.put("atlasSize", atlasWidth, atlasHeight);

		double gamma = minecraft.options.gamma().get();
		this.put("screenBrightness", Mth.clamp((float)((gamma + 0.5) / 2.0), 0.0F, 1.0F));
		this.put("nightVision", 0.0F);
		this.put("blindness", 0.0F);
		this.put("darknessFactor", 0.0F);
		this.put("darknessLightFactor", 0.0F);

		// Keep the custom biome expressions on the temperate default. Photon then
		// picks the normal atmosphere/fog branch without needing a full biome scan.
		this.put("biome", -1.0F);
		this.put("biome_category", 0.0F);
		this.put("biome_precipitation", 0.0F);
		this.put("temperature", 0.5F);
		this.put("rainfall", 0.5F);
		this.put("BIOME_PALE_GARDEN", 0.0F);
		this.put("heldItemId", 0.0F);
		this.put("heldItemId2", 0.0F);
		this.put("heldBlockLightValue", 0.0F);
		this.put("heldBlockLightValue2", 0.0F);

		for (Map.Entry<String, String> macro : PackPrograms.standardMacros("minecraft:overworld").entrySet()) {
			try {
				this.put(macro.getKey(), Float.parseFloat(macro.getValue()));
			} catch (NumberFormatException ignored) {
				// string macros are only used by the preprocessor
			}
		}

		if (minecraft.level != null && player != null) {
			Vec3 eye = player.getEyePosition(partialTick);
			Vec3 relative = eye.subtract(camera.pos);
			this.put("relativeEyePosition", (float)relative.x, (float)relative.y, (float)relative.z);
			this.put("eyePosition", (float)eye.x, (float)eye.y, (float)eye.z);
			BlockPos pos = BlockPos.containing(eye.x, eye.y, eye.z);
			float blockLight = minecraft.level.getBrightness(LightLayer.BLOCK, pos) * 16.0F;
			float skyLight = minecraft.level.getBrightness(LightLayer.SKY, pos) * 16.0F;
			this.put("eyeBrightness", blockLight, skyLight);
			this.put("eyeBrightnessSmooth", blockLight, skyLight);
			this.put("eyeAltitude", (float)eye.y);
			this.put("nightVision", player.getEffectBlendFactor(MobEffects.NIGHT_VISION, partialTick));
			this.put("blindness", player.getEffectBlendFactor(MobEffects.BLINDNESS, partialTick));
			this.put("darknessFactor", player.getEffectBlendFactor(MobEffects.DARKNESS, partialTick));

			this.put("is_on_ground", player.onGround() ? 1.0F : 0.0F);
			this.put("is_sneaking", player.isShiftKeyDown() ? 1.0F : 0.0F);
			this.put("is_sprinting", player.isSprinting() ? 1.0F : 0.0F);
			this.put("is_burning", player.isOnFire() ? 1.0F : 0.0F);
			this.put("is_invisible", player.isInvisible() ? 1.0F : 0.0F);
			this.put("is_hurt", player.hurtTime > 0 ? 1.0F : 0.0F);
			this.put("is_alive", player.isAlive() ? 1.0F : 0.0F);
			this.put("is_in_water", player.isInWater() ? 1.0F : 0.0F);
			this.put("isElytraFlying", player.isFallFlying() ? 1.0F : 0.0F);
			this.put("currentPlayerHealth", player.getHealth());
			this.put("maxPlayerHealth", player.getMaxHealth());
			this.put("currentPlayerHunger", player.getFoodData().getFoodLevel());
			this.put("currentPlayerAir", player.getAirSupply());
			Vec3 look = player.getViewVector(partialTick);
			this.put("playerLookVector", (float)look.x, (float)look.y, (float)look.z);
		}

		Map<String, float[]> result = new HashMap<>(this.standard);
		for (String name : this.uniformNames) {
			float[] value = this.resolve(name);
			if (value != null) {
				result.put(name, value);
			}
		}

		this.previousModelView = modelView;
		this.previousProjection = projection;
		this.previousCameraPosition = camera.pos;
		return result;
	}

	private float[] resolve(final String name) {
		float[] cached = this.computed.get(name);
		if (cached != null) {
			return cached;
		}
		ExprDef definition = this.expressions.get(name);
		if (definition == null) {
			return this.standard.get(name);
		}
		if (!this.evaluating.add(name)) {
			return new float[] { 0.0F };
		}
		float[] value;
		try {
			value = definition.expression.eval(this.context);
		} finally {
			this.evaluating.remove(name);
		}
		if (value == null || value.length == 0) {
			value = new float[] { 0.0F };
		}
		this.computed.put(name, value);
		return value;
	}

	private void put(final String name, final float... values) {
		this.standard.put(name, values);
	}

	private void putMatrix(final String name, final Matrix4f matrix) {
		float[] values = new float[16];
		matrix.get(values);
		this.standard.put(name, values);
	}

	private static float halflifeStep(final float current, final float target, final float halflife,
		final float deltaSeconds) {
		if (halflife <= 0.0F || deltaSeconds <= 0.0F) {
			return target;
		}
		return target + (current - target) * (float)Math.pow(0.5, deltaSeconds / halflife);
	}

	private static float[] color(final int argb, final float fallbackR, final float fallbackG, final float fallbackB) {
		if (argb == 0) {
			return new float[] { fallbackR, fallbackG, fallbackB };
		}
		return new float[] { ((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F,
			(argb & 0xFF) / 255.0F };
	}
}
