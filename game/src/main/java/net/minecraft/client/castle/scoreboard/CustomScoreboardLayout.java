package net.minecraft.client.castle.scoreboard;

import java.util.Locale;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Castle Client: scoreboard placement that adapts to the minimap on CastleSMP.
 * On that server the minimap occupies the top-right corner, so the custom
 * scoreboard temporarily uses scale 0.8, X 0 and Y 115. Anywhere else (or with
 * the minimap off) the player's saved Custom Scoreboard settings are used.
 */
public final class CustomScoreboardLayout {

   public static final float CASTLE_SMP_SCALE = 0.8F;
   public static final float CASTLE_SMP_X = 0.0F;
   public static final float CASTLE_SMP_Y = 115.0F;

   private CustomScoreboardLayout() {
   }

   public static boolean useCastleSmpDefaults(final Minecraft minecraft) {
      return CastleClientBridge.isMinimapEnabled() && isCastleSmp(minecraft);
   }

   public static boolean isCastleSmp(final Minecraft minecraft) {
      ServerData server = minecraft.getCurrentServer();
      if (server == null) {
         return false;
      }

      return matches(server.ip) || matches(server.name);
   }

   private static boolean matches(final String value) {
      return value != null && value.toLowerCase(Locale.ROOT).contains("castlesmp.eagler.host");
   }
}
