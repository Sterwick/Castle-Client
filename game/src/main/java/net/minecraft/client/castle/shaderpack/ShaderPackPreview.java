package net.minecraft.client.castle.shaderpack;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.lax1dude.eaglercraft.v1_8.internal.CastleShaderRuntime;
import net.minecraft.util.Util;

/**
 * Stage two preview: copies the rendered world through the pack's final
 * full-screen shader. This proves the GL bridge, render targets and sampler
 * binding; terrain/water/shadows will move onto the pack programs next.
 */
public final class ShaderPackPreview {

   public static final ShaderPackPreview INSTANCE = new ShaderPackPreview();

   private TextureTarget input;
   private TextureTarget output;

   private ShaderPackPreview() {
   }

   public void apply(final RenderTarget main) {
      if (!CastleClientBridge.getCastleBoolean("shaderPackPreview")
         || main.getColorTexture() == null
         || main.getColorTextureView() == null) {
         return;
      }

      int program = ShaderPackManager.finalProgram();
      if (program == 0) {
         return;
      }

      if (this.input == null || this.input.width != main.width || this.input.height != main.height) {
         if (this.input != null) {
            this.input.destroyBuffers();
         }
         if (this.output != null) {
            this.output.destroyBuffers();
         }
         this.input = new TextureTarget("Castle shader pack input", main.width, main.height, false, GpuFormat.RGBA8_UNORM);
         this.output = new TextureTarget("Castle shader pack output", main.width, main.height, false, GpuFormat.RGBA8_UNORM);
      }

      RenderSystem.getDevice()
         .createCommandEncoder()
         .copyTextureToTexture(main.getColorTexture(), this.input.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);

      boolean linearized = CastleShaderRuntime.linearizeForPreview(
         this.input.getColorTexture(),
         this.output.getColorTexture(),
         main.width,
         main.height
      );

      boolean drawn = linearized && CastleShaderRuntime.drawFinal(
         this.output.getColorTexture(),
         this.input.getColorTexture(),
         program,
         main.width,
         main.height,
         (float)(Util.getMillis() / 1000.0)
      );

      if (drawn) {
         RenderSystem.getDevice()
            .createCommandEncoder()
            .copyTextureToTexture(this.input.getColorTexture(), main.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
      }
   }
}
