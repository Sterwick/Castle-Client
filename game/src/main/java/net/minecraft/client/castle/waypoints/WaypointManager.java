package net.minecraft.client.castle.waypoints;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.lax1dude.eaglercraft.v1_8.EagRuntime;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client's Waypoints mod: named, coloured places per world, drawn over the
 * world with their name, distance and an optional beam, plus arrows at the edge of
 * the screen for those out of view, dots on the minimap, and a plain list.
 *
 * <p>Controls, all in game with no screen open: <b>N</b> marks where you stand,
 * <b>U</b> opens and closes the list. Both keys can be rebound from the mod's
 * right-click settings panel, which also lists every waypoint with a rename box,
 * a colour picker and a delete button. Deaths leave a waypoint too, cleared when
 * you walk back to it.
 */
public final class WaypointManager {

   public static final WaypointManager INSTANCE = new WaypointManager();

   private static final int KEY_ADD = 78;
   private static final int KEY_LIST = 85;

   private static final String STORAGE_KEY = "castle.waypoints";
   private static final String HEADER_V1 = "castle-waypoints-v1";
   private static final String HEADER = "castle-waypoints-v2";
   private static final int MAX_WAYPOINTS = 256;
   private static final long PUBLISH_INTERVAL_MS = 250L;

   private final List<Waypoint> waypoints = new ArrayList<>();
   private boolean loaded;
   private boolean listOpen;
   private boolean deathHandled;
   private boolean lastAdd;
   private boolean lastList;
   private long nextId = 1L;
   private String lastPublished;
   private long lastPublishedAt;

   private WaypointManager() {
   }

   public boolean isListOpen() {
      return this.listOpen;
   }

   public List<Waypoint> waypoints() {
      return this.waypoints;
   }

   public void tick(final Minecraft minecraft) {
      this.ensureLoaded();
      this.handleSettingsActions(minecraft);
      this.publish(false);

      boolean add = key(minecraft, "waypoints.add", KEY_ADD);
      boolean list = key(minecraft, "waypoints.list", KEY_LIST);

      if (!CastleClientBridge.isWaypointsEnabled()) {
         this.lastAdd = add;
         this.lastList = list;
         return;
      }

      if (minecraft.gui.screen() != null) {
         this.lastAdd = add;
         this.lastList = list;
         this.tickDeaths(minecraft);
         return;
      }

      if (add && !this.lastAdd) {
         this.addHere(minecraft);
      }
      if (list && !this.lastList) {
         this.listOpen = !this.listOpen;
      }

      this.lastAdd = add;
      this.lastList = list;

      this.tickDeaths(minecraft);
   }

   private static boolean key(final Minecraft minecraft, final String action, final int fallback) {
      return InputConstants.isKeyDown(minecraft.getWindow(), CastleClientBridge.getCastleKeybind(action, fallback));
   }

   /** Actions queued by the right-click settings panel in the web shell. */
   private void handleSettingsActions(final Minecraft minecraft) {
      String action;
      while ((action = CastleClientBridge.takeCastleWaypointAction()) != null && !action.isEmpty()) {
         String[] parts = action.split("\t", 3);
         try {
            switch (parts[0]) {
               case "add":
                  this.addHere(minecraft);
                  break;
               case "rename":
                  if (parts.length >= 3) {
                     this.rename(Long.parseLong(parts[1]), decode(parts[2]));
                  }
                  break;
               case "color":
                  if (parts.length >= 3) {
                     this.setColor(Long.parseLong(parts[1]), (int)Long.parseLong(parts[2]));
                  }
                  break;
               case "delete":
                  this.delete(Long.parseLong(parts[1]));
                  break;
               default:
                  break;
            }
         } catch (RuntimeException exception) {
            // A malformed queued action must never stop the game tick.
         }
      }
   }

   private static String decode(final String value) {
      try {
         return java.net.URLDecoder.decode(value, StandardCharsets.UTF_8);
      } catch (RuntimeException exception) {
         return value;
      }
   }

