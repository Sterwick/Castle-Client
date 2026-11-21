package net.minecraft.client.castle.schematics;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Where a schematic stands: its lowest corner, the dimension, and how it is mirrored and
 * turned. Turning and mirroring keep the corner where it is, so the box changes shape in
 * place instead of swinging about a point.
 */
public final class SchematicPlacement {

   public static final int MIRROR_NONE = 0;
   public static final int MIRROR_LEFT_RIGHT = 1;
   public static final int MIRROR_FRONT_BACK = 2;

   private final Schematic schematic;
   private ResourceKey<Level> dimension;
   private int x;
   private int y;
   private int z;
   private int turns;
   private int mirror;

   public SchematicPlacement(final Schematic schematic, final ResourceKey<Level> dimension, final int x, final int y, final int z) {
      this.schematic = schematic;
      this.dimension = dimension;
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public Schematic schematic() {
      return this.schematic;
   }

   public ResourceKey<Level> dimension() {
      return this.dimension;
   }

   public void setDimension(final ResourceKey<Level> dimension) {
      this.dimension = dimension;
   }

   public int originX() {
      return this.x;
   }

   public int originY() {
      return this.y;
   }

   public int originZ() {
      return this.z;
   }

   public void moveTo(final int x, final int y, final int z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public void nudge(final int dx, final int dy, final int dz) {
      this.x += dx;
      this.y += dy;
      this.z += dz;
   }

   public int turns() {
      return this.turns;
   }

   public void turn(final int amount) {
      this.turns = (this.turns + amount) & 3;
   }

   public int mirror() {
      return this.mirror;
   }

   public void mirror(final int mirror) {
      this.mirror = mirror % 3;
   }

   /** The footprint width after the current mirror and turn. */
   public int sizeX() {
      return (this.turns & 1) == 0 ? this.schematic.sizeX() : this.schematic.sizeZ();
   }

   /** The footprint depth after the current mirror and turn. */
   public int sizeZ() {
      return (this.turns & 1) == 0 ? this.schematic.sizeZ() : this.schematic.sizeX();
   }

   public int sizeY() {
      return this.schematic.sizeY();
   }

   public int worldX(final int localX, final int localZ) {
      int mirroredX = this.mirror == MIRROR_LEFT_RIGHT ? this.schematic.sizeX() - 1 - localX : localX;
      int mirroredZ = this.mirror == MIRROR_FRONT_BACK ? this.schematic.sizeZ() - 1 - localZ : localZ;
      switch (this.turns & 3) {
         case 1:
            return this.x + this.schematic.sizeZ() - 1 - mirroredZ;
         case 2:
            return this.x + this.schematic.sizeX() - 1 - mirroredX;
         case 3:
            return this.x + mirroredZ;
         default:
            return this.x + mirroredX;
      }
   }

   public int worldZ(final int localX, final int localZ) {
      int mirroredX = this.mirror == MIRROR_LEFT_RIGHT ? this.schematic.sizeX() - 1 - localX : localX;
      int mirroredZ = this.mirror == MIRROR_FRONT_BACK ? this.schematic.sizeZ() - 1 - localZ : localZ;
      switch (this.turns & 3) {
         case 1:
            return this.z + mirroredX;
         case 2:
            return this.z + this.schematic.sizeZ() - 1 - mirroredZ;
         case 3:
            return this.z + this.schematic.sizeX() - 1 - mirroredX;
         default:
            return this.z + mirroredZ;
      }
   }

   public int worldY(final int localY) {
      return this.y + localY;
   }

   /** Inverse of {@link #worldX(int, int)}; used by the ghost preview's neighbour lookup. */
   public int localX(final int worldX, final int worldZ) {
      int mirroredX;
      int mirroredZ;
      switch (this.turns & 3) {
         case 1:
            mirroredX = worldZ - this.z;
            mirroredZ = this.x + this.schematic.sizeZ() - 1 - worldX;
            break;
         case 2:
            mirroredX = this.x + this.schematic.sizeX() - 1 - worldX;
            mirroredZ = this.z + this.schematic.sizeZ() - 1 - worldZ;
            break;
         case 3:
            mirroredX = this.z + this.schematic.sizeX() - 1 - worldZ;
            mirroredZ = worldX - this.x;
            break;
         default:
            mirroredX = worldX - this.x;
            mirroredZ = worldZ - this.z;
      }
      return this.mirror == MIRROR_LEFT_RIGHT ? this.schematic.sizeX() - 1 - mirroredX : mirroredX;
   }

   /** Inverse of {@link #worldZ(int, int)}; used by the ghost preview's neighbour lookup. */
   public int localZ(final int worldX, final int worldZ) {
      int mirroredX;
      int mirroredZ;
      switch (this.turns & 3) {
         case 1:
            mirroredX = worldZ - this.z;
            mirroredZ = this.x + this.schematic.sizeZ() - 1 - worldX;
            break;
         case 2:
            mirroredX = this.x + this.schematic.sizeX() - 1 - worldX;
            mirroredZ = this.z + this.schematic.sizeZ() - 1 - worldZ;
            break;
         case 3:
            mirroredX = this.z + this.schematic.sizeX() - 1 - worldZ;
            mirroredZ = worldX - this.x;
            break;
         default:
            mirroredX = worldX - this.x;
            mirroredZ = worldZ - this.z;
      }
      return this.mirror == MIRROR_FRONT_BACK ? this.schematic.sizeZ() - 1 - mirroredZ : mirroredZ;
   }

   public BlockPos worldPos(final int localX, final int localY, final int localZ) {
      return new BlockPos(this.worldX(localX, localZ), this.worldY(localY), this.worldZ(localX, localZ));
   }
}
