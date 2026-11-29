package net.minecraft.client.gui.components;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

public class LogoRenderer {
   public static final Identifier CASTLE_LOGO = Identifier.withDefaultNamespace("textures/gui/title/minecraft.png");
   public static final int LOGO_WIDTH = 256;
   public static final int LOGO_HEIGHT = 85;
   private static final int LOGO_TEXTURE_WIDTH = 256;
   private static final int LOGO_TEXTURE_HEIGHT = 85;
   public static final int DEFAULT_HEIGHT_OFFSET = 30;
   private final boolean keepLogoThroughFade;

   public LogoRenderer(final boolean keepLogoThroughFade) {
      this.keepLogoThroughFade = keepLogoThroughFade;
   }

   public void extractRenderState(final GuiGraphicsExtractor graphics, final int width, final float alpha) {
      this.extractRenderState(graphics, width, alpha, 30);
   }

   public void extractRenderState(final GuiGraphicsExtractor graphics, final int width, final float alpha, final int heightOffset) {
      this.extractRenderStateAt(graphics, width / 2 - LOGO_WIDTH / 2, heightOffset, alpha);
   }

   /** Draws the logo with its top-left at {@code x,y}. */
   public void extractRenderStateAt(final GuiGraphicsExtractor graphics, final int x, final int y, final float alpha) {
      float effectiveAlpha = this.keepLogoThroughFade ? 1.0F : alpha;
      int color = ARGB.white(effectiveAlpha);
      graphics.blit(
         RenderPipelines.GUI_TEXTURED,
         CASTLE_LOGO,
         x,
         y,
         0.0F,
         0.0F,
         LOGO_WIDTH,
         LOGO_HEIGHT,
         LOGO_TEXTURE_WIDTH,
         LOGO_TEXTURE_HEIGHT,
         color
      );
   }

   public boolean keepLogoThroughFade() {
      return this.keepLogoThroughFade;
   }
}
