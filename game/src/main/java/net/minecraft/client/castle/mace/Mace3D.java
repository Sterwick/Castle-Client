package net.minecraft.client.castle.mace;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 3D Mace: when enabled, maces resolve to the Castle item model that uses the
 * Blockbench mace model in hand and keeps the vanilla model in GUI, ground and
 * item-frame contexts. The model is baked with the normal resources; only the
 * resolver's choice changes at runtime.
 */
public final class Mace3D {

   public static final Identifier MODEL = Identifier.fromNamespaceAndPath("castle", "mace_3d");

   private Mace3D() {
   }

   public static boolean applies(final ItemStack stack) {
      return stack.is(Items.MACE) && CastleClientBridge.getCastleBoolean("mace3d");
   }
}