   /** Renames a waypoint by its stable id and refreshes the settings list. */
   public void rename(final long id, final String name) {
      Waypoint waypoint = this.find(id);
      if (waypoint == null) {
         return;
      }
      String trimmed = name == null ? "" : name.trim();
      waypoint.rename(trimmed.isEmpty() ? waypoint.name() : trimmed);
      this.save();
      this.publish(true);
   }

   /** Recolours a waypoint by its stable id. */
   public void setColor(final long id, final int color) {
      Waypoint waypoint = this.find(id);
      if (waypoint == null) {
         return;
      }
      waypoint.recolor(color | 0xFF000000);
      this.save();
      this.publish(true);
   }

   /** Removes a waypoint by its stable id. */
   public void delete(final long id) {
      if (this.waypoints.removeIf(waypoint -> waypoint.id() == id)) {
         this.save();
         this.publish(true);
      }
   }

   private @Nullable Waypoint find(final long id) {
      for (Waypoint waypoint : this.waypoints) {
         if (waypoint.id() == id) {
            return waypoint;
         }
      }
      return null;
   }

   /**
    * Publishes the current list to the web settings panel. The panel reads this
    * tab-separated blob and rebuilds its rows without touching the game.
    */
   private void publish(final boolean force) {
      long now = net.minecraft.util.Util.getMillis();
      if (!force && now - this.lastPublishedAt < PUBLISH_INTERVAL_MS) {
         return;
      }
      this.lastPublishedAt = now;

      StringBuilder builder = new StringBuilder();
      for (Waypoint waypoint : this.waypoints) {
         builder.append(waypoint.id())
            .append('\t').append(escape(waypoint.name()))
            .append('\t').append(escape(waypoint.dimension()))
            .append('\t').append(waypoint.x())
            .append('\t').append(waypoint.y())
            .append('\t').append(waypoint.z())
            .append('\t').append(Integer.toHexString(waypoint.color()))
            .append('\t').append(waypoint.icon())
            .append('\t').append(waypoint.death() ? '1' : '0')
            .append('\t').append(waypoint.beam() ? '1' : '0')
            .append('\t').append(waypoint.visible() ? '1' : '0')
            .append('\n');
      }

      String data = builder.toString();
      if (force || !data.equals(this.lastPublished)) {
         this.lastPublished = data;
         CastleClientBridge.setCastleWaypointData(data);
      }
   }

   private void addHere(final Minecraft minecraft) {
      LocalPlayer player = minecraft.player;
      if (player == null || minecraft.level == null) {
         return;
      }

      if (this.waypoints.size() >= MAX_WAYPOINTS) {
         this.message(minecraft, "Waypoint limit reached (" + MAX_WAYPOINTS + ")");
         return;
      }

      int number = this.waypoints.size() + 1;
      this.add(
         new Waypoint(
            this.nextId++,
            "Waypoint " + number,
            minecraft.level.dimension().identifier().toString(),
            player.getBlockX(),
            player.getBlockY(),
            player.getBlockZ(),
            Waypoint.PRESET_COLORS[number % Waypoint.PRESET_COLORS.length],
            number % 8,
            true,
            true,
            false
         )
      );
      this.message(minecraft, "Waypoint added at " + player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ());
   }

