package net.minecraft.client.castle.schematics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Cached section meshes for schematic ghosts, following Incari's client: each 16-block
 * section is meshed once with the game's block models and kept until the ghost revision
 * changes. A frame only copies each kept section's quads into the translucent moving-block
 * buffer, fully lit and at the schematic opacity, so it sorts with the world and costs a
 * handful of draws instead of re-tessellating every block.
 */
final class SchematicGhostRenderer {

   /** Sections meshed in a frame at most, nearest first. */
   private static final int MESHES_PER_FRAME = 2;

   /** Quads kept over every section at most, about 10 MB. */
   private static final int MAX_QUADS = 1 << 16;

   /** Frames a section may go undrawn before its mesh is let go. */
   private static final int KEEP_FRAMES = 60;

   /** The module's default opacity for ghosts. */
   static final int ALPHA = 115;

   private static final int BOX_RGB = 0x88CCFF;
   private static final Direction[] DIRECTIONS = Direction.values();

   record GhostBlock(BlockState state, int tint) {
   }

   interface Source {
      int minX();

      int minY();

      int minZ();

      int maxX();

      int maxY();

      int maxZ();

      @Nullable GhostBlock ghostAt(int x, int y, int z);

      long revision();
   }

   private final Long2ObjectOpenHashMap<Mesh> meshes = new Long2ObjectOpenHashMap<>();
   private @Nullable ClientLevel meshedLevel;
   private @Nullable BlockStateModelSet meshedModels;
   private long sourceRevision = Long.MIN_VALUE;
   private long frame;
   private int quads;

   private final Region region = new Region();
   private final QuadSink sink = new QuadSink();
   private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

   void draw(final Source source, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return;
      }
      BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
      if (level != this.meshedLevel || models != this.meshedModels || source.revision() != this.sourceRevision) {
         this.meshes.clear();
         this.quads = 0;
         this.meshedLevel = level;
         this.meshedModels = models;
         this.sourceRevision = source.revision();
      }

      this.frame++;
      double camX = camera.pos.x;
      double camY = camera.pos.y;
      double camZ = camera.pos.z;
      int cx = SectionPos.blockToSectionCoord(camX);
      int cy = SectionPos.blockToSectionCoord(camY);
      int cz = SectionPos.blockToSectionCoord(camZ);
      int range = 96;
      int minSX = Math.max(SectionPos.blockToSectionCoord(source.minX()), cx - (range >> 4) - 1);
      int minSY = Math.max(SectionPos.blockToSectionCoord(source.minY()), cy - (range >> 4) - 1);
      int minSZ = Math.max(SectionPos.blockToSectionCoord(source.minZ()), cz - (range >> 4) - 1);
      int maxSX = Math.min(SectionPos.blockToSectionCoord(source.maxX() - 1), cx + (range >> 4) + 1);
      int maxSY = Math.min(SectionPos.blockToSectionCoord(source.maxY() - 1), cy + (range >> 4) + 1);
      int maxSZ = Math.min(SectionPos.blockToSectionCoord(source.maxZ() - 1), cz + (range >> 4) + 1);
      if (minSX > maxSX || minSY > maxSY || minSZ > maxSZ) {
         return;
      }

      int meshed = 0;
      double rangeSquared = (double)range * range;
      int rings = Math.max(
         Math.max(Math.abs(cx - minSX), Math.abs(maxSX - cx)),
         Math.max(
            Math.max(Math.abs(cy - minSY), Math.abs(maxSY - cy)),
            Math.max(Math.abs(cz - minSZ), Math.abs(maxSZ - cz))
         )
      );

