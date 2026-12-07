package net.minecraft.client.castle.creamy;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/**
 * CreamyKeys-style keyboard and mouse clicks. The shell owns the on/off,
 * keyboard/mouse and volume settings; every physical input plays the game's UI
 * click at a low volume with a small pitch variation, so it stays cheap and
 * needs no extra audio assets.
 */
public final class CreamyKeys {

   private static long lastPlayed;

   private CreamyKeys() {
   }

   public static void key(final int action, final int keyCode) {
      if (action == 0 || action == 1) {
         if (!CastleClientBridge.getCastleBoolean("creamyKeys")
            || !CastleClientBridge.getCastleBoolean("creamyKeysKeyboard")) {
            return;
         }
         float pitch = (action == 0 ? 1.8F : 1.45F) + Math.abs(keyCode % 5) * 0.03F;
         play(pitch);
      }
   }

   public static void mouse(final int button, final int action) {
      if ((action == 0 || action == 1) && button >= 0 && button <= 2) {
         if (!CastleClientBridge.getCastleBoolean("creamyKeys")
            || !CastleClientBridge.getCastleBoolean("creamyKeysMouse")) {
            return;
         }
         play(action == 1 ? 1.6F : 1.3F);
      }
   }

   private static void play(final float pitch) {
      float volume = Mth.clamp((float)CastleClientBridge.getCastleNumber("creamyKeysVolume", 0.5), 0.0F, 1.0F);
      if (volume <= 0.001F) {
         return;
      }

      long now = Util.getMillis();
      if (now - lastPlayed < 8L) {
         return;
      }
      lastPlayed = now;
      Minecraft.getInstance().getSoundManager().play(
         SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, volume * 0.6F)
      );
   }
}
