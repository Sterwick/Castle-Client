package net.minecraft.client.castle.cpvp;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;

/**
 * CPvP Mode: hides the particle burst an explosion leaves behind so crystal
 * fights stay readable. Only client-side particle spawns are skipped; block
 * damage, knockback, sounds and all server interaction are untouched.
 */
public final class CPvPMode {

   private CPvPMode() {
   }

   public static boolean hides(final ParticleOptions options) {
      return CastleClientBridge.getCastleBoolean("cpvpMode") && isExplosionParticle(options.getType());
   }

   private static boolean isExplosionParticle(final ParticleType<?> type) {
      return type == ParticleTypes.EXPLOSION_EMITTER
         || type == ParticleTypes.EXPLOSION
         || type == ParticleTypes.POOF
         || type == ParticleTypes.SMOKE
         || type == ParticleTypes.LARGE_SMOKE
         || type == ParticleTypes.WHITE_SMOKE
         || type == ParticleTypes.FLASH;
   }
}
