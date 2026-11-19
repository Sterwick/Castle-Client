package net.minecraft.world.inventory.tooltip;

import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Castle Client: backs the Shulker Tooltips mod. The contents are the vanilla
 * {@code minecraft:container} component, so this is purely a display concern.
 */
public record ShulkerTooltip(ItemContainerContents contents) implements TooltipComponent {
}
