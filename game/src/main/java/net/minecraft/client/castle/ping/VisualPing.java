package net.minecraft.client.castle.ping;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/**
 * Visual Ping: always-on background feature (no mod row) that replaces the
 * tab-list signal bars with the player's numeric latency. Colour follows the
 * Visual Ping mod: green at 50 ms and below, red at 250 ms and above, with a
 * hue sweep between.
 *
 * <p>Some servers block latency packets and then report every player as 1 ms
 * (or leave them at 0). If the whole tab list stays at 1 ms or less for three
 * seconds, Visual Ping disables itself for that connection and vanilla's signal
 * bars come back. A new connection (including a reconnect) starts the check
 * again.</p>
 */
public final class VisualPing {

   /** Extra slot width the original mixin adds so the numeric label fits. */
   public static final int SLOT_WIDEN = 40;
   private static final long BLOCKED_AFTER_MS = 3000L;

   private static Object connection;
   private static boolean blocked;
   private static long lowSince;

   private VisualPing() {
   }

   public static void update(final Minecraft minecraft, final List<PlayerInfo> playerInfos) {
      Object currentConnection = minecraft.getConnection();
      if (currentConnection != connection) {
         connection = currentConnection;
         blocked = false;
         lowSince = 0L;
      }

      if (currentConnection == null) {
         blocked = false;
         lowSince = 0L;
         return;
      }

      if (blocked) {
         return;
      }

      // A one-player tab list cannot distinguish a blocked server from a
      // genuinely fast one, so leave the numeric display alone in that case.
      if (playerInfos.size() < 2) {
         lowSince = 0L;
         return;
      }

      boolean allLow = true;
      for (PlayerInfo info : playerInfos) {
         int latency = info.getLatency();
         if (latency < 0 || latency > 1) {
            allLow = false;
            break;
         }
      }

      if (!allLow) {
         lowSince = 0L;
         return;
      }

      long now = Util.getMillis();
      if (lowSince == 0L) {
         lowSince = now;
      } else if (now - lowSince >= BLOCKED_AFTER_MS) {
         blocked = true;
      }
   }

   public static boolean active() {
      return !blocked;
   }

   public static void render(
      final GuiGraphicsExtractor graphics,
      final Font font,
      final int slotWidth,
      final int xo,
      final int yo,
      final PlayerInfo info
   ) {
      int latency = info.getLatency();
      String label = latency < 0 ? "?ms" : latency + "ms";
      int color = latency < 0 ? 0xFFAAAAAA : 0xFF000000 | tintForPing(latency);
      int x = xo + slotWidth - font.width(label) - 3;
      graphics.text(font, label, x, yo, color, true);
   }

   public static int tintForPing(final int latency) {
      float hue;
      if (latency <= 50) {
         hue = 1.0F / 3.0F;
      } else if (latency >= 250) {
         hue = 0.0F;
      } else {
         hue = (1.0F / 3.0F) - ((latency - 50) / 200.0F) * (1.0F / 3.0F);
      }

      return Mth.hsvToRgb(hue, 0.85F, 1.0F);
   }
}
