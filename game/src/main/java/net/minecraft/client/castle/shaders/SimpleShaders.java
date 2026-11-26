package net.minecraft.client.castle.shaders;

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
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Simple Shaders (phase one): a lightweight full-screen colour pass. It does
 * not load OptiFine/Iris packs; it applies exposure, saturation, contrast,
 * vignette and a small unsharp mask to the world before the HUD is drawn.
 */
public final class SimpleShaders {

   public static final SimpleShaders INSTANCE = new SimpleShaders();

   private static final Identifier PIPELINE_ID = Identifier.fromNamespaceAndPath("castle", "pipeline/simple_shaders");
   private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("minecraft", "core/screenquad");
   private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath("castle", "core/simple_shaders");

   private final Matrix4f identity = new Matrix4f();
   private final Matrix4f textureMatrix = new Matrix4f();
   private final Vector4f color = new Vector4f();
   private final Vector3f offset = new Vector3f();
   private RenderPipeline pipeline;
   private RenderTarget scratch;

   private SimpleShaders() {
   }

   public void apply(final RenderTarget main) {
      if (!CastleClientBridge.getCastleBoolean("simpleShaders")
         || main.getColorTexture() == null
         || main.getColorTextureView() == null) {
         return;
      }

      float exposure = clamp((float)CastleClientBridge.getCastleNumber("simpleShadersExposure", 1.0), 0.5F, 2.0F);
      float saturation = clamp((float)CastleClientBridge.getCastleNumber("simpleShadersSaturation", 1.1), 0.0F, 2.0F);
      float contrast = clamp((float)CastleClientBridge.getCastleNumber("simpleShadersContrast", 1.05), 0.5F, 2.0F);
      float vignette = clamp((float)CastleClientBridge.getCastleNumber("simpleShadersVignette", 0.25), 0.0F, 1.0F);
      float sharpen = clamp((float)CastleClientBridge.getCastleNumber("simpleShadersSharpen", 0.2), 0.0F, 1.0F);

      if (neutral(exposure, 1.0F) && neutral(saturation, 1.0F) && neutral(contrast, 1.0F)
         && vignette <= 0.0001F && sharpen <= 0.0001F) {
         return;
      }

      if (this.scratch == null || this.scratch.width != main.width || this.scratch.height != main.height) {
         if (this.scratch != null) {
            this.scratch.destroyBuffers();
         }

         this.scratch = new TextureTarget("Castle Simple Shaders", main.width, main.height, false, GpuFormat.RGBA8_UNORM);
      }

      this.color.set(exposure, saturation, contrast, vignette);
      this.offset.set(sharpen, 0.0F, 0.0F);

      try (RenderPass pass = RenderSystem.getDevice()
            .createCommandEncoder()
            .createRenderPass(
               () -> "Castle Simple Shaders",
               this.scratch.getColorTextureView(),
               Optional.empty(),
               null,
               OptionalDouble.empty()
            )) {
         pass.setPipeline(this.pipeline());
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("DynamicTransforms",
            RenderSystem.getDynamicUniforms().writeTransform(this.identity, this.color, this.offset, this.textureMatrix));
         pass.bindTexture("InSampler", main.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
         pass.draw(3, 1, 0, 0);
      }

      RenderSystem.getDevice()
         .createCommandEncoder()
         .copyTextureToTexture(this.scratch.getColorTexture(), main.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
   }

   private static boolean neutral(final float value, final float target) {
      return Math.abs(value - target) <= 0.0001F;
   }

   private static float clamp(final float value, final float min, final float max) {
      return Math.max(min, Math.min(max, value));
   }

   private RenderPipeline pipeline() {
      if (this.pipeline == null) {
         this.pipeline = RenderPipeline.builder()
            .withLocation(PIPELINE_ID)
            .withVertexShader(VERTEX_SHADER)
            .withFragmentShader(FRAGMENT_SHADER)
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, 15))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(false)
            .build();
      }

      return this.pipeline;
   }
}
