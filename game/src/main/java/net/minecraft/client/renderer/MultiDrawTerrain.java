package net.minecraft.client.renderer;

/**
 * Whether the WebGL2 backend can draw terrain with {@code WEBGL_multi_draw} and the
 * draw-row shader variant. Set once when the backend is created; desktop backends
 * leave it false and keep the stock terrain pipelines.
 */
public final class MultiDrawTerrain {

   private static volatile boolean supported;

   private MultiDrawTerrain() {
   }

   public static void setSupported(final boolean value) {
      supported = value;
   }

   public static boolean supported() {
      return supported;
   }
}
