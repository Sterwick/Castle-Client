package net.minecraft.client.castle.respawn;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;

/** Auto Respawn: sends the normal respawn request as soon as the death screen appears. */
public final class AutoRespawn {

   private static boolean sent;

   private AutoRespawn() {
   }

   public static void tick(final Minecraft minecraft) {
      if (minecraft.player == null || minecraft.level == null) {
         sent = false;
         return;
      }

      boolean deathScreen = minecraft.gui.screen() instanceof DeathScreen;
      if (!deathScreen || minecraft.level.getLevelData().isHardcore()
         || !CastleClientBridge.getCastleBoolean("autoRespawn")) {
         sent = false;
         return;
      }

      if (!sent) {
         sent = true;
         minecraft.player.respawn();
      }
   }
}
