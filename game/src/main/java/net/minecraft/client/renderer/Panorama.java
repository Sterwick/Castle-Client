package net.minecraft.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Castle Client: the menus no longer show the vanilla spinning cube-map
 * panorama. This draws one static, pre-darkened frame instead, cover-fitted to
 * the window so the photo keeps its proportions on any aspect ratio.
 *
 * The cube map itself is still registered by {@link GuiRenderer}; it is simply
 * never drawn, because no {@code PanoramaRenderState} is emitted any more.
 *
 * The frame comes from {@code wasm-toolchain/make-menu-background.js}
 * ({@code npm run make:menu-background}), which reads {@code panorama.png} in
 * the repo root by default and also applies the brightness reduction. Replace
 * that photo and re-run the script to change it.
 */
public class Panorama {
   public static final Identifier PANORAMA_OVERLAY = Identifier.withDefaultNamespace("textures/gui/title/background/panorama_overlay.png");
   // Texture ids include the extension: SimpleTexture loads this exact resource.
   private static final Identifier CASTLE_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/title/background/castle_menu.png");
   // Fallback only: the real size is read from the loaded texture, since the
   // generator can be re-run at a different width.
   private static final int BACKGROUND_WIDTH = 1920;
   private static final int BACKGROUND_HEIGHT = 887;
   // A stale assets.epk can never gain the file mid-session; stop probing after
   // this many frames and keep the fallback background.
   private static final int MISSING_BACKGROUND_RECHECKS = 60;

   private boolean backgroundResolved;
   private boolean backgroundPresent;
   private int backgroundChecks;

   public void startSpin() {
      // Static background: kept so TitleScreen's existing call sites stay valid.
      // Re-probe on every title-screen visit: a resource reload may have changed
      // whether castle_menu.png is available.
      this.backgroundResolved = false;
      this.backgroundPresent = false;
      this.backgroundChecks = 0;
   }

   public void holdSpin() {
      // Static background: kept so the accessibility onboarding screen still compiles.
   }

   public void extractRenderState(final GuiGraphicsExtractor graphics, final int width, final int height) {
      Minecraft minecraft = Minecraft.getInstance();
      // Drop the cube-map state so GuiRenderer skips the panorama pass entirely.
      minecraft.gameRenderer.gameRenderState().guiRenderState.panoramaRenderState = null;

      if (width <= 0 || height <= 0) {
         return;
      }

      if (!this.hasBackground(minecraft)) {
         this.drawFallback(graphics, width, height);
         return;
      }

      int textureWidth = BACKGROUND_WIDTH;
      int textureHeight = BACKGROUND_HEIGHT;
      try {
         var texture = minecraft.getTextureManager().getTexture(CASTLE_BACKGROUND).getTexture();
         textureWidth = texture.getWidth(0);
         textureHeight = texture.getHeight(0);
      } catch (RuntimeException ignored) {
         // Texture not uploaded yet (first frame); the fallback size is exact.
      }

      // Cover-fit: crop the wider axis instead of squashing the photo.
      float targetAspect = (float)width / (float)height;
      float sourceAspect = (float)textureWidth / (float)textureHeight;
      int uWidth;
      int vHeight;
      float u = 0.0F;
      float v = 0.0F;
      if (sourceAspect > targetAspect) {
         uWidth = Math.max(1, Math.round(textureHeight * targetAspect));
         vHeight = textureHeight;
         u = (textureWidth - uWidth) * 0.5F;
      } else {
         uWidth = textureWidth;
         vHeight = Math.max(1, Math.round(textureWidth / targetAspect));
         v = (textureHeight - vHeight) * 0.5F;
      }

      graphics.blit(
         RenderPipelines.GUI_TEXTURED,
         CASTLE_BACKGROUND,
         0,
         0,
         u,
         v,
         width,
         height,
         uWidth,
         vHeight,
         textureWidth,
         textureHeight
      );
      // The vanilla vignette keeps the menu text readable on top of the photo.
      graphics.blit(RenderPipelines.GUI_TEXTURED, PANORAMA_OVERLAY, 0, 0, 0.0F, 0.0F, width, height, 16, 128, 16, 128);
   }

   /**
    * Checks the resource pack instead of the TextureManager: asking the texture
    * manager for a missing id silently uploads the magenta checkerboard.
    */
   private boolean hasBackground(final Minecraft minecraft) {
      if (!this.backgroundResolved) {
         var manager = minecraft.getResourceManager();
         if (manager != null && manager.getResource(CASTLE_BACKGROUND).isPresent()) {
            this.backgroundPresent = true;
            this.backgroundResolved = true;
         } else if (++this.backgroundChecks >= MISSING_BACKGROUND_RECHECKS) {
            this.backgroundResolved = true;
         }
      }

      return this.backgroundPresent;
   }

   private void drawFallback(final GuiGraphicsExtractor graphics, final int width, final int height) {
      // A stale assets.epk used to show the missing-texture checkerboard here.
      // A dark gradient looks deliberate and keeps the menu text readable.
      graphics.fillGradient(0, 0, width, height, 0xFF1B2436, 0xFF05070D);
      graphics.blit(RenderPipelines.GUI_TEXTURED, PANORAMA_OVERLAY, 0, 0, 0.0F, 0.0F, width, height, 16, 128, 16, 128);
   }
}
