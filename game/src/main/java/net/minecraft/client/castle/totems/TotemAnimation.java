package net.minecraft.client.castle.totems;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Better Totems: the totem-of-undying activation item uses a configurable size
 * and opacity. The activation is the only FIXED-context totem rendered by the
 * game, so held/framed totems keep the vanilla path.
 */
public final class TotemAnimation {

   private static boolean active;
   private static float alpha = 1.0F;
   private static float size = 1.0F;

   private TotemAnimation() {
   }

   /** Called from the activation animation's tick, before the item is submitted. */
   public static void tick(final boolean playing) {
      boolean enabled = CastleClientBridge.getCastleBoolean("betterTotems");
      active = playing && enabled;
      if (active) {
         alpha = Mth.clamp((float)CastleClientBridge.getCastleNumber("betterTotemsOpacity", 0.7), 0.1F, 1.0F);
         size = Mth.clamp((float)CastleClientBridge.getCastleNumber("betterTotemsSize", 0.75), 0.25F, 1.5F);
      } else {
         alpha = 1.0F;
         size = 1.0F;
      }
   }

   public static boolean applies(final ItemDisplayContext context, final BakedQuad quad) {
      if (!active || context != ItemDisplayContext.FIXED) {
         return false;
      }
      return quad.materialInfo().sprite().contents().name().getPath().equals("item/totem_of_undying");
   }

   public static float alpha() {
      return alpha;
   }

   public static float size() {
      return size;
   }
}
