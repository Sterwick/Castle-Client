package net.minecraft.client.castle.autogg;

import java.util.Locale;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client: AutoGG. Sends a configurable message after common end-of-game
 * system messages, with a short delay and a cooldown so one match only produces
 * one message. Player chat is ignored; only server system messages are checked.
 */
public final class AutoGG {

   private static final long COOLDOWN_MS = 8000L;
   private static @Nullable Object lastConnection;
   private static long sendAt;
   private static boolean pending;
   private static long lastSentAt;
   private static @Nullable String pendingMessage;

   private AutoGG() {
   }

   public static void onSystemMessage(final Component content) {
      if (!CastleClientBridge.getCastleBoolean("autoGG")) {
         return;
      }

      String text = content.getString().toLowerCase(Locale.ROOT);
      if (!isGameEnd(text)) {
         return;
      }

      long now = Util.getMillis();
      if (pending || now - lastSentAt < COOLDOWN_MS) {
         return;
      }

      String message = CastleClientBridge.getCastleString("autoGGMessage", "gg").trim();
      if (message.isEmpty()) {
         return;
      }
      if (message.length() > 256) {
         message = message.substring(0, 256);
      }

      double seconds = CastleClientBridge.getCastleNumber("autoGGDelay", 1.0);
      long delay = (long)(Math.max(0.0, Math.min(5.0, seconds)) * 1000.0);
      pending = true;
      pendingMessage = message;
      sendAt = now + delay;
   }

   public static void tick(final Minecraft minecraft) {
      Object connection = minecraft.getConnection();
      if (connection != lastConnection) {
         lastConnection = connection;
         pending = false;
         pendingMessage = null;
         lastSentAt = 0L;
      }

      if (!pending || pendingMessage == null) {
         return;
      }

      if (!CastleClientBridge.getCastleBoolean("autoGG")) {
         pending = false;
         pendingMessage = null;
         return;
      }

      if (Util.getMillis() < sendAt) {
         return;
      }

      ClientPacketListener listener = minecraft.getConnection();
      if (listener != null && minecraft.player != null) {
         listener.sendChat(pendingMessage);
         lastSentAt = Util.getMillis();
      }

      pending = false;
      pendingMessage = null;
   }

   private static boolean isGameEnd(final String text) {
      return text.contains("you won")
         || text.contains("you win")
         || text.contains("you lost")
         || text.contains("you lose")
         || text.contains("victory")
         || text.contains("defeat")
         || text.contains("game over")
         || text.contains("game ended")
         || text.contains("match ended")
         || text.contains("match over")
         || text.contains("round ended")
         || text.contains("round over")
         || text.contains("winner")
         || text.contains("1st place")
         || text.contains("first place");
   }
}
