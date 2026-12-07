package net.minecraft.client.castle.tooltip;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * More Tooltips: appends durability, hunger/saturation, maximum stack size and
 * anvil repair cost to normal item tooltips. Each section can be turned off in
 * the mod card; advanced tooltips keep vanilla's own durability and stack lines
 * and only receive the extra food/repair lines.
 */
public final class MoreTooltips {

   private MoreTooltips() {
   }

   public static List<Component> append(final ItemStack stack, final List<Component> lines) {
      if (lines.isEmpty()
         || stack.isEmpty()
         || !CastleClientBridge.getCastleBoolean("moreTooltips")) {
         return lines;
      }

      Minecraft minecraft = Minecraft.getInstance();
      boolean advanced = minecraft.options != null && minecraft.options.advancedItemTooltips;
      List<Component> result = new ArrayList<>(lines);

      if (!advanced && CastleClientBridge.getCastleBoolean("moreTooltipsDurability") && stack.isDamageableItem()) {
         int max = stack.getMaxDamage();
         if (max > 0) {
            int remaining = Math.max(0, max - stack.getDamageValue());
            float ratio = (float)remaining / (float)max;
            ChatFormatting color = ratio > 0.5F ? ChatFormatting.GREEN : (ratio > 0.2F ? ChatFormatting.YELLOW : ChatFormatting.RED);
            result.add(
               Component.literal("Durability: ")
                  .withStyle(ChatFormatting.DARK_GRAY)
                  .append(Component.literal(remaining + " / " + max).withStyle(color))
            );
         }
      }

      FoodProperties food = stack.get(DataComponents.FOOD);
      if (food != null && food.nutrition() > 0 && CastleClientBridge.getCastleBoolean("moreTooltipsFood")) {
         result.add(
            Component.literal("Hunger: ")
               .withStyle(ChatFormatting.DARK_GRAY)
               .append(Component.literal(Integer.toString(food.nutrition())).withStyle(ChatFormatting.GOLD))
         );
         result.add(
            Component.literal("Saturation: ")
               .withStyle(ChatFormatting.DARK_GRAY)
               .append(Component.literal(String.format(Locale.ROOT, "%.1f", food.saturation())).withStyle(ChatFormatting.YELLOW))
         );
      }

      int maxStack = stack.getMaxStackSize();
      if (!advanced && maxStack > 1 && CastleClientBridge.getCastleBoolean("moreTooltipsStackSize")) {
         result.add(
            Component.literal("Max stack: ")
               .withStyle(ChatFormatting.DARK_GRAY)
               .append(Component.literal(Integer.toString(maxStack)).withStyle(ChatFormatting.GRAY))
         );
      }

      int repairCost = stack.getOrDefault(DataComponents.REPAIR_COST, 0);
      if (repairCost > 0 && CastleClientBridge.getCastleBoolean("moreTooltipsRepairCost")) {
         result.add(
            Component.literal("Repair cost: ")
               .withStyle(ChatFormatting.DARK_GRAY)
               .append(Component.literal(Integer.toString(repairCost)).withStyle(ChatFormatting.GRAY))
         );
      }

      return result;
   }
}
