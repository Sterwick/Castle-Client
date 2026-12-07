package net.minecraft.client.castle.options;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/**
 * The mod-menu cards for Toggle Sprint, Toggle Sneak, Chat Shrink and Easy F3
 * drive the game's own settings. The shell exposes the requested value; this
 * keeps the actual option authoritative so changing it in Controls updates the
 * card, and only writes options when something really changed.
 */
public final class CastleOptionSync {

   private static final double MIN_CHAT_SCALE = 0.5;
   private static final double MAX_CHAT_SCALE = 1.0;
   private static boolean lastSprint;
   private static boolean lastCrouch;
   private static boolean lastEasyF3;
   private static boolean chatShrinkApplied;
   private static double previousChatScale = 1.0;
   private static long lastChatSaveAt;

   private CastleOptionSync() {
   }

   public static void tick(final Minecraft minecraft) {
      Options options = minecraft.options;
      lastSprint = syncBoolean("toggleSprint", options.toggleSprint(), lastSprint, options);
      lastCrouch = syncBoolean("toggleCrouch", options.toggleCrouch(), lastCrouch, options);

      boolean overlay = minecraft.debugEntries.isOverlayVisible();
      boolean wantOverlay = CastleClientBridge.getCastleBoolean("easyF3");
      if (wantOverlay != lastEasyF3) {
         minecraft.debugEntries.setOverlayVisible(wantOverlay);
         overlay = wantOverlay;
      }
      lastEasyF3 = overlay;
      CastleClientBridge.setCastleBoolean("easyF3", overlay);

      boolean wantShrink = CastleClientBridge.getCastleBoolean("chatShrink");
      double wantScale = Mth.clamp(
         CastleClientBridge.getCastleNumber("chatShrinkScale", 0.75), MIN_CHAT_SCALE, MAX_CHAT_SCALE
      );
      if (wantShrink != chatShrinkApplied) {
         if (wantShrink) {
            previousChatScale = options.chatScale().get();
            options.chatScale().set(wantScale);
         } else {
            options.chatScale().set(previousChatScale);
         }
         chatShrinkApplied = wantShrink;
         options.save();
      } else if (wantShrink && Math.abs(options.chatScale().get() - wantScale) > 1.0E-4) {
         options.chatScale().set(wantScale);
         long now = Util.getMillis();
         if (now - lastChatSaveAt > 500L) {
            lastChatSaveAt = now;
            options.save();
         }
      }
      CastleClientBridge.setCastleBoolean("chatShrink", chatShrinkApplied);
   }

   private static boolean syncBoolean(
      final String flag, final OptionInstance<Boolean> option, final boolean last, final Options options
   ) {
      boolean actual = option.get();
      boolean requested = CastleClientBridge.getCastleBoolean(flag);
      if (requested != last) {
         option.set(requested);
         options.save();
         actual = requested;
      }
      CastleClientBridge.setCastleBoolean(flag, actual);
      return actual;
   }
}
