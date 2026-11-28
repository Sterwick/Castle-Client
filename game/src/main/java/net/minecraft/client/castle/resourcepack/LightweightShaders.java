package net.minecraft.client.castle.resourcepack;

import java.util.LinkedHashSet;
import java.util.Set;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;

/**
 * Castle Client: the Lightweight Shaders mod is a thin switch for the bundled
 * ReShaded resource pack. It does not edit shaders itself; it selects or clears
 * the {@code reshaded} built-in pack and lets Minecraft's normal resource-pack
 * reload apply it.
 */
public final class LightweightShaders {

   public static final String PACK_ID = "reshaded";
   private static boolean initialized;
   private static boolean lastState;

   private LightweightShaders() {
   }

   public static void tick(final Minecraft minecraft) {
      PackRepository repository = minecraft.getResourcePackRepository();
      // Keep retrying until the bundled pack has been discovered; the first
      // ticks can run before the asset EPK has been indexed.
      if (repository.getPack(PACK_ID) == null) {
         return;
      }

      boolean enabled = CastleClientBridge.getCastleBoolean("lightweightShaders");
      boolean first = !initialized;
      if (!first && enabled == lastState) {
         return;
      }
      initialized = true;
      lastState = enabled;

      Set<String> selected = new LinkedHashSet<>(repository.getSelectedIds());
      boolean changed = enabled ? selected.add(PACK_ID) : selected.remove(PACK_ID);
      if (!changed && !first) {
         return;
      }
      if (!changed) {
         return;
      }
      repository.setSelected(selected);
      minecraft.options.updateResourcePacks(repository);
   }
}
