package net.minecraft.client.castle.schematics;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fStack;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client's Schematics mod: loads a build from a file, places it in the world, draws
 * each missing block's real model with a blue outline, verifies what is already there, and
 * keeps a material list.
 *
 * <p>Loading is done from the mod's right-click settings panel ("Upload schematic"),
 * so there is no in-game load key. The remaining controls are <b>K</b> place and
 * <b>X</b> unload, plus the layer keys; place and turn start unbound and every
 * action can be rebound from the same panel.
 */
public final class SchematicManager {

   public static final SchematicManager INSTANCE = new SchematicManager();

   private static final int KEY_PLACE = -1;
   private static final int KEY_TURN = -1;
   private static final int KEY_UNLOAD = 88;
   private static final int KEY_LAYER_UP = 266;
   private static final int KEY_LAYER_DOWN = 267;

   private static final int VERIFY_BUDGET = 8192;
   private static final int MAX_GHOSTS = 65536;
   private static final int GHOST_SCAN_BUDGET = 524288;
   private static final long GHOST_REBUILD_MS = 600L;
   private static final long PREVIEW_REBUILD_MIN_MS = 1000L;
   private static final long MATERIAL_REBUILD_MS = 1000L;

   private @Nullable Schematic schematic;
   private @Nullable SchematicPlacement placement;
   private int range = 96;

   private boolean lastPlace;
   private boolean lastTurn;
   private boolean lastUnload;
   private boolean lastLayerUp;
   private boolean lastLayerDown;

   private int verifyCursor;
   private int passCorrect;
   private int passMissing;
   private int passWrongBlock;
   private int passWrongState;
   private int passExtra;
   private int[] passCorrectByPalette = new int[0];
   private int[] correctByPalette = new int[0];
   private boolean passComplete;
   private int correct;
   private int missing;
   private int wrongBlock;
   private int wrongState;
   private int extra;

   private final long[] ghostPositions = new long[MAX_GHOSTS];
   private final byte[] ghostKinds = new byte[MAX_GHOSTS];
   private final int[] ghostPalette = new int[MAX_GHOSTS];
   private int ghostCount;
   private long ghostBuiltAt;

   private final List<GhostQuad> previewSolid = new ArrayList<>();
   private final List<GhostQuad> previewCutout = new ArrayList<>();
   private final List<GhostQuad> previewTranslucent = new ArrayList<>();
   private long previewSignature;
   private long lastPreviewRebuildAt;
   private boolean previewNeedsRebuild;
   private final StagedVertexBuffer ghostBuffer = new StagedVertexBuffer(() -> "Castle Schematic Ghosts", 4194304);
   private StagedVertexBuffer.@Nullable ExecuteInfo ghostSolidInfo;
   private StagedVertexBuffer.@Nullable ExecuteInfo ghostCutoutInfo;
   private StagedVertexBuffer.@Nullable ExecuteInfo ghostTranslucentInfo;
   private final StagedVertexBuffer outlineBuffer = new StagedVertexBuffer(() -> "Castle Schematic Outlines", 1048576);
   private StagedVertexBuffer.@Nullable ExecuteInfo outlineInfo;

   private List<MaterialLine> materialCache = Collections.emptyList();
   private long materialBuiltAt;

   private String status = "";
   private long statusUntil;
   private String lastPublishedStatus;
   private long lastPublishedAt;

   private SchematicManager() {
   }

   public boolean isLoaded() {
      return this.schematic != null && this.placement != null;
   }

   public @Nullable String name() {
      return this.schematic == null ? null : this.schematic.name();
   }

   public @Nullable String format() {
      return this.schematic == null ? null : this.schematic.format();
   }

   public @Nullable String author() {
      return this.schematic == null || this.schematic.author().isEmpty() ? null : this.schematic.author();
   }

   public int sizeX() {
      return this.placement == null ? 0 : this.placement.sizeX();
   }

   public int sizeY() {
      return this.placement == null ? 0 : this.placement.sizeY();
   }

   public int sizeZ() {
      return this.placement == null ? 0 : this.placement.sizeZ();
   }

   public int originX() {
      return this.placement == null ? 0 : this.placement.originX();
   }

   public int originY() {
      return this.placement == null ? 0 : this.placement.originY();
   }

   public int originZ() {
      return this.placement == null ? 0 : this.placement.originZ();
   }

   public @Nullable String dimensionName() {
      return this.placement == null ? null : this.placement.dimension().identifier().toString();
   }

   public boolean isInCurrentDimension(final Minecraft minecraft) {
      return this.placement != null && minecraft.level != null && this.placement.dimension().equals(minecraft.level.dimension());
   }

   public int total() {
      return this.schematic == null ? 0 : this.schematic.total();
   }

   public int correct() {
      return this.correct;
   }

   public int missing() {
      return this.missing;
   }

   public int wrong() {
      return this.wrongBlock + this.wrongState;
   }

   public int wrongBlock() {
      return this.wrongBlock;
   }

   public int wrongState() {
      return this.wrongState;
   }

   public int extra() {
      return this.extra;
   }

   public boolean passComplete() {
      return this.passComplete;
   }

