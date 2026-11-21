package net.minecraft.client.castle.schematics;

import com.mojang.datafixers.DataFixer;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Reads the three schematic files Castle Client knows: Litematica's {@code .litematic},
 * Sponge/WorldEdit {@code .schem} versions 1 to 3, and the game's structure {@code .nbt}.
 *
 * <p>Written from the published file formats. Palette index 0 in the returned schematic is
 * always "nothing"; every file's own palette is mapped onto that.
 */
public final class SchematicReader {

   /** Generous enough for a 33-million-block litematic, small enough not to exhaust a tab. */
   private static final long MAX_NBT_BYTES = 256L * 1024L * 1024L;

   private SchematicReader() {
   }

   public static Schematic read(
      final String fileName, final byte[] bytes, final HolderLookup<Block> lookup, final DataFixer fixer
   ) throws SchematicException {
      if (bytes == null || bytes.length == 0) {
         throw new SchematicException("The file is empty");
      }

      CompoundTag root = readRoot(bytes);
      String name = baseName(fileName);

      if (root.getCompound("Regions").isPresent()) {
         return readLitematic(root, name, lookup);
      }

      CompoundTag sponge = root.getCompound("Schematic").orElse(root);
      if (sponge.contains("Palette") || sponge.getCompound("Blocks").isPresent()) {
         return readSponge(sponge, name, lookup);
      }

      if (root.getList("size").isPresent()
         && (root.getList("palette").isPresent() || root.getList("palettes").isPresent())) {
         return readStructure(root, name, lookup, fixer);
      }

      if (root.contains("Blocks") && !root.contains("Palette")) {
         throw new SchematicException("MCEdit .schematic files are not supported; use .litematic, .schem or .nbt");
      }

      throw new SchematicException("Unrecognised schematic file");
   }

