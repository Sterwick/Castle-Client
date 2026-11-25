package net.minecraft.client.castle.motionblur;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.util.Optional;
import java.util.OptionalDouble;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Motion Blur: lightweight frame blending ported from MotionBlur Plus.
 *
 * <p>After the world is rendered (and before the HUD), the previous frame is
 * drawn over the current one with an alpha equal to the configured strength,
 * then the blended result is kept as the next frame's history. Two full-screen
 * textured draws per frame: no depth work, no extra scene passes, and the HUD
 * stays sharp because it is drawn afterwards.</p>
 */
public final class MotionBlur {

   public static final MotionBlur INSTANCE = new MotionBlur();

   private static final Identifier PIPELINE_ID = Identifier.fromNamespaceAndPath("castle", "pipeline/motion_blur");
   private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("minecraft", "core/screenquad");
   private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath("castle", "core/motion_blur");

   private final Matrix4f identity = new Matrix4f();
   private final Vector4f color = new Vector4f();
   private RenderPipeline pipeline;
   private RenderTarget history;
   private boolean hasHistory;

   private MotionBlur() {
   }

   public void apply(final RenderTarget main) {
      if (!CastleClientBridge.getCastleBoolean("motionBlur")) {
         this.hasHistory = false;
         return;
      }

      float strength = (float)CastleClientBridge.getCastleNumber("motionBlurStrength", 0.35);
      strength = Math.max(0.0F, Math.min(0.95F, strength));
      if (strength <= 0.0F || main.getColorTexture() == null || main.getColorTextureView() == null) {
         this.hasHistory = false;
         return;
      }

      if (this.history == null || this.history.width != main.width || this.history.height != main.height) {
         if (this.history != null) {
            this.history.destroyBuffers();
         }

         this.history = new TextureTarget("Castle Motion Blur History", main.width, main.height, false, GpuFormat.RGBA8_UNORM);
         this.hasHistory = false;
      }

      if (!this.hasHistory) {
         RenderSystem.getDevice()
            .createCommandEncoder()
            .copyTextureToTexture(main.getColorTexture(), this.history.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
         this.hasHistory = true;
         return;
      }

      this.color.set(1.0F, 1.0F, 1.0F, strength);
      try (RenderPass pass = RenderSystem.getDevice()
            .createCommandEncoder()
            .createRenderPass(() -> "Castle motion blur", main.getColorTextureView(), Optional.empty(), null, OptionalDouble.empty())) {
         pass.setPipeline(this.pipeline());
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(this.identity, this.color));
         pass.bindTexture("InSampler", this.history.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
         pass.draw(3, 1, 0, 0);
      }

      RenderSystem.getDevice()
         .createCommandEncoder()
         .copyTextureToTexture(main.getColorTexture(), this.history.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
   }

   private RenderPipeline pipeline() {
      if (this.pipeline == null) {
         this.pipeline = RenderPipeline.builder()
            .withLocation(PIPELINE_ID)
            .withVertexShader(VERTEX_SHADER)
            .withFragmentShader(FRAGMENT_SHADER)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(false)
            .build();
      }

      return this.pipeline;
   }
}