   public float progress() {
      int total = this.total();
      return total <= 0 ? 1.0F : Math.min(1.0F, (float)this.correct / total);
   }

   public int range() {
      return this.range;
   }

   public @Nullable String status() {
      return Util.getMillis() < this.statusUntil ? this.status : null;
   }

   public List<MaterialLine> materials(final @Nullable Player player) {
      long now = Util.getMillis();
      if (now - this.materialBuiltAt < MATERIAL_REBUILD_MS) {
         return this.materialCache;
      }
      this.materialBuiltAt = now;

      if (this.schematic == null) {
         this.materialCache = Collections.emptyList();
         return this.materialCache;
      }

      Map<Item, Double> totals = new HashMap<>();
      Map<Item, Double> placed = new HashMap<>();
      List<BlockState> palette = this.schematic.palette();

      for (int i = 1; i < palette.size(); i++) {
         BlockState state = palette.get(i);
         if (state == null || state.isAir()) {
            continue;
         }

         Block block = state.getBlock();
         Item item = block.asItem();
         if (item == Items.AIR) {
            continue;
         }

         double weight = block instanceof DoorBlock || block instanceof BedBlock || block instanceof DoublePlantBlock ? 0.5 : 1.0;
         add(totals, item, this.schematic.count(i) * weight);
         if (i < this.correctByPalette.length) {
            add(placed, item, this.correctByPalette[i] * weight);
         }
      }

      List<MaterialLine> lines = new ArrayList<>();
      for (Map.Entry<Item, Double> entry : totals.entrySet()) {
         double stillNeeded = entry.getValue() - placed.getOrDefault(entry.getKey(), 0.0);
         int needed = (int)Math.ceil(stillNeeded - 0.0001);
         if (needed <= 0) {
            continue;
         }

         int carried = countItem(player, entry.getKey());
         lines.add(new MaterialLine(new ItemStack(entry.getKey()).getHoverName().getString(), needed, carried >= needed));
      }

      lines.sort((a, b) -> Integer.compare(b.needed(), a.needed()));
      this.materialCache = lines.size() > 6 ? new ArrayList<>(lines.subList(0, 6)) : lines;
      return this.materialCache;
   }

   private static void add(final Map<Item, Double> map, final Item item, final double amount) {
      Double old = map.get(item);
      map.put(item, (old == null ? 0.0 : old) + amount);
   }

   private static int countItem(final @Nullable Player player, final Item item) {
      if (player == null) {
         return 0;
      }

      Inventory inventory = player.getInventory();
      int count = 0;
      for (int i = 0; i < inventory.getContainerSize(); i++) {
         ItemStack stack = inventory.getItem(i);
         if (stack.getItem() == item) {
            count += stack.getCount();
         }
      }
      return count;
   }

   public void tick(final Minecraft minecraft) {
      this.handleSettingsActions(minecraft);
      this.pollUpload(minecraft);
      this.publishStatus();

      if (!CastleClientBridge.isSchematicsEnabled()) {
         this.captureKeys(minecraft);
         return;
      }

      if (minecraft.gui.screen() != null) {
         this.captureKeys(minecraft);
         return;
      }

      boolean place = key(minecraft, "schematics.place", KEY_PLACE);
      boolean turn = key(minecraft, "schematics.turn", KEY_TURN);
      boolean unload = key(minecraft, "schematics.unload", KEY_UNLOAD);
      boolean layerUp = key(minecraft, "schematics.layerUp", KEY_LAYER_UP);
      boolean layerDown = key(minecraft, "schematics.layerDown", KEY_LAYER_DOWN);

      if (place && !this.lastPlace) {
         this.placeHere(minecraft);
      }
      if (turn && !this.lastTurn) {
         this.turn(minecraft);
      }
      if (unload && !this.lastUnload) {
         this.unload(minecraft);
      }
      if (layerUp && !this.lastLayerUp) {
         CastleClientBridge.adjustCastleSchematicLayerY(1);
      }
      if (layerDown && !this.lastLayerDown) {
         CastleClientBridge.adjustCastleSchematicLayerY(-1);
      }

      this.lastPlace = place;
      this.lastTurn = turn;
      this.lastUnload = unload;
      this.lastLayerUp = layerUp;
      this.lastLayerDown = layerDown;

      if (this.schematic != null && this.placement != null && minecraft.level != null) {
         if (this.placement.dimension().equals(minecraft.level.dimension())) {
            this.verifyTick(minecraft);
            this.ghostTick(minecraft);
         }
      }
   }

   private void handleSettingsActions(final Minecraft minecraft) {
      String action;
      while ((action = CastleClientBridge.takeCastleSchematicAction()) != null && !action.isEmpty()) {
         switch (action) {
            case "place":
               this.placeHere(minecraft);
               break;
            case "unload":
               this.unload(minecraft);
               break;
            default:
               break;
         }
      }
   }