      for (int ring = 0; ring <= rings; ring++) {
         for (int sy = Math.max(minSY, cy - ring); sy <= Math.min(maxSY, cy + ring); sy++) {
            for (int sz = Math.max(minSZ, cz - ring); sz <= Math.min(maxSZ, cz + ring); sz++) {
               for (int sx = Math.max(minSX, cx - ring); sx <= Math.min(maxSX, cx + ring); sx++) {
                  if (Math.max(Math.abs(sx - cx), Math.max(Math.abs(sy - cy), Math.abs(sz - cz))) != ring) {
                     continue;
                  }
                  if (distanceSquared(sx, sy, sz, camX, camY, camZ) > rangeSquared) {
                     continue;
                  }

                  long key = SectionPos.asLong(sx, sy, sz);
                  Mesh mesh = this.meshes.get(key);
                  if (mesh == null && meshed < MESHES_PER_FRAME && this.quads < MAX_QUADS) {
                     mesh = this.mesh(level, source, sx, sy, sz, null);
                     this.meshes.put(key, mesh);
                     meshed++;
                  }
                  if (mesh == null) {
                     continue;
                  }

                  mesh.drawnAt = this.frame;
                  int ox = SectionPos.sectionToBlockCoord(sx);
                  int oy = SectionPos.sectionToBlockCoord(sy);
                  int oz = SectionPos.sectionToBlockCoord(sz);
                  if (mesh.count > 0) {
                     poseStack.pushPose();
                     poseStack.translate(ox - camX, oy - camY, oz - camZ);
                     collector.submitCustomGeometry(poseStack, RenderTypes.translucentMovingBlock(), mesh);
                     poseStack.popPose();
                  }
                  for (int i = 0; i < mesh.boxCount; i++) {
                     int at = mesh.boxes[i];
                     this.pos.set(ox + (at & 15), oy + (at >> 8), oz + ((at >> 4) & 15));
                     Gizmos.cuboid(this.pos, GizmoStyle.fill(ARGB.color(ALPHA / 2, mesh.boxColors[i])));
                  }
               }
            }
         }
      }

