package net.minecraft.client.castle.combo;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Client-side consecutive-hit counter, reset after a short pause or a world change. */
public final class ComboCounter {

   private static final long RESET_AFTER_MILLIS = 2500L;
   private static int count;
   private static long lastHitAt;
   private static @Nullable Level lastLevel;

   private ComboCounter() {
   }

   public static void onAttack(final Entity target) {
      if (!target.isAlive()) {
         return;
      }
      count++;
      lastHitAt = Util.getMillis();
   }

   public static void tick(final Minecraft minecraft) {
      Level level = minecraft.level;
      if (level != lastLevel) {
         lastLevel = level;
         count = 0;
         lastHitAt = 0L;
      } else if (count > 0 && Util.getMillis() - lastHitAt > RESET_AFTER_MILLIS) {
         count = 0;
      }
   }

   public static int count() {
      return count;
   }
}
