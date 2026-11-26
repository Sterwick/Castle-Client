package net.minecraft.client.castle.killfeed;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Castle Client: always-on kill message. A player we hit shortly before their
 * death shows {@code KILL! <name>} above the hotbar for three seconds, with the
 * word KILL in a red gradient and the victim's name in grey. A newer kill in
 * that window replaces the current message.
 */
public final class KillFeed {

   private static final long KILL_WINDOW_MS = 10000L;
   private static final long SHOW_MS = 3000L;
   private static final long FADE_MS = 750L;
   private static final int HOTBAR_Y_OFFSET = 50;

   private static final Map<UUID, Long> attackedAt = new HashMap<>();
   private static @Nullable Level lastLevel;
   private static @Nullable Component message;
   private static long shownAt;

   private KillFeed() {
   }

   public static void onAttack(final Entity target, final Player attacker) {
      if (!CastleClientBridge.getCastleBoolean("killMessage")) {
         return;
      }

      if (target instanceof Player victim
         && victim != attacker
         && victim.isAlive()) {
         attackedAt.put(victim.getUUID(), Util.getMillis());
      }
   }

   public static void tick(final Minecraft minecraft) {
      if (!CastleClientBridge.getCastleBoolean("killMessage")) {
         attackedAt.clear();
         message = null;
         shownAt = 0L;
         return;
      }

      Level level = minecraft.level;
      if (level != lastLevel) {
         lastLevel = level;
         attackedAt.clear();
         message = null;
         shownAt = 0L;
         return;
      }

      if (level == null || minecraft.player == null) {
         attackedAt.clear();
         return;
      }

      long now = Util.getMillis();

      for (Player player : level.players()) {
         if (player == minecraft.player || !player.isDeadOrDying()) {
            continue;
         }

         Long hitAt = attackedAt.remove(player.getUUID());
         if (hitAt != null && now - hitAt <= KILL_WINDOW_MS) {
            show(player.getGameProfile().name(), now);
         }
      }

      Iterator<Map.Entry<UUID, Long>> iterator = attackedAt.entrySet().iterator();
      while (iterator.hasNext()) {
         if (now - iterator.next().getValue() > KILL_WINDOW_MS) {
            iterator.remove();
         }
      }
   }

   private static void show(final String playerName, final long now) {
      message = Component.empty()
         .append(colored("K", 0xFF6666))
         .append(colored("IL", 0xE64444))
         .append(colored("L! ", 0xE2164C))
         .append(Component.literal(playerName).withStyle(ChatFormatting.GRAY));
      shownAt = now;
   }

   private static MutableComponent colored(final String text, final int rgb) {
      return Component.literal(text).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)).withBold(true));
   }

   public static void extractHud(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.getCastleBoolean("killMessage") || message == null) {
         return;
      }

      long elapsed = Util.getMillis() - shownAt;
      if (elapsed >= SHOW_MS) {
         message = null;
         return;
      }

      int alpha = 255;
      if (elapsed > SHOW_MS - FADE_MS) {
         alpha = (int)((SHOW_MS - elapsed) * 255L / FADE_MS);
      }

      Font font = Minecraft.getInstance().font;
      int x = (graphics.guiWidth() - font.width(message)) / 2;
      int y = graphics.guiHeight() - HOTBAR_Y_OFFSET;
      graphics.text(font, message, x, y, alpha << 24 | 0xFFFFFF, true);
   }
}
