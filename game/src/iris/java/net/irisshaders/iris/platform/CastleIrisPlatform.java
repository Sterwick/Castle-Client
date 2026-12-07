package net.irisshaders.iris.platform;

import java.nio.file.Path;
import java.nio.file.Paths;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** Castle Client platform bridge for the vendored Iris runtime. */
public final class CastleIrisPlatform implements IrisPlatformHelpers {
   private static final Path GAME_DIR = Paths
         .get(System.getProperty("castle.iris.gameDir", ".")).toAbsolutePath().normalize();
   private static final Path CONFIG_DIR = Paths
         .get(System.getProperty("castle.iris.configDir", GAME_DIR.toString())).toAbsolutePath().normalize();

   @Override
   public boolean isModLoaded(final String modId) {
      return false;
   }

   @Override
   public String getVersion() {
      return "1.11.4+castle";
   }

   @Override
   public boolean isDevelopmentEnvironment() {
      return false;
   }

   @Override
   public Path getGameDir() {
      return GAME_DIR;
   }

   @Override
   public Path getConfigDir() {
      return CONFIG_DIR;
   }

   @Override
   public int compareVersions(final String currentVersion, final String semanticVersion) {
      return compareParts(currentVersion, semanticVersion);
   }

   @Override
   public KeyMapping registerKeyBinding(final KeyMapping keyMapping) {
      return keyMapping;
   }

   @Override
   public boolean useELS() {
      return false;
   }

   @Override
   public BlockState getBlockAppearance(final BlockAndTintGetter level, final BlockState state,
         final Direction cullFace, final BlockPos pos) {
      return state;
   }

   private static int compareParts(final String a, final String b) {
      String[] left = a.split("[.\\-+]");
      String[] right = b.split("[.\\-+]");
      int length = Math.max(left.length, right.length);
      for (int i = 0; i < length; i++) {
         String l = i < left.length ? left[i] : "0";
         String r = i < right.length ? right[i] : "0";
         int result;
         try {
            result = Integer.compare(Integer.parseInt(l), Integer.parseInt(r));
         } catch (NumberFormatException ignored) {
            result = l.compareToIgnoreCase(r);
         }
         if (result != 0) {
            return result;
         }
      }
      return 0;
   }
}
