package net.minecraft.client.castle.font;

import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.CodepointMap;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EmptyGlyph;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client: smooth TrueType glyphs drawn by the platform.
 *
 * <p>The browser has no FreeType for vanilla's {@code ttf} provider, but it can
 * draw text through a 2D canvas. This provider takes the font bytes, has the
 * page load them as a {@code FontFace}, rasterizes each glyph at the current GUI
 * scale and uploads the anti-aliased coverage into the game's font atlas.
 * Desktop builds do not expose the platform hooks and fall through to the
 * normal FreeType path in {@code TrueTypeGlyphProviderDefinition}.</p>
 *
 * <p>Adapted from Incari Client's SmoothFont (GPL-3.0 with the Minecraft
 * linking exception; see THIRD_PARTY_NOTICES.md).</p>
 */
public final class CastleSmoothFont implements GlyphProvider {

   private static final List<CastleSmoothFont> LOADED = new ArrayList<>();
   private static int guiScale = 2;
   private static @Nullable Runnable reloadGlyphs;

   private final String name;
   private final float size;
   private final float shiftX;
   private final float shiftY;
   private final IntSet codepoints;
   private final CodepointMap<UnbakedGlyph> glyphs = new CodepointMap<>(UnbakedGlyph[]::new, UnbakedGlyph[][]::new);

   private float pixels;
   private float oversample;
   private boolean closed;

   private CastleSmoothFont(
      final String name, final float size, final float shiftX, final float shiftY, final IntSet codepoints
   ) {
      this.name = name;
      this.size = size;
      this.shiftX = shiftX;
      this.shiftY = shiftY;
      this.codepoints = codepoints;
   }

   public static @Nullable GlyphProvider load(
      final ResourceManager resources,
      final Identifier location,
      final float size,
      final float shiftX,
      final float shiftY,
      final String skip
   ) throws IOException {
      byte[] data;
      try (InputStream in = resources.open(location.withPrefix("font/"))) {
         data = in.readAllBytes();
      }

      guiScale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
      String name = "castle-" + location.getNamespace() + "-"
         + location.getPath().replace('/', '-').replace('.', '-');
      if (!CastleClientBridge.loadSmoothFont(name, data)) {
         return null;
      }

      IntSet codepoints = CastleFontCmap.codepoints(data);
      skip.codePoints().forEach(codepoints::remove);
      if (codepoints.isEmpty()) {
         return null;
      }

      CastleSmoothFont font = new CastleSmoothFont(name, size, shiftX, shiftY, codepoints);
      font.oversample = guiScale;
      font.pixels = size * guiScale;
      synchronized (LOADED) {
         LOADED.add(font);
      }

      return font;
   }

   public static void guiScale(final int scale, final Runnable reload) {
      reloadGlyphs = reload;
      int newScale = Math.max(1, scale);
      if (newScale == guiScale) {
         return;
      }

      guiScale = newScale;
      boolean any;
      synchronized (LOADED) {
         any = !LOADED.isEmpty();
         for (CastleSmoothFont font : LOADED) {
            font.rescale();
         }
      }

      if (any) {
         reload.run();
      }
   }

   private synchronized void rescale() {
      if (this.closed || this.oversample == guiScale) {
         return;
      }

      this.oversample = guiScale;
      this.pixels = this.size * guiScale;
      this.glyphs.clear();
   }

   @Override
   public synchronized @Nullable UnbakedGlyph getGlyph(final int codepoint) {
      if (this.closed || !this.codepoints.contains(codepoint)) {
         return null;
      }

      UnbakedGlyph glyph = this.glyphs.get(codepoint);
      if (glyph == null) {
         glyph = this.draw(codepoint);
         if (glyph == null) {
            return null;
         }
         this.glyphs.put(codepoint, glyph);
      }

      return glyph;
   }

   private @Nullable UnbakedGlyph draw(final int codepoint) {
      byte[] packed = CastleClientBridge.smoothFontGlyph(this.name, this.pixels, codepoint);
      if (packed == null || packed.length < 20) {
         return null;
      }

      float advance = Float.intBitsToFloat(readInt(packed, 0)) / this.oversample;
      int left = readInt(packed, 4);
      int top = readInt(packed, 8);
      int width = readInt(packed, 12);
      int height = readInt(packed, 16);
      if (width <= 0 || height <= 0) {
         return new EmptyGlyph(advance);
      }

      int pixels = width * height;
      if (packed.length < 20 + pixels) {
         return new EmptyGlyph(advance);
      }

      byte[] coverage = new byte[pixels];
      System.arraycopy(packed, 20, coverage, 0, pixels);
      return new Drawn(
         advance,
         (float)left / this.oversample + this.shiftX,
         (float)top / this.oversample - this.shiftY,
         width,
         height,
         coverage,
         this.oversample
      );
   }

   private static int readInt(final byte[] bytes, final int at) {
      return (bytes[at] & 0xFF) << 24
         | (bytes[at + 1] & 0xFF) << 16
         | (bytes[at + 2] & 0xFF) << 8
         | bytes[at + 3] & 0xFF;
   }

   @Override
   public IntSet getSupportedGlyphs() {
      return this.codepoints;
   }

   @Override
   public synchronized void close() {
      this.closed = true;
      synchronized (LOADED) {
         LOADED.remove(this);
      }
   }

   private record SmoothInfo(float advance) implements GlyphInfo {
      private static final float OFFSET = 0.5F;

      @Override
      public float getAdvance() {
         return this.advance;
      }

      @Override
      public float getShadowOffset() {
         return OFFSET;
      }

      @Override
      public float getBoldOffset() {
         return OFFSET;
      }
   }

   private record Drawn(
      float advance,
      float bearingLeft,
      float bearingTop,
      int width,
      int height,
      byte[] coverage,
      float oversample
   ) implements UnbakedGlyph, GlyphBitmap {
      @Override
      public GlyphInfo info() {
         return new SmoothInfo(this.advance);
      }

      @Override
      public BakedGlyph bake(final UnbakedGlyph.Stitcher stitcher) {
         return stitcher.stitch(this.info(), this);
      }

      @Override
      public int getPixelWidth() {
         return this.width;
      }

      @Override
      public int getPixelHeight() {
         return this.height;
      }

      @Override
      public float getOversample() {
         return this.oversample;
      }

      @Override
      public float getBearingLeft() {
         return this.bearingLeft;
      }

      @Override
      public float getBearingTop() {
         return this.bearingTop;
      }

      @Override
      public void upload(final int x, final int y, final GpuTexture texture) {
         try (NativeImage image = new NativeImage(NativeImage.Format.LUMINANCE, this.width, this.height, false)) {
            image.getPixelBytes().put(0, this.coverage);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image, 0, 0, x, y);
         }
      }

      @Override
      public boolean isColored() {
         return false;
      }
   }
}
