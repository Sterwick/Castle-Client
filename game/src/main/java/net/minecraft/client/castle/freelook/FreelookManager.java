package net.minecraft.client.castle.freelook;

import com.mojang.blaze3d.platform.InputConstants;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Castle Client's Freelook mod, ported from Incari's Freelook:
 * the look key can hold or toggle, can switch to third-person back/front or stay
 * first-person, and can invert the vertical look. Mouse movement turns only the
 * camera while active; releasing returns to the player's normal view.
 */
public final class FreelookManager {

   public static final FreelookManager INSTANCE = new FreelookManager();
   public static final int DEFAULT_KEY = 342;

   private boolean active;
   private boolean toggled;
   private boolean lastKey;
   private boolean fresh;
   private float yaw;
   private float pitch;
   private CameraType before = CameraType.FIRST_PERSON;

   private FreelookManager() {
   }

   public boolean isActive() {
      return this.active;
   }

   public void tick(final Minecraft minecraft) {
      if (!CastleClientBridge.isFreelookEnabled()
         || minecraft.player == null
         || minecraft.level == null
         || minecraft.gui.screen() != null) {
         this.stop(minecraft);
         this.lastKey = false;
         return;
      }

      int key = CastleClientBridge.getCastleKeybind("freelook", DEFAULT_KEY);
      boolean down = key > 0 && InputConstants.isKeyDown(minecraft.getWindow(), key);
      boolean toggleMode = CastleClientBridge.getCastleFreelookMode() == 1;
      if (toggleMode) {
         if (down && !this.lastKey) {
            this.toggled = !this.toggled;
         }
      } else {
         this.toggled = false;
      }
      this.lastKey = down;

      boolean want = toggleMode ? this.toggled : down;
      if (want && !this.active) {
         this.start(minecraft);
      } else if (!want && this.active) {
         this.stop(minecraft);
      }
   }

   private void start(final Minecraft minecraft) {
      this.active = true;
      this.fresh = true;
      this.before = minecraft.options.getCameraType();
      CameraType view = switch (CastleClientBridge.getCastleFreelookView()) {
         case 1 -> CameraType.THIRD_PERSON_FRONT;
         case 2 -> CameraType.FIRST_PERSON;
         default -> CameraType.THIRD_PERSON_BACK;
      };
      if (view != this.before) {
         minecraft.options.setCameraType(view);
      }
   }

   private void stop(final Minecraft minecraft) {
      if (!this.active) {
         return;
      }
      this.active = false;
      this.toggled = false;
      this.fresh = false;
      if (minecraft.options.getCameraType() != this.before) {
         minecraft.options.setCameraType(this.before);
      }
   }

   /** Mouse deltas are consumed while looking. */
   public boolean turn(final double yaw, final double pitch) {
      if (!this.active) {
         return false;
      }
      this.yaw += (float)yaw;
      float vertical = CastleClientBridge.isCastleFreelookInvert() ? -(float)pitch : (float)pitch;
      this.pitch = Mth.clamp(this.pitch + vertical, -90.0F, 90.0F);
      return true;
   }

   /** Called after the camera has taken the player's rotation. */
   public void apply(final Camera camera) {
      if (!this.active) {
         return;
      }
      if (this.fresh) {
         this.yaw = camera.yRot();
         this.pitch = camera.xRot();
         this.fresh = false;
      }
      camera.setCastleRotation(this.yaw, this.pitch);
   }
}
