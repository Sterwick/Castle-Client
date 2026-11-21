package net.minecraft.client.castle.schematics;

import java.util.List;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A structure read from a schematic file: a box of block states, packed palette indices,
 * and the per-block counts the HUD and the material list need.
 *
 * <p>Palette index 0 always means "nothing": no block is wanted there. That is how a
 * litematic's area outside its regions and a structure template's void are represented.
 * Air that a file explicitly wants is a normal palette entry, so the verifier can tell
 * "leave this alone" from "clear this".
 */
public final class Schematic {

   /** The largest box accepted, so a file cannot exhaust a browser tab's memory. */
   public static final long MAX_VOLUME = 1L << 25;

   /** The largest palette accepted; 20 bits per block is already far past real files. */
   public static final int MAX_PALETTE = 1 << 20;

   private final String name;
   private final String author;
   private final String format;
   private final int sizeX;
   private final int sizeY;
   private final int sizeZ;
   private final List<BlockState> palette;
   private final long[] blocks;
   private final int bits;
   private final int[] counts;
   private final int[] sectionCounts;
   private final int sectionsX;
   private final int sectionsY;
   private final int sectionsZ;
   private final int total;

   Schematic(
      final String name,
      final String author,
      final String format,
      final int sizeX,
      final int sizeY,
      final int sizeZ,
      final List<BlockState> palette,
      final long[] blocks,
      final int bits
   ) {
      this.name = name;
      this.author = author;
      this.format = format;
      this.sizeX = sizeX;
      this.sizeY = sizeY;
      this.sizeZ = sizeZ;
      this.palette = palette;
      this.blocks = blocks;
      this.bits = bits;
      this.sectionsX = (sizeX + 15) >> 4;
      this.sectionsY = (sizeY + 15) >> 4;
      this.sectionsZ = (sizeZ + 15) >> 4;
      this.counts = new int[palette.size()];
      this.sectionCounts = new int[this.sectionsX * this.sectionsY * this.sectionsZ];
      int nonAir = 0;

      for (int y = 0; y < sizeY; y++) {
         for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
               int index = getPacked(blocks, bits, (y * sizeZ + z) * sizeX + x);
               if (index != 0) {
                  this.counts[index]++;
                  this.sectionCounts[sectionIndex(x >> 4, y >> 4, z >> 4)]++;
                  BlockState state = palette.get(index);
                  if (state != null && !state.isAir()) {
                     nonAir++;
                  }
               }
            }
         }
      }

      this.total = nonAir;
   }

   public String name() {
      return this.name;
   }

   public String author() {
      return this.author;
   }

   public String format() {
      return this.format;
   }

   public int sizeX() {
      return this.sizeX;
   }

   public int sizeY() {
      return this.sizeY;
   }

   public int sizeZ() {
      return this.sizeZ;
   }

   public int volume() {
      return this.sizeX * this.sizeY * this.sizeZ;
   }

   public List<BlockState> palette() {
      return this.palette;
   }

   public int paletteSize() {
      return this.palette.size();
   }

   public int count(final int paletteIndex) {
      return this.counts[paletteIndex];
   }

   /** Blocks the schematic actually wants built, air excluded. */
   public int total() {
      return this.total;
   }

   public int sectionsX() {
      return this.sectionsX;
   }

   public int sectionsY() {
      return this.sectionsY;
   }

   public int sectionsZ() {
      return this.sectionsZ;
   }

   public int sectionCount(final int sectionIndex) {
      return this.sectionCounts[sectionIndex];
   }

   /** The wanted state at a local position, or null for "nothing". */
   public BlockState stateAt(final int x, final int y, final int z) {
      return this.palette.get(this.paletteIndexAt(x, y, z));
   }

   public int paletteIndexAt(final int x, final int y, final int z) {
      return getPacked(this.blocks, this.bits, (y * this.sizeZ + z) * this.sizeX + x);
   }

   private int sectionIndex(final int sx, final int sy, final int sz) {
      return (sy * this.sectionsZ + sz) * this.sectionsX + sx;
   }

   static int bitsFor(final int paletteSize) {
      return Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, paletteSize - 1)));
   }

   static int getPacked(final long[] words, final int bits, final int index) {
      long bit = (long)index * bits;
      int word = (int)(bit >>> 6);
      int shift = (int)(bit & 63L);
      long value = words[word] >>> shift;
      if (shift + bits > 64) {
         value |= words[word + 1] << (64 - shift);
      }
      return (int)(value & ((1L << bits) - 1L));
   }

   static void setPacked(final long[] words, final int bits, final int index, final int value) {
      long bit = (long)index * bits;
      int word = (int)(bit >>> 6);
      int shift = (int)(bit & 63L);
      long mask = ((1L << bits) - 1L) << shift;
      words[word] = words[word] & ~mask | (value & ((1L << bits) - 1L)) << shift;
      if (shift + bits > 64) {
         int spill = 64 - shift;
         long highMask = (1L << (bits - spill)) - 1L;
         words[word + 1] = words[word + 1] & ~highMask | (value >>> spill) & highMask;
      }
   }
}