   private void pollUpload(final Minecraft minecraft) {
      String upload = CastleClientBridge.takeCastleSchematicUpload();
      if (upload == null || upload.isEmpty()) {
         return;
      }

      int tab = upload.indexOf('\t');
      if (tab <= 0) {
         this.setStatus("Could not read the uploaded file");
         return;
      }

      String fileName = upload.substring(0, tab);
      try {
         byte[] data = Base64.getDecoder().decode(upload.substring(tab + 1));
         this.load(minecraft, fileName, data);
      } catch (SchematicException exception) {
         this.setStatus("Could not load: " + exception.getMessage());
      } catch (IllegalArgumentException exception) {
         this.setStatus("Could not decode the uploaded file");
      } catch (RuntimeException exception) {
         this.setStatus("Could not load: " + exception.getClass().getSimpleName());
      }
   }

   /**
    * Sends the loaded schematic's file, size, origin, dimension and progress to
    * the web settings panel. The panel polls the frame loop, so this is cheap.
    */
   private void publishStatus() {
      long now = Util.getMillis();
      if (now - this.lastPublishedAt < 250L) {
         return;
      }
      this.lastPublishedAt = now;

      String current = this.status();
      StringBuilder builder = new StringBuilder();
      builder.append(this.isLoaded() ? '1' : '0')
         .append('\t').append(encodeField(this.name()))
         .append('\t').append(encodeField(this.format()))
         .append('\t').append(this.sizeX())
         .append('\t').append(this.sizeY())
         .append('\t').append(this.sizeZ())
         .append('\t').append(this.originX())
         .append('\t').append(this.originY())
         .append('\t').append(this.originZ())
         .append('\t').append(encodeField(this.dimensionName()))
         .append('\t').append(this.correct())
         .append('\t').append(this.total())
         .append('\t').append(this.missing())
         .append('\t').append(this.wrong())
         .append('\t').append(encodeField(current == null ? "" : current));

      String data = builder.toString();
      if (!data.equals(this.lastPublishedStatus)) {
         this.lastPublishedStatus = data;
         CastleClientBridge.setCastleSchematicStatus(data);
      }
   }

   private static String encodeField(final @Nullable String value) {
      if (value == null) {
         return "";
      }
      return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
   }

   private void captureKeys(final Minecraft minecraft) {
      this.lastPlace = key(minecraft, "schematics.place", KEY_PLACE);
      this.lastTurn = key(minecraft, "schematics.turn", KEY_TURN);
      this.lastUnload = key(minecraft, "schematics.unload", KEY_UNLOAD);
      this.lastLayerUp = key(minecraft, "schematics.layerUp", KEY_LAYER_UP);
      this.lastLayerDown = key(minecraft, "schematics.layerDown", KEY_LAYER_DOWN);
   }

   private static boolean key(final Minecraft minecraft, final String action, final int fallback) {
      int code = CastleClientBridge.getCastleKeybind(action, fallback);
      return code > 0 && InputConstants.isKeyDown(minecraft.getWindow(), code);
   }

   private void load(final Minecraft minecraft, final String fileName, final byte[] fileData) throws SchematicException {
      if (minecraft.level == null || minecraft.player == null) {
         throw new SchematicException("join a world first");
      }

      HolderLookup<Block> lookup = minecraft.level.holderLookup(Registries.BLOCK);
      Schematic loaded = SchematicReader.read(fileName, fileData, lookup, minecraft.getFixerUpper());
      this.schematic = loaded;
      this.placement = new SchematicPlacement(
         loaded, minecraft.level.dimension(), minecraft.player.getBlockX(), minecraft.player.getBlockY(), minecraft.player.getBlockZ()
      );
      this.resetVerifier();
      this.ghostCount = 0;
      this.clearPreviewGeometry();
      this.ghostBuiltAt = 0L;
      this.materialBuiltAt = 0L;
      this.setStatus(
         "Loaded " + loaded.name() + " (" + loaded.sizeX() + "x" + loaded.sizeY() + "x" + loaded.sizeZ() + ", " + loaded.total() + " blocks)"
      );
   }

   private void placeHere(final Minecraft minecraft) {
      if (this.placement == null || minecraft.player == null) {
         return;
      }

      this.placement.moveTo(minecraft.player.getBlockX(), minecraft.player.getBlockY(), minecraft.player.getBlockZ());
      if (minecraft.level != null) {
         this.placement.setDimension(minecraft.level.dimension());
      }
      this.resetVerifier();
      this.ghostBuiltAt = 0L;
      this.setStatus("Moved the schematic to you");
   }

   private void turn(final Minecraft minecraft) {
      if (this.placement == null) {
         return;
      }

      this.placement.turn(1);
      this.resetVerifier();
      this.ghostBuiltAt = 0L;
      this.setStatus("Turned 90 degrees");
   }

   private void unload(final Minecraft minecraft) {
      if (this.schematic == null) {
         return;
      }

      this.schematic = null;
      this.placement = null;
      this.ghostCount = 0;
      this.clearPreviewGeometry();
      this.materialCache = Collections.emptyList();
      this.materialBuiltAt = 0L;
      this.resetVerifier();
      this.setStatus("Schematic unloaded");
   }