      if (this.frame % KEEP_FRAMES == 0) {
         this.evict();
      }
   }

   private static double distanceSquared(final int sx, final int sy, final int sz, final double x, final double y, final double z) {
      double dx = Math.max(0.0, Math.max((sx << 4) - x, x - ((sx << 4) + 16)));
      double dy = Math.max(0.0, Math.max((sy << 4) - y, y - ((sy << 4) + 16)));
      double dz = Math.max(0.0, Math.max((sz << 4) - z, z - ((sz << 4) + 16)));
      return dx * dx + dy * dy + dz * dz;
   }

   private void evict() {
      ObjectIterator<Long2ObjectMap.Entry<Mesh>> iterator = this.meshes.long2ObjectEntrySet().fastIterator();
      while (iterator.hasNext()) {
         Mesh mesh = iterator.next().getValue();
         if (this.frame - mesh.drawnAt > KEEP_FRAMES) {
            this.quads -= mesh.count;
            iterator.remove();
         }
      }
   }

   private Mesh mesh(final ClientLevel level, final Source source, final int sx, final int sy, final int sz, final @Nullable Mesh reuse) {
      Mesh mesh = reuse == null ? new Mesh() : reuse;
      this.quads -= mesh.count;
      mesh.count = 0;
      mesh.boxCount = 0;
      int ox = SectionPos.sectionToBlockCoord(sx);
      int oy = SectionPos.sectionToBlockCoord(sy);
      int oz = SectionPos.sectionToBlockCoord(sz);
      this.region.begin(level, source, ox, oy, oz);

      boolean any = false;
      for (int i = 0; i < 4096; i++) {
         int x = ox + (i & 15);
         int y = oy + (i >> 8);
         int z = oz + ((i >> 4) & 15);
         GhostBlock ghost = source.ghostAt(x, y, z);
         this.region.ghosts[i] = ghost;
         any |= ghost != null;
      }
      if (!any) {
         this.region.end();
         return mesh;
      }

      Minecraft minecraft = Minecraft.getInstance();
      BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();
      ModelBlockRenderer renderer = new ModelBlockRenderer(false, true, minecraft.getBlockColors());
      this.sink.mesh = mesh;
      for (int i = 0; i < 4096; i++) {
         GhostBlock ghost = this.region.ghosts[i];
         if (ghost == null) {
            continue;
         }
         BlockState state = ghost.state();
         int lx = i & 15;
         int ly = i >> 8;
         int lz = (i >> 4) & 15;
         int before = mesh.count;
         this.sink.tint = ghost.tint();
         this.sink.inflate = ghost.tint() != 0xFFFFFF;
         this.sink.centerX = lx + 0.5F;
         this.sink.centerY = ly + 0.5F;
         this.sink.centerZ = lz + 0.5F;
         if (state.getRenderShape() == RenderShape.MODEL) {
            this.pos.set(ox + lx, oy + ly, oz + lz);
            renderer.tesselateBlock(this.sink, lx, ly, lz, this.region, this.pos, state, models.get(state), state.getSeed(this.pos));
         }
         if (mesh.count == before && !this.fullyHidden(this.region, ox + lx, oy + ly, oz + lz)) {
            if (mesh.boxCount == mesh.boxes.length) {
               mesh.boxes = Arrays.copyOf(mesh.boxes, Math.max(16, mesh.boxes.length * 2));
               mesh.boxColors = Arrays.copyOf(mesh.boxColors, mesh.boxes.length);
            }
            mesh.boxes[mesh.boxCount] = ly << 8 | lz << 4 | lx;
            mesh.boxColors[mesh.boxCount] = ghost.tint();
            mesh.boxCount++;
         }
      }
      this.sink.mesh = null;
      this.sink.tint = 0xFFFFFF;
      this.sink.inflate = false;
      this.region.end();
      this.quads += mesh.count;
      return mesh;
   }

   private boolean fullyHidden(final Region region, final int x, final int y, final int z) {
      for (Direction direction : DIRECTIONS) {
         this.pos.set(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
         if (!region.getBlockState(this.pos).isSolidRender()) {
            return false;
         }
      }
      return true;
   }

   private static final class Mesh implements SubmitNodeCollector.CustomGeometryRenderer {
      long drawnAt;
      float[] positions = new float[0];
      float[] uvs = new float[0];
      int[] colors = new int[0];
      byte[] normals = new byte[0];
      int count;
      int[] boxes = new int[0];
      int[] boxColors = new int[0];
      int boxCount;

      private final Vector3f scratch = new Vector3f();
      private final Vector3f normal = new Vector3f();

      @Override
      public void render(final PoseStack.Pose pose, final VertexConsumer buffer) {
         Matrix4f matrix = pose.pose();
         for (int q = 0; q < this.count; q++) {
            pose.transformNormal(Direction.from3DDataValue(this.normals[q]).getUnitVec3f(), this.normal);
            for (int v = 0; v < 4; v++) {
               int p = q * 12 + v * 3;
               matrix.transformPosition(this.positions[p], this.positions[p + 1], this.positions[p + 2], this.scratch);
               int t = q * 8 + v * 2;
               buffer.addVertex(
                  this.scratch.x(),
                  this.scratch.y(),
                  this.scratch.z(),
                  ARGB.color(ALPHA, this.colors[q * 4 + v] & 0xFFFFFF),
                  this.uvs[t],
                  this.uvs[t + 1],
                  OverlayTexture.NO_OVERLAY,
                  LightCoordsUtil.FULL_BRIGHT,
                  this.normal.x(),
                  this.normal.y(),
                  this.normal.z()
               );
            }
         }
      }
   }

   private static int multiplyRgb(final int a, final int b) {
      int r = ((a >> 16) & 0xFF) * ((b >> 16) & 0xFF) / 255;
      int g = ((a >> 8) & 0xFF) * ((b >> 8) & 0xFF) / 255;
      int bl = (a & 0xFF) * (b & 0xFF) / 255;
      return r << 16 | g << 8 | bl;
   }

   private static final class QuadSink implements BlockQuadOutput {
      @Nullable Mesh mesh;
      int tint = 0xFFFFFF;
      boolean inflate;
      float centerX;
      float centerY;
      float centerZ;

      @Override
      public void put(final float x, final float y, final float z, final BakedQuad quad, final QuadInstance instance) {
         Mesh into = this.mesh;
         if (into == null) {
            return;
         }
         int q = into.count;
         if (q == into.normals.length) {
            int grown = Math.max(64, q * 2);
            into.positions = Arrays.copyOf(into.positions, grown * 12);
            into.uvs = Arrays.copyOf(into.uvs, grown * 8);
            into.colors = Arrays.copyOf(into.colors, grown * 4);
            into.normals = Arrays.copyOf(into.normals, grown);
         }
         for (int v = 0; v < 4; v++) {
            Vector3fc corner = quad.position(v);
            int p = q * 12 + v * 3;
            float px = corner.x() + x;
            float py = corner.y() + y;
            float pz = corner.z() + z;
            if (this.inflate) {
               px = this.centerX + (px - this.centerX) * 1.002F;
               py = this.centerY + (py - this.centerY) * 1.002F;
               pz = this.centerZ + (pz - this.centerZ) * 1.002F;
            }
            into.positions[p] = px;
            into.positions[p + 1] = py;
            into.positions[p + 2] = pz;
            long uv = quad.packedUV(v);
            into.uvs[q * 8 + v * 2] = UVPair.unpackU(uv);
            into.uvs[q * 8 + v * 2 + 1] = UVPair.unpackV(uv);
            into.colors[q * 4 + v] = multiplyRgb(instance.getColor(v), this.tint);
         }
         into.normals[q] = (byte)quad.direction().get3DDataValue();
         into.count = q + 1;
      }
   }

   private static final class Region implements BlockAndTintGetter {
      final GhostBlock[] ghosts = new GhostBlock[4096];
      private @Nullable ClientLevel level;
      private @Nullable Source source;
      private int ox;
      private int oy;
      private int oz;

      void begin(final ClientLevel level, final Source source, final int ox, final int oy, final int oz) {
         this.level = level;
         this.source = source;
         this.ox = ox;
         this.oy = oy;
         this.oz = oz;
      }

      void end() {
         this.level = null;
         this.source = null;
         Arrays.fill(this.ghosts, null);
      }

      private ClientLevel level() {
         ClientLevel current = this.level;
         if (current == null) {
            throw new IllegalStateException("Read outside a mesh");
         }
         return current;
      }

      @Override
      public BlockState getBlockState(final BlockPos at) {
         int lx = at.getX() - this.ox;
         int ly = at.getY() - this.oy;
         int lz = at.getZ() - this.oz;
         GhostBlock ghost;
         if ((lx | ly | lz) >= 0 && lx < 16 && ly < 16 && lz < 16) {
            ghost = this.ghosts[ly << 8 | lz << 4 | lx];
         } else {
            Source from = this.source;
            ghost = from == null ? null : from.ghostAt(at.getX(), at.getY(), at.getZ());
         }
         return ghost != null ? ghost.state() : this.level().getBlockState(at);
      }

      @Override
      public FluidState getFluidState(final BlockPos at) {
         return this.getBlockState(at).getFluidState();
      }

      @Override
      public @Nullable BlockEntity getBlockEntity(final BlockPos at) {
         return null;
      }

      @Override
      public CardinalLighting cardinalLighting() {
         return this.level().cardinalLighting();
      }

      @Override
      public int getBlockTint(final BlockPos at, final ColorResolver color) {
         return this.level().getBlockTint(at, color);
      }

      @Override
      public LevelLightEngine getLightEngine() {
         return this.level().getLightEngine();
      }

      @Override
      public int getHeight() {
         return this.level().getHeight();
      }

      @Override
      public int getMinY() {
         return this.level().getMinY();
      }
   }
}
