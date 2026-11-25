package net.minecraft.client.gui.screens.inventory.tooltip;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Castle Client: Shulker Tooltips. Shows the full 9x3 shulker box grid inside
 * the item tooltip, using the vanilla container component. Slots are drawn with
 * plain fills so the component does not depend on any extra textures.
 */
public class ClientShulkerTooltip implements ClientTooltipComponent {
   private static final int COLUMNS = 9;
   private static final int ROWS = 3;
   private static final int SLOTS = COLUMNS * ROWS;
   private static final int SLOT_SIZE = 18;
   private static final int PADDING = 2;
   private static final int CONTENT_WIDTH = COLUMNS * SLOT_SIZE;
   private static final int SLOT_BACKGROUND = 0xFF1B1B1B;
   private static final int SLOT_BORDER = 0xFF3C3C3C;

   private final NonNullList<ItemStack> slots;
   private final boolean empty;

   public ClientShulkerTooltip(final ItemContainerContents contents) {
      this.slots = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
      contents.copyInto(this.slots);
      boolean isEmpty = true;

      for (ItemStack slot : this.slots) {
         if (!slot.isEmpty()) {
            isEmpty = false;
            break;
         }
      }

      this.empty = isEmpty;
   }

   @Override
   public int getHeight(final Font font) {
      return this.empty ? font.lineHeight : ROWS * SLOT_SIZE + PADDING * 2;
   }

   @Override
   public int getWidth(final Font font) {
      return this.empty ? font.width("Empty") : CONTENT_WIDTH + PADDING * 2;
   }

   @Override
   public void extractImage(final Font font, final int x, final int y, final int w, final int h, final GuiGraphicsExtractor graphics) {
      if (this.empty) {
         graphics.text(font, "Empty", x + (w - font.width("Empty")) / 2, y, 0xFFAAAAAA, false);
         return;
      }

      int left = x + Math.max(PADDING, (w - CONTENT_WIDTH) / 2);
      int top = y + PADDING;

      for (int slot = 0; slot < SLOTS; slot++) {
         int slotX = left + slot % COLUMNS * SLOT_SIZE;
         int slotY = top + slot / COLUMNS * SLOT_SIZE;

         graphics.fill(slotX, slotY, slotX + SLOT_SIZE, slotY + SLOT_SIZE, SLOT_BACKGROUND);
         graphics.fill(slotX, slotY, slotX + SLOT_SIZE, slotY + 1, SLOT_BORDER);
         graphics.fill(slotX, slotY, slotX + 1, slotY + SLOT_SIZE, SLOT_BORDER);

         ItemStack stack = this.slots.get(slot);
         if (!stack.isEmpty()) {
            graphics.item(stack, slotX + 1, slotY + 1, slot);
            graphics.itemDecorations(font, stack, slotX + 1, slotY + 1);
         }
      }
   }
}