   private void tickDeaths(final Minecraft minecraft) {
      LocalPlayer player = minecraft.player;
      if (player == null || minecraft.level == null) {
         return;
      }

      if (player.isDeadOrDying()) {
         if (!this.deathHandled) {
            this.deathHandled = true;
            if (this.waypoints.size() < MAX_WAYPOINTS) {
               this.add(
                  new Waypoint(
                     this.nextId++,
                     "Death",
                     minecraft.level.dimension().identifier().toString(),
                     player.getBlockX(),
                     player.getBlockY(),
                     player.getBlockZ(),
                     0xFFFF5555,
                     Waypoint.ICON_CROSS,
                     true,
                     true,
                     true
                  )
               );
            }
         }
         return;
      }

      this.deathHandled = false;

      String dimension = minecraft.level.dimension().identifier().toString();
      boolean changed = false;
      Iterator<Waypoint> iterator = this.waypoints.iterator();
      while (iterator.hasNext()) {
         Waypoint waypoint = iterator.next();
         if (!waypoint.death() || !waypoint.dimension().equals(dimension)) {
            continue;
         }

         double distance = player.distanceToSqr(waypoint.x() + 0.5, waypoint.y() + 0.5, waypoint.z() + 0.5);
         if (distance > 64.0) {
            waypoint.arm();
         } else if (distance < 16.0 && waypoint.armed()) {
            iterator.remove();
            changed = true;
            this.message(minecraft, "Death waypoint cleared");
         }
      }

      if (changed) {
         this.save();
      }
   }

   private void add(final Waypoint waypoint) {
      this.waypoints.add(waypoint);
      this.nextId = Math.max(this.nextId, waypoint.id() + 1L);
      this.save();
      this.publish(true);
   }

   private void message(final Minecraft minecraft, final String text) {
      if (minecraft.gui != null && minecraft.gui.hud != null) {
         minecraft.gui.hud.setOverlayMessage(Component.literal("Waypoints: " + text), false);
      }
   }

   private void ensureLoaded() {
      if (this.loaded) {
         return;
      }
      this.loaded = true;

      byte[] data;
      try {
         data = EagRuntime.getStorage(STORAGE_KEY);
      } catch (RuntimeException exception) {
         return;
      }
      if (data == null || data.length == 0) {
         return;
      }

      this.waypoints.clear();
      String text = new String(data, StandardCharsets.UTF_8);
      String[] lines = text.split("\n");
      if (lines.length == 0) {
         return;
      }

      boolean v2 = HEADER.equals(lines[0]);
      if (!v2 && !HEADER_V1.equals(lines[0])) {
         return;
      }

      for (int i = 1; i < lines.length; i++) {
         if (this.waypoints.size() >= MAX_WAYPOINTS) {
            break;
         }
         Waypoint waypoint = parseLine(lines[i], v2);
         if (waypoint != null) {
            this.waypoints.add(waypoint);
            this.nextId = Math.max(this.nextId, waypoint.id() + 1L);
         }
      }
      this.publish(true);
   }

   private @Nullable Waypoint parseLine(final String line, final boolean v2) {
      if (line.isEmpty()) {
         return null;
      }

      String[] parts = line.split("\t", -1);
      int offset = v2 ? 1 : 0;
      if (parts.length < 10 + offset) {
         return null;
      }

      try {
         long id = v2 ? Long.parseLong(parts[0]) : this.nextId++;
         String dimension = unescape(parts[offset]);
         int x = Integer.parseInt(parts[offset + 1]);
         int y = Integer.parseInt(parts[offset + 2]);
         int z = Integer.parseInt(parts[offset + 3]);
         int color = (int)Long.parseLong(parts[offset + 4], 16);
         int icon = Mth.clamp(Integer.parseInt(parts[offset + 5]), 0, 7);
         boolean beam = "1".equals(parts[offset + 6]);
         boolean visible = "1".equals(parts[offset + 7]);
         boolean death = "1".equals(parts[offset + 8]);
         String name = unescape(parts[offset + 9]);
         return new Waypoint(id, name, dimension, x, y, z, color, icon, beam, visible, death);
      } catch (RuntimeException exception) {
         return null;
      }
   }

