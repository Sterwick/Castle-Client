package net.minecraft.client.castle.schematics;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.lax1dude.eaglercraft.v1_8.EagRuntime;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.lax1dude.eaglercraft.v1_8.internal.FileChooserResult;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client's Schematics mod: loads a build from a file, places it in the world, draws
 * the blocks that are still missing as see-through ghosts, verifies what is already there,
 * and keeps a material list for the HUD.
 *
 * <p>Controls, all in game with no screen open:
 * <ul>
 *    <li><b>L</b> choose a file, <b>K</b> move it to you, <b>X</b> unload it</li>
 *    <li><b>R</b> turn, <b>M</b> mirror, <b>G</b> toggle ghosts</li>
 *    <li>Arrow keys nudge on X/Z, Page Up/Down nudge on Y</li>
 * </ul>
 */
public final class SchematicManager {

   public static final SchematicManager INSTANCE = new SchematicManager();

   private static final int KEY_LOAD = 76;
   private static final int KEY_PLACE = 75;
   private static final int KEY_TURN = 82;
   private static final int KEY_MIRROR = 77;
   private static final int KEY_GHOSTS = 71;
   private static final int KEY_UNLOAD = 88;
   private static final int KEY_LEFT = 263;
   private static final int KEY_RIGHT = 262;
   private static final int KEY_UP = 265;
   private static final int KEY_DOWN = 264;
   private static final int KEY_PAGE_UP = 266;
   private static final int KEY_PAGE_DOWN = 267;

   private static final int VERIFY_BUDGET = 8192;
   private static final int MAX_GHOSTS = 2048;
   private static final int GHOST_SCAN_BUDGET = 65536;
   private static final long GHOST_REBUILD_MS = 400L;
   private static final long MATERIAL_REBUILD_MS = 1000L;

   private @Nullable Schematic schematic;
   private @Nullable SchematicPlacement placement;
   private boolean ghosts = true;
   private int range = 48;
   private boolean waitingForFile;

   private boolean lastLoad;
   private boolean lastPlace;
   private boolean lastTurn;
   private boolean lastMirror;
   private boolean lastGhosts;
   private boolean lastUnload;
   private boolean lastLeft;
   private boolean lastRight;
   private boolean lastUp;
   private boolean lastDown;
   private boolean lastPageUp;
   private boolean lastPageDown;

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
   private int ghostCount;
   private long ghostBuiltAt;

   private List<MaterialLine> materialCache = Collections.emptyList();
   private long materialBuiltAt;

   private String status = "";
   private long statusUntil;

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

   public boolean ghosts() {
      return this.ghosts;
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
      if (!CastleClientBridge.isSchematicsEnabled()) {
         this.captureKeys(minecraft);
         return;
      }

      if (minecraft.gui.screen() != null) {
         this.captureKeys(minecraft);
         this.pollFileChooser(minecraft);
         return;
      }

      boolean load = key(minecraft, KEY_LOAD);
      boolean place = key(minecraft, KEY_PLACE);
      boolean turn = key(minecraft, KEY_TURN);
      boolean mirror = key(minecraft, KEY_MIRROR);
      boolean ghosts = key(minecraft, KEY_GHOSTS);
      boolean unload = key(minecraft, KEY_UNLOAD);
      boolean left = key(minecraft, KEY_LEFT);
      boolean right = key(minecraft, KEY_RIGHT);
      boolean up = key(minecraft, KEY_UP);
      boolean down = key(minecraft, KEY_DOWN);
      boolean pageUp = key(minecraft, KEY_PAGE_UP);
      boolean pageDown = key(minecraft, KEY_PAGE_DOWN);

      if (load && !this.lastLoad) {
         this.chooseFile(minecraft);
      }
      if (place && !this.lastPlace) {
         this.placeHere(minecraft);
      }
      if (turn && !this.lastTurn) {
         this.turn(minecraft);
      }
      if (mirror && !this.lastMirror) {
         this.mirror(minecraft);
      }
      if (ghosts && !this.lastGhosts) {
         this.ghosts = !this.ghosts;
         this.ghostBuiltAt = 0L;
      }
      if (unload && !this.lastUnload) {
         this.unload(minecraft);
      }
      if (left && !this.lastLeft) {
         this.nudge(minecraft, -1, 0, 0);
      }
      if (right && !this.lastRight) {
         this.nudge(minecraft, 1, 0, 0);
      }
      if (up && !this.lastUp) {
         this.nudge(minecraft, 0, 0, -1);
      }
      if (down && !this.lastDown) {
         this.nudge(minecraft, 0, 0, 1);
      }
      if (pageUp && !this.lastPageUp) {
         this.nudge(minecraft, 0, 1, 0);
      }
      if (pageDown && !this.lastPageDown) {
         this.nudge(minecraft, 0, -1, 0);
      }

      this.lastLoad = load;
      this.lastPlace = place;
      this.lastTurn = turn;
      this.lastMirror = mirror;
      this.lastGhosts = ghosts;
      this.lastUnload = unload;
      this.lastLeft = left;
      this.lastRight = right;
      this.lastUp = up;
      this.lastDown = down;
      this.lastPageUp = pageUp;
      this.lastPageDown = pageDown;

      this.pollFileChooser(minecraft);

      if (this.schematic != null && this.placement != null && minecraft.level != null) {
         if (this.placement.dimension().equals(minecraft.level.dimension())) {
            this.verifyTick(minecraft);
            this.ghostTick(minecraft);
         }
      }
   }

