package net.minecraft.client.castle.elytra;

import com.mojang.blaze3d.platform.InputConstants;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Elytra Pitch: a configurable pitch HUD for elytra flight, ported from the
 * Elytra Pitch mod. Optional keybinds toggle the HUD, lock the pitch and snap to
 * the configured ascend/descend/glide angles.
 */
public final class ElytraPitch {

   public static final ElytraPitch INSTANCE = new ElytraPitch();

   private static final int TOGGLE_HUD_DEFAULT = 72; // H

   private boolean hudVisible = true;
   private boolean pitchLocked;
   private boolean inFlight;
   private float lockedPitch;
   private boolean lastToggleHud;
   private boolean lastToggleLock;
   private boolean lastSnapAscend;
   private boolean lastSnapDescend;
   private boolean lastSnapGlide;

   private ElytraPitch() {
   }

   public void tick(final Minecraft minecraft) {
      if (!CastleClientBridge.getCastleBoolean("elytraPitch")) {
         this.pitchLocked = false;
         this.inFlight = false;
         this.lastToggleHud = this.lastToggleLock = false;
         this.lastSnapAscend = this.lastSnapDescend = this.lastSnapGlide = false;
         return;
      }

      LocalPlayer player = minecraft.player;
      if (player == null) {
         return;
      }

      boolean toggleHud = keyDown(minecraft, "elytraPitch.toggleHud", TOGGLE_HUD_DEFAULT);
      if (toggleHud && !this.lastToggleHud) {
         this.hudVisible = !this.hudVisible;
      }
      this.lastToggleHud = toggleHud;

      boolean toggleLock = keyDown(minecraft, "elytraPitch.lock", 0);
      if (toggleLock && !this.lastToggleLock) {
         this.pitchLocked = !this.pitchLocked;
         if (this.pitchLocked) {
            this.lockedPitch = player.getXRot();
         }
      }
      this.lastToggleLock = toggleLock;

      boolean snapAscend = keyDown(minecraft, "elytraPitch.snapAscend", 0);
      if (snapAscend && !this.lastSnapAscend && player.isFallFlying()) {
         this.snap(player, angle("elytraPitchAscend", -40.0F));
      }
      this.lastSnapAscend = snapAscend;

      boolean snapDescend = keyDown(minecraft, "elytraPitch.snapDescend", 0);
      if (snapDescend && !this.lastSnapDescend && player.isFallFlying()) {
         this.snap(player, angle("elytraPitchDescend", 40.0F));
      }
      this.lastSnapDescend = snapDescend;

      boolean snapGlide = keyDown(minecraft, "elytraPitch.snapGlide", 0);
      if (snapGlide && !this.lastSnapGlide && player.isFallFlying()) {
         this.snap(player, angle("elytraPitchGlide", 0.0F));
      }
      this.lastSnapGlide = snapGlide;

      if (this.pitchLocked && player.isFallFlying()) {
         if (!this.inFlight) {
            this.inFlight = true;
            this.lockedPitch = player.getXRot();
         }
         player.setXRot(this.lockedPitch);
      } else if (!player.isFallFlying()) {
         this.inFlight = false;
      }
   }

   private void snap(final LocalPlayer player, final float pitch) {
      if (this.pitchLocked) {
         this.lockedPitch = pitch;
      } else {
         player.setXRot(pitch);
      }
   }

   public void extractHud(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.getCastleBoolean("elytraPitch") || !this.hudVisible) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      LocalPlayer player = minecraft.player;
      if (player == null || !player.isFallFlying()) {
         return;
      }

      int position = (int)CastleClientBridge.getCastleNumber("elytraPitchPosition", 0.0);
      boolean optimalIndicator = CastleClientBridge.getCastleBoolean("elytraPitchOptimal");
      boolean shadow = CastleClientBridge.getCastleBoolean("elytraPitchShadow");
      String delimiter = CastleClientBridge.getCastleString("elytraPitchDelimiter", "");
      String separator = delimiter.isEmpty() ? " " : " " + delimiter + " ";
      int textColor = (int)CastleClientBridge.getCastleNumber("elytraPitchColor", 0xFFFFFFFF);
      if ((textColor & 0xFF000000) == 0) {
         textColor |= 0xFF000000;
      }

      int pitch = Math.round(player.getXRot());
      StringBuilder text = new StringBuilder();
      text.append(pitch).append('°');
      if (this.pitchLocked) {
         text.insert(0, '(').append(')');
      }
      if (CastleClientBridge.getCastleBoolean("elytraPitchYaw")) {
         text.append(separator).append(Math.round(Mth.wrapDegrees(player.getYRot()))).append('°');
      }
      if (CastleClientBridge.getCastleBoolean("elytraPitchAltitude")) {
         text.append(separator).append(player.getBlockY() - player.level().getSeaLevel()).append('m');
      }
      if (CastleClientBridge.getCastleBoolean("elytraPitchSpeed")) {
         text.append(separator).append(Math.round(player.getDeltaMovement().length() * 20.0)).append("m/s");
      }
      if (CastleClientBridge.getCastleBoolean("elytraPitchDirection")) {
         text.append(separator).append(player.getDirection().getName().substring(0, 1).toUpperCase());
      }

      ItemStack elytra = player.getItemBySlot(EquipmentSlot.CHEST);
      boolean hasElytra = elytra.is(Items.ELYTRA);
      if (hasElytra && CastleClientBridge.getCastleBoolean("elytraPitchDurability")) {
         int max = elytra.getMaxDamage();
         if (max > 0) {
            if (CastleClientBridge.getCastleBoolean("elytraPitchDurabilityPercent")) {
               text.append(separator).append(String.format(java.util.Locale.ROOT, "%.1f%%", (max - elytra.getDamageValue()) * 100.0F / max));
            } else {
               text.append(separator).append('-').append(elytra.getDamageValue());
            }
         }
      }

      float ascend = angle("elytraPitchAscend", -40.0F);
      float descend = angle("elytraPitchDescend", 40.0F);
      int indicatorWidth = (int)CastleClientBridge.getCastleNumber("elytraPitchIndicatorWidth", 5.0);
      float optimal = pitch > 0 ? descend : ascend;
      if (optimalIndicator && Math.abs(Math.abs(pitch) - Math.abs(optimal)) <= indicatorWidth) {
         text.insert(0, "[ ").append(" ]");
      }

      String label = text.toString();
      int width = minecraft.font.width(label);
      int lineHeight = minecraft.font.lineHeight;
      int x = (graphics.guiWidth() - width) / 2;
      int y = switch (position) {
         case 1 -> graphics.guiHeight() / 2 - lineHeight * 5;
         case 2 -> lineHeight * 5;
         default -> graphics.guiHeight() - lineHeight * 10;
      };

      if (hasElytra && CastleClientBridge.getCastleBoolean("elytraPitchItem")) {
         graphics.item(elytra, (graphics.guiWidth() - 16) / 2, y - 16);
      }
      if (shadow) {
         graphics.text(minecraft.font, label, x, y, textColor, true);
      } else {
         graphics.text(minecraft.font, label, x, y, textColor, false);
      }
   }

   private static float angle(final String key, final float fallback) {
      return (float)CastleClientBridge.getCastleNumber(key, fallback);
   }

   private static boolean keyDown(final Minecraft minecraft, final String action, final int fallback) {
      int key = CastleClientBridge.getCastleKeybind(action, fallback);
      return key > 0 && InputConstants.isKeyDown(minecraft.getWindow(), key);
   }
}