   private void save() {
      StringBuilder builder = new StringBuilder();
      builder.append(HEADER).append('\n');
      for (Waypoint waypoint : this.waypoints) {
         builder.append(waypoint.id())
            .append('\t').append(escape(waypoint.dimension()))
            .append('\t').append(waypoint.x())
            .append('\t').append(waypoint.y())
            .append('\t').append(waypoint.z())
            .append('\t').append(Integer.toHexString(waypoint.color()))
            .append('\t').append(waypoint.icon())
            .append('\t').append(waypoint.beam() ? '1' : '0')
            .append('\t').append(waypoint.visible() ? '1' : '0')
            .append('\t').append(waypoint.death() ? '1' : '0')
            .append('\t').append(escape(waypoint.name()))
            .append('\n');
      }

      try {
         EagRuntime.setStorage(STORAGE_KEY, builder.toString().getBytes(StandardCharsets.UTF_8));
      } catch (RuntimeException exception) {
         // Storage may be unavailable in a private window; the list still works.
      }
   }

   private static String escape(final String value) {
      StringBuilder builder = new StringBuilder(value.length());
      for (int i = 0; i < value.length(); i++) {
         char c = value.charAt(i);
         switch (c) {
            case '\\':
               builder.append("\\\\");
               break;
            case '\t':
               builder.append("\\t");
               break;
            case '\n':
               builder.append("\\n");
               break;
            case '\r':
               builder.append("\\r");
               break;
            default:
               builder.append(c);
         }
      }
      return builder.toString();
   }

   private static String unescape(final String value) {
      StringBuilder builder = new StringBuilder(value.length());
      for (int i = 0; i < value.length(); i++) {
         char c = value.charAt(i);
         if (c == '\\' && i + 1 < value.length()) {
            char next = value.charAt(++i);
            switch (next) {
               case 't':
                  builder.append('\t');
                  break;
               case 'n':
                  builder.append('\n');
                  break;
               case 'r':
                  builder.append('\r');
                  break;
               default:
                  builder.append(next);
            }
         } else {
            builder.append(c);
         }
      }
      return builder.toString();
   }

   /** Called from the level renderer while the gizmo collector is open. */
   public void render() {
      if (!CastleClientBridge.isWaypointsEnabled()) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null || minecraft.player == null) {
         return;
      }

      String dimension = minecraft.level.dimension().identifier().toString();
      Vec3 eye = minecraft.player.getEyePosition();