   private void captureKeys(final Minecraft minecraft) {
      this.lastLoad = key(minecraft, KEY_LOAD);
      this.lastPlace = key(minecraft, KEY_PLACE);
      this.lastTurn = key(minecraft, KEY_TURN);
      this.lastMirror = key(minecraft, KEY_MIRROR);
      this.lastGhosts = key(minecraft, KEY_GHOSTS);
      this.lastUnload = key(minecraft, KEY_UNLOAD);
      this.lastLeft = key(minecraft, KEY_LEFT);
      this.lastRight = key(minecraft, KEY_RIGHT);
      this.lastUp = key(minecraft, KEY_UP);
      this.lastDown = key(minecraft, KEY_DOWN);
      this.lastPageUp = key(minecraft, KEY_PAGE_UP);
      this.lastPageDown = key(minecraft, KEY_PAGE_DOWN);
   }

   private static boolean key(final Minecraft minecraft, final int key) {
      return InputConstants.isKeyDown(minecraft.getWindow(), key);
   }

   private void chooseFile(final Minecraft minecraft) {
      if (minecraft.level == null || minecraft.player == null) {
         this.setStatus("Join a world before loading a schematic");
         return;
      }

      EagRuntime.displayFileChooser(".litematic,.schem,.nbt", "litematic,schem,nbt");
      this.waitingForFile = true;
      this.setStatus("Choose a .litematic, .schem or .nbt file");
   }

   private void pollFileChooser(final Minecraft minecraft) {
      if (!this.waitingForFile) {
         return;
      }

      FileChooserResult result;
      try {
         result = EagRuntime.getFileChooserResult();
      } catch (RuntimeException exception) {
         this.waitingForFile = false;
         return;
      }

      if (result == null) {
         return;
      }

      this.waitingForFile = false;
      try {
         this.load(minecraft, result.fileName, result.fileData);
      } catch (SchematicException exception) {
         this.setStatus("Could not load: " + exception.getMessage());
      } catch (RuntimeException exception) {
         this.setStatus("Could not load: " + exception.getClass().getSimpleName());
      } finally {
         EagRuntime.clearFileChooserResult();
      }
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

   private void mirror(final Minecraft minecraft) {
      if (this.placement == null) {
         return;
      }

      this.placement.mirror((this.placement.mirror() + 1) % 3);
      this.resetVerifier();
      this.ghostBuiltAt = 0L;
      this.setStatus(this.placement.mirror() == SchematicPlacement.MIRROR_NONE ? "Mirror off" : "Mirrored");
   }

   private void nudge(final Minecraft minecraft, final int dx, final int dy, final int dz) {
      if (this.placement == null) {
         return;
      }

      this.placement.nudge(dx, dy, dz);
      this.resetVerifier();
      this.ghostBuiltAt = 0L;
   }

   private void unload(final Minecraft minecraft) {
      if (this.schematic == null) {
         return;
      }

      this.schematic = null;
      this.placement = null;
      this.ghostCount = 0;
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
         return;
      }

      if (!this.ghosts) {
         this.ghostCount = 0;
         return;
      }

      long now = Util.getMillis();
      if (now - this.ghostBuiltAt < GHOST_REBUILD_MS) {
         return;
      }
      this.ghostBuiltAt = now;
      this.ghostCount = 0;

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
                        this.addGhost(pos, 4);
                     }
                  } else if (actual == expected) {
                     // Correct: nothing to draw.
                  } else if (actual.isAir()) {
                     this.addGhost(pos, 1);
                  } else if (actual.getBlock() != expected.getBlock()) {
                     this.addGhost(pos, 2);
                  } else {
                     this.addGhost(pos, 3);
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

   private void addGhost(final BlockPos pos, final int kind) {
      if (this.ghostCount >= MAX_GHOSTS) {
         return;
      }
      this.ghostPositions[this.ghostCount] = pos.asLong();
      this.ghostKinds[this.ghostCount] = (byte)kind;
      this.ghostCount++;
   }

   /** Called from the level renderer while the gizmo collector is open. */
   public void render() {
      if (!CastleClientBridge.isSchematicsEnabled() || this.schematic == null || this.placement == null) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null || !this.placement.dimension().equals(minecraft.level.dimension())) {
         return;
      }

      AABB box = new AABB(
         this.placement.originX(),
         this.placement.originY(),
         this.placement.originZ(),
         this.placement.originX() + this.placement.sizeX(),
         this.placement.originY() + this.placement.sizeY(),
         this.placement.originZ() + this.placement.sizeZ()
      );
      Gizmos.cuboid(box, GizmoStyle.stroke(0xC055AAFF, 1.5F)).setAlwaysOnTop();

      if (!this.ghosts) {
         return;
      }

      for (int i = 0; i < this.ghostCount; i++) {
         Gizmos.cuboid(BlockPos.of(this.ghostPositions[i]), 0.002F, styleFor(this.ghostKinds[i])).setAlwaysOnTop();
      }
   }

   private static GizmoStyle styleFor(final int kind) {
      switch (kind) {
         case 1:
            return GizmoStyle.strokeAndFill(0xC055AAFF, 1.0F, 0x3055AAFF);
         case 2:
            return GizmoStyle.strokeAndFill(0xC0FF3333, 1.0F, 0x30FF3333);
         case 3:
            return GizmoStyle.strokeAndFill(0xC0FFAA00, 1.0F, 0x30FFAA00);
         case 4:
            return GizmoStyle.strokeAndFill(0xC0FF55FF, 1.0F, 0x30FF55FF);
         default:
            return GizmoStyle.stroke(0xC055AAFF, 1.0F);
      }
   }

   public record MaterialLine(String name, int needed, boolean enough) {
   }
}