   private void setStatus(final String text) {
      this.status = text;
      this.statusUntil = Util.getMillis() + 4000L;
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.gui != null && minecraft.gui.hud != null) {
         minecraft.gui.hud.setOverlayMessage(Component.literal("Schematic: " + text), false);
      }
   }

   private void resetVerifier() {
      this.verifyCursor = 0;
      this.passCorrect = 0;
      this.passMissing = 0;
      this.passWrongBlock = 0;
      this.passWrongState = 0;
      this.passExtra = 0;
      this.correct = 0;
      this.missing = 0;
      this.wrongBlock = 0;
      this.wrongState = 0;
      this.extra = 0;
      this.passComplete = false;
      int paletteSize = this.schematic == null ? 0 : this.schematic.paletteSize();
      this.passCorrectByPalette = new int[paletteSize];
      this.correctByPalette = new int[paletteSize];
   }

   private void verifyTick(final Minecraft minecraft) {
      if (this.schematic == null || this.placement == null || minecraft.level == null) {
         return;
      }

      int sizeX = this.schematic.sizeX();
      int sizeY = this.schematic.sizeY();
      int sizeZ = this.schematic.sizeZ();
      int volume = this.schematic.volume();
      int budget = VERIFY_BUDGET;

      while (budget-- > 0 && this.verifyCursor < volume) {
         int index = this.verifyCursor++;
         int x = index % sizeX;
         int z = index / sizeX % sizeZ;
         int y = index / (sizeX * sizeZ);
         int paletteIndex = this.schematic.paletteIndexAt(x, y, z);
         if (paletteIndex == 0) {
            continue;
         }

         BlockState expected = this.schematic.palette().get(paletteIndex);
         BlockPos pos = this.placement.worldPos(x, y, z);
         if (!minecraft.level.isLoaded(pos)) {
            continue;
         }

         BlockState actual = minecraft.level.getBlockState(pos);
         if (expected.isAir()) {
            if (!actual.isAir()) {
               this.passExtra++;
            }
            continue;
         }

         if (actual == expected) {
            this.passCorrect++;
            this.passCorrectByPalette[paletteIndex]++;
         } else if (actual.isAir()) {
            this.passMissing++;
         } else if (actual.getBlock() != expected.getBlock()) {
            this.passWrongBlock++;
         } else {
            this.passWrongState++;
         }
      }

      if (this.verifyCursor >= volume) {
         this.verifyCursor = 0;
         this.correct = this.passCorrect;
         this.missing = this.passMissing;
         this.wrongBlock = this.passWrongBlock;
         this.wrongState = this.passWrongState;
         this.extra = this.passExtra;
         System.arraycopy(this.passCorrectByPalette, 0, this.correctByPalette, 0, this.passCorrectByPalette.length);
         Arrays.fill(this.passCorrectByPalette, 0);
         this.passCorrect = 0;
         this.passMissing = 0;
         this.passWrongBlock = 0;
         this.passWrongState = 0;
         this.passExtra = 0;
         this.passComplete = true;
         this.materialBuiltAt = 0L;
      }
   }

   private void ghostTick(final Minecraft minecraft) {
      if (this.schematic == null || this.placement == null || minecraft.level == null || minecraft.player == null) {
         this.ghostCount = 0;
         this.clearPreviewGeometry();
         return;
      }

      long now = Util.getMillis();
      if (now - this.ghostBuiltAt < GHOST_REBUILD_MS) {
         return;
      }
      this.ghostBuiltAt = now;
      this.ghostCount = 0;

      boolean singleLayer = CastleClientBridge.isCastleSchematicSingleLayer();
      int layerY = CastleClientBridge.getCastleSchematicLayerY();

      int localPlayerX = minecraft.player.getBlockX() - this.placement.originX();
      int localPlayerY = minecraft.player.getBlockY() - this.placement.originY();
      int localPlayerZ = minecraft.player.getBlockZ() - this.placement.originZ();
      int sectionRadius = (this.range >> 4) + 1;
      int playerSectionX = localPlayerX >> 4;
      int playerSectionY = localPlayerY >> 4;
      int playerSectionZ = localPlayerZ >> 4;
      int sectionsX = this.schematic.sectionsX();
      int sectionsY = this.schematic.sectionsY();
      int sectionsZ = this.schematic.sectionsZ();

      List<Integer> sections = new ArrayList<>();
      for (int sy = Math.max(0, playerSectionY - sectionRadius); sy <= Math.min(sectionsY - 1, playerSectionY + sectionRadius); sy++) {
         for (int sz = Math.max(0, playerSectionZ - sectionRadius); sz <= Math.min(sectionsZ - 1, playerSectionZ + sectionRadius); sz++) {
            for (int sx = Math.max(0, playerSectionX - sectionRadius); sx <= Math.min(sectionsX - 1, playerSectionX + sectionRadius); sx++) {
               int sectionIndex = (sy * sectionsZ + sz) * sectionsX + sx;
               if (this.schematic.sectionCount(sectionIndex) > 0) {
                  sections.add(sectionIndex);
               }
            }
         }
      }

      sections.sort((a, b) -> Integer.compare(sectionDistanceSq(a, sectionsX, sectionsZ, localPlayerX, localPlayerY, localPlayerZ),
         sectionDistanceSq(b, sectionsX, sectionsZ, localPlayerX, localPlayerY, localPlayerZ)));

      int sizeX = this.schematic.sizeX();
      int sizeY = this.schematic.sizeY();
      int sizeZ = this.schematic.sizeZ();
      int rangeSq = this.range * this.range;
      int scanned = 0;

      for (int sectionIndex : sections) {
         if (this.ghostCount >= MAX_GHOSTS || scanned >= GHOST_SCAN_BUDGET) {
            break;
         }

         int sy = sectionIndex / (sectionsX * sectionsZ);
         int remainder = sectionIndex % (sectionsX * sectionsZ);
         int sz = remainder / sectionsX;
         int sx = remainder % sectionsX;

         for (int ly = 0; ly < 16; ly++) {
            int y = (sy << 4) + ly;
            if (y >= sizeY) {
               break;
            }
            for (int lz = 0; lz < 16; lz++) {
               int z = (sz << 4) + lz;
               if (z >= sizeZ) {
                  break;
               }
               for (int lx = 0; lx < 16; lx++) {
                  int x = (sx << 4) + lx;
                  if (x >= sizeX) {
                     break;
                  }
                  int paletteIndex = this.schematic.paletteIndexAt(x, y, z);
                  if (paletteIndex == 0) {
                     continue;
                  }

                  int worldX = this.placement.worldX(x, z);
                  int worldY = this.placement.worldY(y);
                  int worldZ = this.placement.worldZ(x, z);
                  if (singleLayer && worldY != layerY) {
                     continue;
                  }
                  int dx = worldX - minecraft.player.getBlockX();
                  int dy = worldY - minecraft.player.getBlockY();
                  int dz = worldZ - minecraft.player.getBlockZ();
                  if (dx * dx + dy * dy + dz * dz > rangeSq) {
                     continue;
                  }

                  scanned++;
                  BlockPos pos = new BlockPos(worldX, worldY, worldZ);
                  if (!minecraft.level.isLoaded(pos)) {
                     continue;
                  }

                  BlockState expected = this.schematic.palette().get(paletteIndex);
                  BlockState actual = minecraft.level.getBlockState(pos);
                  if (expected.isAir()) {
                     if (!actual.isAir()) {
                        this.addGhost(pos, 4, 0);
                     }
                  } else if (actual == expected) {
                     // Correct: nothing to draw.
                  } else if (actual.isAir()) {
                     this.addGhost(pos, 1, paletteIndex);
                  } else if (actual.getBlock() != expected.getBlock()) {
                     this.addGhost(pos, 2, 0);
                  } else {
                     this.addGhost(pos, 3, 0);
                  }

                  if (this.ghostCount >= MAX_GHOSTS || scanned >= GHOST_SCAN_BUDGET) {
                     break;
                  }
               }
               if (this.ghostCount >= MAX_GHOSTS || scanned >= GHOST_SCAN_BUDGET) {
                  break;
               }
            }
            if (this.ghostCount >= MAX_GHOSTS || scanned >= GHOST_SCAN_BUDGET) {
               break;
            }
         }
      }

      this.rebuildPreviewGeometryIfNeeded(minecraft);
   }

   private void clearPreviewGeometry() {
      this.previewSolid.clear();
      this.previewCutout.clear();
      this.previewTranslucent.clear();
      this.previewSignature = 0L;
      this.lastPreviewRebuildAt = 0L;
      this.previewNeedsRebuild = false;
      this.clearBlockBuffer();
      this.clearOutlineBuffer();
   }

   private void clearOutlineBuffer() {
      if (this.outlineInfo != null) {
         this.outlineInfo = null;
         this.outlineBuffer.endFrame();
      }
   }

   /**
    * Tessellates the wanted blocks only when the ghost set changes, not every
    * frame. The cached quads are then emitted in one batch per render layer.
    */
   private void rebuildPreviewGeometryIfNeeded(final Minecraft minecraft) {
      if (this.schematic == null || this.placement == null || !(minecraft.level instanceof ClientLevel level)) {
         this.clearPreviewGeometry();
         return;
      }

      long sum = 0L;
      long xor = 0L;
      for (int i = 0; i < this.ghostCount; i++) {
         long h = this.ghostPositions[i];
         h = (h ^ this.ghostKinds[i]) * 1099511628211L;
         h = (h ^ this.ghostPalette[i]) * 1099511628211L;
         sum += h;
         xor ^= h;
      }
      long signature = 1469598103934665603L;
      signature = (signature ^ this.ghostCount) * 1099511628211L;
      signature = (signature ^ sum) * 1099511628211L;
      signature = (signature ^ xor) * 1099511628211L;
      signature = (signature ^ System.identityHashCode(this.schematic)) * 1099511628211L;
      signature = (signature ^ this.placement.originX()) * 1099511628211L;
      signature = (signature ^ this.placement.originY()) * 1099511628211L;
      signature = (signature ^ this.placement.originZ()) * 1099511628211L;
      signature = (signature ^ this.placement.turns()) * 1099511628211L;
      signature = (signature ^ this.placement.mirror()) * 1099511628211L;

      if (signature == this.previewSignature) {
         return;
      }
      long now = Util.getMillis();
      if (now - this.lastPreviewRebuildAt < PREVIEW_REBUILD_MIN_MS) {
         return;
      }
      this.previewSignature = signature;
      this.lastPreviewRebuildAt = now;
      this.previewNeedsRebuild = true;
   }

   private void rebuildPreviewGeometry(final ClientLevel level, final Minecraft minecraft) {
      this.previewSolid.clear();
      this.previewCutout.clear();
      this.previewTranslucent.clear();
      if (this.ghostCount == 0 || this.schematic == null || this.placement == null) {
         this.clearOutlineBuffer();
         return;
      }

      ModelBlockRenderer renderer = new ModelBlockRenderer(
         minecraft.options.ambientOcclusion().get(), false, minecraft.getBlockColors()
      );
      GhostBlockRenderState state = new GhostBlockRenderState(this.schematic, this.placement);
      state.cardinalLighting = level.cardinalLighting();
      state.lightEngine = level.getLightEngine();
      BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();

      for (int i = 0; i < this.ghostCount; i++) {
         if (this.ghostKinds[i] != 1) {
            continue;
         }
         BlockState wanted = this.schematic.palette().get(this.ghostPalette[i]);
         if (wanted == null || wanted.isAir() || wanted.getRenderShape() != RenderShape.MODEL) {
            continue;
         }
         BlockPos pos = BlockPos.of(this.ghostPositions[i]);
         state.randomSeedPos = pos;
         state.blockPos = pos;
         state.blockState = wanted;
         state.biome = level.getBiome(pos);
         BlockStateModel model = models.get(wanted);

         renderer.tesselateBlock(
            (x, y, z, quad, instance) -> {
               ChunkSectionLayer layer = quad.materialInfo().layer();
               List<GhostQuad> target = layer == ChunkSectionLayer.SOLID
                  ? this.previewSolid
                  : (layer == ChunkSectionLayer.CUTOUT ? this.previewCutout : this.previewTranslucent);
               target.add(new GhostQuad(quad, pos.getX() + x, pos.getY() + y, pos.getZ() + z));
            },
            0.0F,
            0.0F,
            0.0F,
            state,
            pos,
            wanted,
            model,
            wanted.getSeed(pos)
         );
      }

      this.rebuildOutlineBuffer();
   }

   private void rebuildOutlineBuffer() {
      this.clearOutlineBuffer();
      if (this.ghostCount == 0) {
         return;
      }

      StagedVertexBuffer.Draw draw = this.outlineBuffer.appendDraw(DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH, PrimitiveTopology.LINES);
      VertexConsumer buffer = this.outlineBuffer.getVertexBuilder(draw);
      PoseStack poseStack = new PoseStack();
      for (int i = 0; i < this.ghostCount; i++) {
         BlockPos pos = BlockPos.of(this.ghostPositions[i]);
         emitCubeOutline(buffer, poseStack, pos, outlineColor(this.ghostKinds[i]));
      }
      this.outlineBuffer.upload();
      this.outlineInfo = this.outlineBuffer.getExecuteInfo(draw);
   }

   private static int outlineColor(final int kind) {
      switch (kind) {
         case 2:
            return 0xC0FF3333;
         case 3:
            return 0xC0FFAA00;
         case 4:
            return 0xC0FF55FF;
         default:
            return 0xC055AAFF;
      }
   }

   private static void emitCubeOutline(final VertexConsumer buffer, final PoseStack poseStack, final BlockPos pos, final int color) {
      float minX = pos.getX() - 0.002F;
      float minY = pos.getY() - 0.002F;
      float minZ = pos.getZ() - 0.002F;
      float maxX = pos.getX() + 1.002F;
      float maxY = pos.getY() + 1.002F;
      float maxZ = pos.getZ() + 1.002F;
      line(buffer, poseStack, minX, minY, minZ, maxX, minY, minZ, color);
      line(buffer, poseStack, minX, minY, minZ, minX, minY, maxZ, color);
      line(buffer, poseStack, maxX, minY, minZ, maxX, minY, maxZ, color);
      line(buffer, poseStack, minX, minY, maxZ, maxX, minY, maxZ, color);
      line(buffer, poseStack, minX, maxY, minZ, maxX, maxY, minZ, color);
      line(buffer, poseStack, minX, maxY, minZ, minX, maxY, maxZ, color);
      line(buffer, poseStack, maxX, maxY, minZ, maxX, maxY, maxZ, color);
      line(buffer, poseStack, minX, maxY, maxZ, maxX, maxY, maxZ, color);
      line(buffer, poseStack, minX, minY, minZ, minX, maxY, minZ, color);
      line(buffer, poseStack, maxX, minY, minZ, maxX, maxY, minZ, color);
      line(buffer, poseStack, minX, minY, maxZ, minX, maxY, maxZ, color);
      line(buffer, poseStack, maxX, minY, maxZ, maxX, maxY, maxZ, color);
   }

   private static void line(
      final VertexConsumer buffer,
      final PoseStack poseStack,
      final float x0,
      final float y0,
      final float z0,
      final float x1,
      final float y1,
      final float z1,
      final int color
   ) {
      float nx = x1 - x0;
      float ny = y1 - y0;
      float nz = z1 - z0;
      buffer.addVertex(poseStack.last(), x0, y0, z0).setNormal(poseStack.last(), nx, ny, nz).setColor(color).setLineWidth(1.0F);
      buffer.addVertex(poseStack.last(), x1, y1, z1).setNormal(poseStack.last(), nx, ny, nz).setColor(color).setLineWidth(1.0F);
   }



   private void uploadPreviewBuffer() {
      this.ghostSolidInfo = null;
      this.ghostCutoutInfo = null;
      this.ghostTranslucentInfo = null;
      this.ghostBuffer.endFrame();

      StagedVertexBuffer.Draw solid = this.appendPreviewDraw(RenderTypes.solidMovingBlock(), this.previewSolid);
      StagedVertexBuffer.Draw cutout = this.appendPreviewDraw(RenderTypes.cutoutMovingBlock(), this.previewCutout);
      StagedVertexBuffer.Draw translucent = this.appendPreviewDraw(RenderTypes.translucentMovingBlock(), this.previewTranslucent);
      this.ghostBuffer.upload();
      this.ghostSolidInfo = solid == null ? null : this.ghostBuffer.getExecuteInfo(solid);
      this.ghostCutoutInfo = cutout == null ? null : this.ghostBuffer.getExecuteInfo(cutout);
      this.ghostTranslucentInfo = translucent == null ? null : this.ghostBuffer.getExecuteInfo(translucent);
   }

   private StagedVertexBuffer.@Nullable Draw appendPreviewDraw(final RenderType renderType, final List<GhostQuad> quads) {
      if (quads.isEmpty()) {
         return null;
      }

      StagedVertexBuffer.Draw draw = this.ghostBuffer.appendDraw(DefaultVertexFormat.BLOCK, PrimitiveTopology.QUADS);
      VertexConsumer buffer = this.ghostBuffer.getVertexBuilder(draw);
      PoseStack poseStack = new PoseStack();
      for (GhostQuad ghost : quads) {
         poseStack.pushPose();
         poseStack.translate(ghost.x, ghost.y, ghost.z);
         for (int vertex = 0; vertex < 4; vertex++) {
            Vector3fc position = ghost.quad.position(vertex);
            long packedUv = ghost.quad.packedUV(vertex);
            buffer.addVertex(poseStack.last(), position.x(), position.y(), position.z())
               .setColor(0xFFFFFFFF)
               .setUv(UVPair.unpackU(packedUv), UVPair.unpackV(packedUv))
               .setLight(LightCoordsUtil.FULL_BRIGHT);
         }
         poseStack.popPose();
      }
      return draw;
   }

   private void clearBlockBuffer() {
      this.ghostSolidInfo = null;
      this.ghostCutoutInfo = null;
      this.ghostTranslucentInfo = null;
      this.ghostBuffer.endFrame();
   }

   private static int sectionDistanceSq(
      final int sectionIndex, final int sectionsX, final int sectionsZ, final int x, final int y, final int z
   ) {
      int sy = sectionIndex / (sectionsX * sectionsZ);
      int remainder = sectionIndex % (sectionsX * sectionsZ);
      int sz = remainder / sectionsX;
      int sx = remainder % sectionsX;
      int dx = (sx << 4) + 8 - x;
      int dy = (sy << 4) + 8 - y;
      int dz = (sz << 4) + 8 - z;
      return dx * dx + dy * dy + dz * dz;
   }

   private void addGhost(final BlockPos pos, final int kind, final int paletteIndex) {
      if (this.ghostCount >= MAX_GHOSTS) {
         return;
      }
      this.ghostPositions[this.ghostCount] = pos.asLong();
      this.ghostKinds[this.ghostCount] = (byte)kind;
      this.ghostPalette[this.ghostCount] = paletteIndex;
      this.ghostCount++;
   }

   /**
    * Called from the level renderer while the submit/gizmo collectors are open.
    * Missing blocks are drawn as their real model plus a blue outline; wrong
    * blocks keep the world's own model and only receive a coloured outline with
    * a light shade. Correct blocks and correct air get no overlay at all.
    */
   public void render(final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector, final LevelRenderState levelRenderState) {
      if (!CastleClientBridge.isSchematicsEnabled() || this.schematic == null || this.placement == null) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      if (level == null || !this.placement.dimension().equals(level.dimension())) {
         return;
      }

      if (this.previewNeedsRebuild) {
         this.previewNeedsRebuild = false;
         this.rebuildPreviewGeometry(level, minecraft);
         this.uploadPreviewBuffer();
      }

      AABB box = new AABB(
         this.placement.originX(),
         this.placement.originY(),
         this.placement.originZ(),
         this.placement.originX() + this.placement.sizeX(),
         this.placement.originY() + this.placement.sizeY(),
         this.placement.originZ() + this.placement.sizeZ()
      );
      Gizmos.cuboid(box, GizmoStyle.stroke(0xC055AAFF, 1.5F));
   }

   private boolean isRenderable() {
      Minecraft minecraft = Minecraft.getInstance();
      return CastleClientBridge.isSchematicsEnabled()
         && this.schematic != null
         && this.placement != null
         && minecraft.level != null
         && this.placement.dimension().equals(minecraft.level.dimension());
   }

   /** Drawn after opaque terrain. */
   public void renderBufferedSolid(final Vec3 camera) {
      if (!this.isRenderable()) {
         return;
      }
      drawBuffered(this.ghostSolidInfo, RenderPipelines.SOLID_BLOCK, camera);
      drawBuffered(this.ghostCutoutInfo, RenderPipelines.CUTOUT_BLOCK, camera);
   }

   /** Drawn after translucent terrain. */
   public void renderBufferedTranslucent(final Vec3 camera) {
      if (!this.isRenderable()) {
         return;
      }
      drawBuffered(this.ghostTranslucentInfo, RenderPipelines.TRANSLUCENT_BLOCK, camera);
   }

   private static void drawBuffered(
      final StagedVertexBuffer.@Nullable ExecuteInfo info,
      final RenderPipeline pipeline,
      final Vec3 camera
   ) {
      if (info == null) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      RenderTarget target = minecraft.gameRenderer.mainRenderTarget();
      Matrix4fStack stack = RenderSystem.getModelViewStack();
      stack.pushMatrix();
      GpuBufferSlice transforms;
      try {
         stack.translate((float)-camera.x, (float)-camera.y, (float)-camera.z);
         transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
      } finally {
         stack.popMatrix();
      }

      TextureManager textureManager = minecraft.getTextureManager();
      AbstractTexture blocks = textureManager.getTexture(TextureAtlas.LOCATION_BLOCKS);
      try (RenderPass pass = RenderSystem.getDevice()
            .createCommandEncoder()
            .createRenderPass(
               () -> "Castle schematic ghosts",
               target.getColorTextureView(),
               Optional.empty(),
               target.getDepthTextureView(),
               OptionalDouble.empty()
            )) {
         pass.setPipeline(pipeline);
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("DynamicTransforms", transforms);
         pass.setVertexBuffer(0, info.vertexBuffer().slice());
         pass.setIndexBuffer(info.indexBuffer(), info.indexType());
         pass.bindTexture(
            "Sampler0",
            blocks.getTextureView(),
            RenderSystem.getSamplerCache()
               .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true)
         );
         pass.bindTexture(
            "Sampler2",
            minecraft.gameRenderer.lightmap(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
         );
         pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
      }
   }

   /** Drawn after opaque terrain from one cached line buffer, with no per-ghost cap. */
   public void renderBufferedOutlines(final Vec3 camera) {
      if (!this.isRenderable() || this.outlineInfo == null) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      RenderTarget target = minecraft.gameRenderer.mainRenderTarget();
      Matrix4fStack stack = RenderSystem.getModelViewStack();
      stack.pushMatrix();
      GpuBufferSlice transforms;
      try {
         stack.translate((float)-camera.x, (float)-camera.y, (float)-camera.z);
         transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
      } finally {
         stack.popMatrix();
      }

      try (RenderPass pass = RenderSystem.getDevice()
            .createCommandEncoder()
            .createRenderPass(
               () -> "Castle schematic outlines",
               target.getColorTextureView(),
               Optional.empty(),
               target.getDepthTextureView(),
               OptionalDouble.empty()
            )) {
         pass.setPipeline(RenderPipelines.LINES);
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("DynamicTransforms", transforms);
         pass.setVertexBuffer(0, this.outlineInfo.vertexBuffer().slice());
         pass.setIndexBuffer(this.outlineInfo.indexBuffer(), this.outlineInfo.indexType());
         pass.drawIndexed(this.outlineInfo.indexCount(), 1, this.outlineInfo.firstIndex(), this.outlineInfo.baseVertex(), 0);
      }
   }

   /** A moving-block render state that answers with the schematic's wanted states. */
   private static final class GhostBlockRenderState extends MovingBlockRenderState {
      private final Schematic schematic;
      private final SchematicPlacement placement;

      private GhostBlockRenderState(final Schematic schematic, final SchematicPlacement placement) {
         this.schematic = schematic;
         this.placement = placement;
      }

      @Override
      public BlockState getBlockState(final BlockPos pos) {
         int localX = this.placement.localX(pos.getX(), pos.getZ());
         int localZ = this.placement.localZ(pos.getX(), pos.getZ());
         int localY = pos.getY() - this.placement.originY();
         if (localX < 0 || localX >= this.schematic.sizeX()
            || localY < 0 || localY >= this.schematic.sizeY()
            || localZ < 0 || localZ >= this.schematic.sizeZ()) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
         }

         int paletteIndex = this.schematic.paletteIndexAt(localX, localY, localZ);
         if (paletteIndex == 0) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
         }
         BlockState wanted = this.schematic.palette().get(paletteIndex);
         return wanted == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : wanted;
      }
   }



   private record GhostQuad(BakedQuad quad, float x, float y, float z) {
   }

   public record MaterialLine(String name, int needed, boolean enough) {
   }
}