   private static CompoundTag readRoot(final byte[] bytes) throws SchematicException {
      try {
         if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B) {
            try (
               InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes));
               DataInputStream data = new DataInputStream(in)
            ) {
               return NbtIo.read(data, NbtAccounter.create(MAX_NBT_BYTES));
            }
         }

         try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.read(data, NbtAccounter.create(MAX_NBT_BYTES));
         }
      } catch (IOException | RuntimeException exception) {
         throw new SchematicException("Not a schematic, or a broken one", exception);
      }
   }

   private static String baseName(final String fileName) {
      if (fileName == null || fileName.isEmpty()) {
         return "Schematic";
      }

      String name = fileName;
      int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
      if (slash >= 0) {
         name = name.substring(slash + 1);
      }
      int dot = name.lastIndexOf('.');
      if (dot > 0) {
         name = name.substring(0, dot);
      }
      return name.isEmpty() ? "Schematic" : name;
   }

   private static @Nullable BlockState readState(final CompoundTag tag, final HolderLookup<Block> lookup) {
      Optional<String> name = tag.getString("Name");
      if (name.isEmpty()) {
         return null;
      }

      Identifier id = Identifier.tryParse(name.get());
      if (id == null || BuiltInRegistries.BLOCK.getOptional(id).isEmpty()) {
         return null;
      }

      return NbtUtils.readBlockState(lookup, tag);
   }

   private static @Nullable BlockState parseState(final String value, final HolderLookup<Block> lookup) {
      try {
         return BlockStateParser.parseForBlock(lookup, value, true).blockState();
      } catch (Exception exception) {
         return null;
      }
   }

   private static Schematic readLitematic(
      final CompoundTag root, final String name, final HolderLookup<Block> lookup
   ) throws SchematicException {
      CompoundTag regionsTag = root.getCompound("Regions").orElseThrow();
      PaletteBuilder palette = new PaletteBuilder();
      List<Region> regions = new ArrayList<>();
      int minX = Integer.MAX_VALUE;
      int minY = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxY = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (String key : regionsTag.keySet()) {
         CompoundTag region = regionsTag.getCompoundOrEmpty(key);
         int[] position = vec(region, "Position", 0, 0, 0);
         int[] size = vec(region, "Size", 0, 0, 0);
         int sizeX = Math.abs(size[0]);
         int sizeY = Math.abs(size[1]);
         int sizeZ = Math.abs(size[2]);
         if (sizeX == 0 || sizeY == 0 || sizeZ == 0) {
            continue;
         }

         int regionX = size[0] >= 0 ? position[0] : position[0] + size[0] + 1;
         int regionY = size[1] >= 0 ? position[1] : position[1] + size[1] + 1;
         int regionZ = size[2] >= 0 ? position[2] : position[2] + size[2] + 1;

         ListTag paletteTag = region.getListOrEmpty("BlockStatePalette");
         int[] regionPalette = new int[paletteTag.size()];
         for (int i = 0; i < paletteTag.size(); i++) {
            regionPalette[i] = palette.add(readState(paletteTag.getCompoundOrEmpty(i), lookup));
         }

         long[] data = region.getLongArray("BlockStates").orElse(new long[0]);
         regions.add(new Region(regionX, regionY, regionZ, sizeX, sizeY, sizeZ, regionPalette, data));

         minX = Math.min(minX, regionX);
         minY = Math.min(minY, regionY);
         minZ = Math.min(minZ, regionZ);
         maxX = Math.max(maxX, regionX + sizeX - 1);
         maxY = Math.max(maxY, regionY + sizeY - 1);
         maxZ = Math.max(maxZ, regionZ + sizeZ - 1);
      }

      if (regions.isEmpty()) {
         throw new SchematicException("The .litematic has no regions");
      }

      int sizeX = maxX - minX + 1;
      int sizeY = maxY - minY + 1;
      int sizeZ = maxZ - minZ + 1;
      long volume = (long)sizeX * sizeY * sizeZ;
      checkBox(volume, sizeX, sizeY, sizeZ);

      int bits = Schematic.bitsFor(palette.states.size());
      long[] blocks = new long[(int)((volume * bits + 63L) / 64L)];

      for (Region region : regions) {
         int regionBits = Schematic.bitsFor(region.palette.length);
         int index = 0;
         for (int y = 0; y < region.sizeY; y++) {
            for (int z = 0; z < region.sizeZ; z++) {
               for (int x = 0; x < region.sizeX; x++, index++) {
                  if (region.data.length == 0) {
                     continue;
                  }
                  int source = Schematic.getPacked(region.data, regionBits, index);
                  if (source < 0 || source >= region.palette.length) {
                     continue;
                  }
                  int target = region.palette[source];
                  if (target == 0) {
                     continue;
                  }
                  int globalX = region.x - minX + x;
                  int globalY = region.y - minY + y;
                  int globalZ = region.z - minZ + z;
                  Schematic.setPacked(blocks, bits, (globalY * sizeZ + globalZ) * sizeX + globalX, target);
               }
            }
         }
      }

      String author = root.getCompound("Metadata").flatMap(metadata -> metadata.getString("Author")).orElse("");
      return new Schematic(name, author, "litematic", sizeX, sizeY, sizeZ, palette.states, blocks, bits);
   }

   private static Schematic readSponge(
      final CompoundTag body, final String name, final HolderLookup<Block> lookup
   ) throws SchematicException {
      int sizeX = dimension(body, "Width");
      int sizeY = dimension(body, "Height");
      int sizeZ = dimension(body, "Length");
      if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
         throw new SchematicException("The .schem has no size");
      }

      long volume = (long)sizeX * sizeY * sizeZ;
      checkBox(volume, sizeX, sizeY, sizeZ);

      CompoundTag blocksTag = body.getCompound("Blocks").orElse(body);
      CompoundTag paletteTag = blocksTag.getCompound("Palette").orElse(null);
      if (paletteTag == null) {
         throw new SchematicException("The .schem has no palette");
      }

      int highest = -1;
      for (String key : paletteTag.keySet()) {
         highest = Math.max(highest, paletteTag.getIntOr(key, -1));
      }
      if (highest < 0) {
         throw new SchematicException("The .schem palette is empty");
      }

      PaletteBuilder palette = new PaletteBuilder();
      int[] sourceToGlobal = new int[highest + 1];
      for (String key : paletteTag.keySet()) {
         int source = paletteTag.getIntOr(key, -1);
         if (source >= 0 && source < sourceToGlobal.length) {
            sourceToGlobal[source] = palette.add(parseState(key, lookup));
         }
      }

      byte[] data = blocksTag.getByteArray("Data").orElseGet(() -> body.getByteArray("BlockData").orElse(new byte[0]));
      if (data.length == 0) {
         throw new SchematicException("The .schem has no block data");
      }

      int bits = Schematic.bitsFor(palette.states.size());
      long[] blocks = new long[(int)((volume * bits + 63L) / 64L)];
      int cursor = 0;
      int value = 0;
      int shift = 0;

      for (byte raw : data) {
         value |= (raw & 0x7F) << shift;
         if ((raw & 0x80) == 0) {
            if (cursor < volume) {
               int source = value;
               int target = source >= 0 && source < sourceToGlobal.length ? sourceToGlobal[source] : 0;
               if (target != 0) {
                  Schematic.setPacked(blocks, bits, cursor, target);
               }
               cursor++;
            }
            value = 0;
            shift = 0;
         } else {
            shift += 7;
            if (shift > 28) {
               throw new SchematicException("The .schem block data is malformed");
            }
         }
      }

      String author = body.getCompound("Metadata").flatMap(metadata -> metadata.getString("Author")).orElse("");
      return new Schematic(name, author, "schem", sizeX, sizeY, sizeZ, palette.states, blocks, bits);
   }

   private static Schematic readStructure(
      final CompoundTag original, final String name, final HolderLookup<Block> lookup, final DataFixer fixer
   ) throws SchematicException {
      CompoundTag root = original;
      int version = original.getIntOr("DataVersion", 0);
      if (version > 0) {
         try {
            root = DataFixTypes.STRUCTURE.updateToCurrentVersion(fixer, original, version);
         } catch (RuntimeException ignored) {
            // The structure is still readable in most cases; a bad state becomes air.
         }
      }

      ListTag sizeTag = root.getListOrEmpty("size");
      int sizeX = sizeTag.getIntOr(0, 0);
      int sizeY = sizeTag.getIntOr(1, 0);
      int sizeZ = sizeTag.getIntOr(2, 0);
      if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
         throw new SchematicException("The structure has no size");
      }

      long volume = (long)sizeX * sizeY * sizeZ;
      checkBox(volume, sizeX, sizeY, sizeZ);

      ListTag paletteTag = root.getListOrEmpty("palette");
      if (paletteTag.size() == 0) {
         ListTag palettes = root.getListOrEmpty("palettes");
         if (palettes.size() > 0) {
            paletteTag = palettes.getListOrEmpty(0);
         }
      }
      if (paletteTag.size() == 0) {
         throw new SchematicException("The structure has no palette");
      }

      PaletteBuilder palette = new PaletteBuilder();
      int[] sourceToGlobal = new int[paletteTag.size()];
      for (int i = 0; i < paletteTag.size(); i++) {
         sourceToGlobal[i] = palette.add(readState(paletteTag.getCompoundOrEmpty(i), lookup));
      }

      int bits = Schematic.bitsFor(palette.states.size());
      long[] blocks = new long[(int)((volume * bits + 63L) / 64L)];

      ListTag blocksTag = root.getListOrEmpty("blocks");
      for (int i = 0; i < blocksTag.size(); i++) {
         CompoundTag blockTag = blocksTag.getCompoundOrEmpty(i);
         ListTag pos = blockTag.getListOrEmpty("pos");
         int x = pos.getIntOr(0, 0);
         int y = pos.getIntOr(1, 0);
         int z = pos.getIntOr(2, 0);
         if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
            continue;
         }

         int source = blockTag.getIntOr("state", -1);
         if (source < 0 || source >= sourceToGlobal.length) {
            continue;
         }

         int target = sourceToGlobal[source];
         if (target != 0) {
            Schematic.setPacked(blocks, bits, (y * sizeZ + z) * sizeX + x, target);
         }
      }

      return new Schematic(name, "", "nbt", sizeX, sizeY, sizeZ, palette.states, blocks, bits);
   }

   private static void checkBox(final long volume, final int sizeX, final int sizeY, final int sizeZ) throws SchematicException {
      if (volume > Schematic.MAX_VOLUME) {
         throw new SchematicException(
            "Schematic is too big (" + sizeX + "x" + sizeY + "x" + sizeZ + "); the limit is 33 million blocks"
         );
      }
      if (volume <= 0) {
         throw new SchematicException("Schematic has no blocks");
      }
   }

   private static int dimension(final CompoundTag tag, final String key) {
      Optional<Integer> integer = tag.getInt(key);
      if (integer.isPresent()) {
         return integer.get();
      }
      Optional<Short> shortValue = tag.getShort(key);
      if (shortValue.isPresent()) {
         return shortValue.get() & 0xFFFF;
      }
      Optional<Byte> byteValue = tag.getByte(key);
      if (byteValue.isPresent()) {
         return byteValue.get() & 0xFF;
      }
      return 0;
   }

   private static int[] vec(final CompoundTag tag, final String key, final int x, final int y, final int z) {
      Optional<CompoundTag> compound = tag.getCompound(key);
      if (compound.isPresent()) {
         CompoundTag vec = compound.get();
         return new int[]{vec.getIntOr("x", x), vec.getIntOr("y", y), vec.getIntOr("z", z)};
      }

      Optional<int[]> array = tag.getIntArray(key);
      if (array.isPresent() && array.get().length >= 3) {
         return new int[]{array.get()[0], array.get()[1], array.get()[2]};
      }

      Optional<ListTag> list = tag.getList(key);
      if (list.isPresent() && list.get().size() >= 3) {
         ListTag vec = list.get();
         return new int[]{vec.getIntOr(0, x), vec.getIntOr(1, y), vec.getIntOr(2, z)};
      }

      return new int[]{x, y, z};
   }

   private record Region(
      int x, int y, int z, int sizeX, int sizeY, int sizeZ, int[] palette, long[] data
   ) {
   }

   private static final class PaletteBuilder {
      private final List<BlockState> states = new ArrayList<>();
      private final Map<BlockState, Integer> indices = new HashMap<>();

      private PaletteBuilder() {
         this.states.add(null);
      }

      private int add(final @Nullable BlockState state) {
         if (state == null) {
            return 0;
         }

         Integer existing = this.indices.get(state);
         if (existing != null) {
            return existing;
         }

         int index = this.states.size();
         this.states.add(state);
         this.indices.put(state, index);
         if (this.states.size() > Schematic.MAX_PALETTE) {
            throw new IllegalStateException("Schematic palette is too large");
         }
         return index;
      }
   }
}