      for (Waypoint waypoint : this.waypoints) {
         if (!waypoint.visible() || !waypoint.dimension().equals(dimension)) {
            continue;
         }

         Vec3 pos = new Vec3(waypoint.x() + 0.5, waypoint.y() + 0.5, waypoint.z() + 0.5);
         int color = waypoint.color();

         if (waypoint.beam()) {
            Gizmos.line(pos, pos.add(0.0, 40.0, 0.0), color, 1.5F).setAlwaysOnTop();
         }

         Gizmos.cuboid(
               new AABB(pos.x - 0.3, pos.y - 0.3, pos.z - 0.3, pos.x + 0.3, pos.y + 0.3, pos.z + 0.3),
               GizmoStyle.stroke(color, 1.5F)
            )
            .setAlwaysOnTop();
         Gizmos.point(pos, color, 0.5F).setAlwaysOnTop();

         int distance = (int)Math.round(Math.sqrt(eye.distanceToSqr(pos)));
         String label = waypoint.name() + "  " + distance + "m";
         Gizmos.billboardText(label, pos.add(0.0, 1.1, 0.0), TextGizmo.Style.forColorAndCentered(color).withScale(0.35F))
            .setAlwaysOnTop();
      }
   }

   /**
    * Draws the edge arrows and the U list. Called from the HUD after the vanilla
    * crosshair and hotbar so it sits above the world but under any screen.
    */
   public void extractHud(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.isWaypointsEnabled()) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      LocalPlayer player = minecraft.player;
      if (player == null || minecraft.level == null) {
         return;
      }

      String dimension = minecraft.level.dimension().identifier().toString();
      int screenWidth = graphics.guiWidth();
      int screenHeight = graphics.guiHeight();
      Vec3 eye = minecraft.gameRenderer.mainCamera().position();

      for (Waypoint waypoint : this.waypoints) {
         if (!waypoint.visible() || !waypoint.dimension().equals(dimension)) {
            continue;
         }

         Vec3 pos = new Vec3(waypoint.x() + 0.5, waypoint.y() + 0.75, waypoint.z() + 0.5);
         Vec3 screen = minecraft.gameRenderer.projectPointToScreen(pos);
         double sx = (screen.x * 0.5 + 0.5) * screenWidth;
         double sy = (0.5 - screen.y * 0.5) * screenHeight;
         boolean onScreen = screen.z >= -1.0
            && screen.z <= 1.0
            && sx >= 12.0
            && sx <= screenWidth - 12.0
            && sy >= 12.0
            && sy <= screenHeight - 12.0;
         if (onScreen) {
            continue;
         }

         int arrowX = Mth.clamp((int)Math.round(sx), 10, screenWidth - 10);
         int arrowY = Mth.clamp((int)Math.round(sy), 10, screenHeight - 10);
         int distance = (int)Math.round(Math.sqrt(eye.distanceToSqr(pos)));
         drawArrow(graphics, arrowX, arrowY, waypoint.color(), waypoint.icon());
         String label = waypoint.name() + " " + distance + "m";
         int labelWidth = minecraft.font.width(label);
         int labelX = Mth.clamp(arrowX - labelWidth / 2, 2, screenWidth - labelWidth - 2);
         graphics.fill(labelX - 1, arrowY + 8, labelX + labelWidth + 1, arrowY + 18, 0x90000000);
         graphics.text(minecraft.font, label, labelX, arrowY + 9, waypoint.color(), true);
      }

      if (this.listOpen) {
         this.drawList(graphics, minecraft, player, dimension);
      }
   }

   private static void drawArrow(final GuiGraphicsExtractor graphics, final int x, final int y, final int color, final int icon) {
      // A small triangle pointing up, with the waypoint's own icon colour, so an
      // edge marker reads as a direction rather than a random dot.
      graphics.fill(x - 1, y + 3, x + 1, y + 5, color);
      graphics.fill(x - 2, y + 1, x + 2, y + 3, color);
      graphics.fill(x - 3, y - 1, x + 3, y + 1, color);
      graphics.fill(x - 1, y - 4, x + 1, y - 1, color);
   }

   private void drawList(
      final GuiGraphicsExtractor graphics, final Minecraft minecraft, final LocalPlayer player, final String dimension
   ) {
      List<Waypoint> inDimension = new ArrayList<>();
      for (Waypoint waypoint : this.waypoints) {
         if (waypoint.dimension().equals(dimension)) {
            inDimension.add(waypoint);
         }
      }

      int rowHeight = 12;
      int shown = Math.min(inDimension.size(), 12);
      int width = 240;
      int height = 22 + Math.max(1, shown) * rowHeight;
      int x = (graphics.guiWidth() - width) / 2;
      int y = (graphics.guiHeight() - height) / 2;

      graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF55AAFF);
      graphics.fill(x, y, x + width, y + height, 0xE0101418);
      graphics.text(minecraft.font, "Waypoints", x + 6, y + 5, 0xFFFFFFFF, false);
      String hint = "N add   U close";
      graphics.text(minecraft.font, hint, x + width - 6 - minecraft.font.width(hint), y + 5, 0xFF8FA3B8, false);

      if (inDimension.isEmpty()) {
         graphics.text(minecraft.font, "No waypoints in this world. Press N to add one.", x + 6, y + 22, 0xFFB8C2CC, false);
         return;
      }

      for (int i = 0; i < shown; i++) {
         Waypoint waypoint = inDimension.get(i);
         int rowY = y + 20 + i * rowHeight;
         drawIcon(graphics, x + 7, rowY + 2, waypoint.color(), waypoint.icon());
         graphics.text(minecraft.font, waypoint.name(), x + 18, rowY + 2, waypoint.color(), false);
         int distance = (int)Math.round(Math.sqrt(player.distanceToSqr(waypoint.x() + 0.5, waypoint.y() + 0.5, waypoint.z() + 0.5)));
         String coords = waypoint.x() + " " + waypoint.y() + " " + waypoint.z() + "  " + distance + "m";
         graphics.text(
            minecraft.font,
            coords,
            x + width - 6 - minecraft.font.width(coords),
            rowY + 2,
            0xFFB8C2CC,
            false
         );
      }

      if (inDimension.size() > shown) {
         String more = "+" + (inDimension.size() - shown) + " more";
         graphics.text(minecraft.font, more, x + 6, y + height - 11, 0xFF8FA3B8, false);
      }
   }

   private static void drawIcon(final GuiGraphicsExtractor graphics, final int x, final int y, final int color, final int icon) {
      switch (icon) {
         case Waypoint.ICON_SQUARE:
            graphics.fill(x, y, x + 6, y + 6, color);
            break;
         case Waypoint.ICON_DIAMOND:
            graphics.fill(x + 2, y, x + 4, y + 6, color);
            graphics.fill(x, y + 2, x + 6, y + 4, color);
            break;
         case Waypoint.ICON_TRIANGLE:
            graphics.fill(x + 2, y, x + 4, y + 2, color);
            graphics.fill(x + 1, y + 2, x + 5, y + 4, color);
            graphics.fill(x, y + 4, x + 6, y + 6, color);
            break;
         case Waypoint.ICON_STAR:
            graphics.fill(x + 2, y, x + 4, y + 6, color);
            graphics.fill(x, y + 2, x + 6, y + 4, color);
            graphics.fill(x + 1, y + 1, x + 5, y + 5, color);
            break;
         case Waypoint.ICON_HEART:
            graphics.fill(x + 1, y + 1, x + 3, y + 3, color);
            graphics.fill(x + 3, y + 1, x + 5, y + 3, color);
            graphics.fill(x, y + 2, x + 6, y + 4, color);
            graphics.fill(x + 1, y + 4, x + 5, y + 5, color);
            graphics.fill(x + 2, y + 5, x + 4, y + 6, color);
            break;
         case Waypoint.ICON_HEXAGON:
            graphics.fill(x + 1, y, x + 5, y + 6, color);
            graphics.fill(x, y + 1, x + 6, y + 5, color);
            break;
         case Waypoint.ICON_CROSS:
            graphics.fill(x + 2, y, x + 4, y + 6, color);
            graphics.fill(x, y + 2, x + 6, y + 4, color);
            break;
         case Waypoint.ICON_CIRCLE:
         default:
            graphics.fill(x + 1, y, x + 5, y + 6, color);
            graphics.fill(x, y + 1, x + 6, y + 5, color);
      }
   }

   /** Dots over the minimap texture; called by the HUD's minimap. */
   public void drawMinimapDots(
      final GuiGraphicsExtractor graphics,
      final int mapX,
      final int mapY,
      final int display,
      final int playerX,
      final int playerZ,
      final String dimension
   ) {
      if (!CastleClientBridge.isWaypointsEnabled() || !CastleClientBridge.isMinimapEnabled()) {
         return;
      }

      double scale = display / 128.0;
      double radius = display / 2.0 - 3.0;
      double centerX = mapX + display / 2.0;
      double centerY = mapY + display / 2.0;

      for (Waypoint waypoint : this.waypoints) {
         if (!waypoint.visible() || !waypoint.dimension().equals(dimension)) {
            continue;
         }

         double dx = (waypoint.x() - playerX) * scale;
         double dz = (waypoint.z() - playerZ) * scale;
         if (dx * dx + dz * dz > radius * radius) {
            continue;
         }

         int x = (int)Math.round(centerX + dx);
         int y = (int)Math.round(centerY + dz);
         graphics.fill(x - 1, y - 1, x + 2, y + 2, 0xFF000000);
         graphics.fill(x, y, x + 1, y + 1, waypoint.color());
      }
   }
}
