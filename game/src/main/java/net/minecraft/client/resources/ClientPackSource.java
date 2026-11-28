package net.minecraft.client.resources;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.VanillaPackResourcesBuilder;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.jspecify.annotations.Nullable;

public class ClientPackSource extends BuiltInPackSource {
   private static final PackMetadataSection VERSION_METADATA_SECTION = new PackMetadataSection(
      Component.translatable("resourcePack.vanilla.description"), SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES).minorRange()
   );
   private static final ResourceMetadata BUILT_IN_METADATA = ResourceMetadata.of(PackMetadataSection.CLIENT_TYPE, VERSION_METADATA_SECTION);
   public static final String HIGH_CONTRAST_PACK = "high_contrast";
   private static final Map<String, Component> SPECIAL_PACK_NAMES = Map.of(
      "programmer_art", Component.translatable("resourcePack.programmer_art.name"), "high_contrast", Component.translatable("resourcePack.high_contrast.name")
   );
   private static final PackLocationInfo VANILLA_PACK_INFO = new PackLocationInfo(
      "vanilla", Component.translatable("resourcePack.vanilla.name"), PackSource.BUILT_IN, Optional.of(CORE_PACK_INFO)
   );
   private static final PackSelectionConfig VANILLA_SELECTION_CONFIG = new PackSelectionConfig(true, Pack.Position.BOTTOM, false);
   private static final PackSelectionConfig BUILT_IN_SELECTION_CONFIG = new PackSelectionConfig(false, Pack.Position.TOP, false);
   private static final Identifier PACKS_DIR = Identifier.withDefaultNamespace("resourcepacks");
   private final @Nullable Path externalAssetDir;

   public ClientPackSource(final Path externalAssetSource, final DirectoryValidator validator) {
      super(PackType.CLIENT_RESOURCES, createVanillaPackSource(externalAssetSource), PACKS_DIR, validator);
      this.externalAssetDir = this.findExplodedAssetPacks(externalAssetSource);
   }

   private static PackLocationInfo createBuiltInPackLocation(final String id, final Component title) {
      return new PackLocationInfo(id, title, PackSource.BUILT_IN, Optional.of(KnownPack.vanilla(id)));
   }

   private @Nullable Path findExplodedAssetPacks(final Path externalAssetSource) {
      if (SharedConstants.IS_RUNNING_IN_IDE && externalAssetSource.getFileSystem() == FileSystems.getDefault()) {
         Path devAssetDir = externalAssetSource.getParent().resolve("resourcepacks");
         if (Files.isDirectory(devAssetDir)) {
            return devAssetDir;
         }
      }

      return null;
   }

   private static VanillaPackResources createVanillaPackSource(final Path externalAssetRoot) {
      // Eagler 26.2 Phase 3.3b: on web the classpath .mcassetsroot probe finds
      // nothing (TeaVM bundles no resources) — serve the built-in pack from the
      // in-RAM EPK asset map instead. Desktop leaves the supplier null.
      if (net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()
            && net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.webAssetMapSupplier != null) {
         java.util.Map<String, byte[]> assets = net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.webAssetMapSupplier.get();
         return new net.lax1dude.eaglercraft.v1_8.minecraft.EaglerEPKPackResources(
            VANILLA_PACK_INFO, BUILT_IN_METADATA,
            net.lax1dude.eaglercraft.v1_8.minecraft.EaglerEPKPackResources.discoverNamespaces(
               PackType.CLIENT_RESOURCES, java.util.Set.of("minecraft", "realms", "eagler"), assets), assets);
      }
      VanillaPackResourcesBuilder builder = new VanillaPackResourcesBuilder()
         .setMetadata(BUILT_IN_METADATA)
         .exposeNamespace("minecraft", "realms");
      if (net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()) {
         builder.exposeNamespace("eagler");
      }
      return builder
         .applyDevelopmentConfig()
         .pushJarResources()
         .pushAssetPath(PackType.CLIENT_RESOURCES, externalAssetRoot)
         .build(VANILLA_PACK_INFO);
   }

   @Override
   protected Component getPackTitle(final String id) {
      Component title = SPECIAL_PACK_NAMES.get(id);
      return title != null ? title : Component.literal(id);
   }

   @Override
   protected @Nullable Pack createVanillaPack(final PackResources resources) {
      return Pack.readMetaAndCreate(VANILLA_PACK_INFO, fixedResources(resources), PackType.CLIENT_RESOURCES, VANILLA_SELECTION_CONFIG);
   }

   @Override
   protected @Nullable Pack createBuiltinPack(final String id, final Pack.ResourcesSupplier resources, final Component name) {
      return Pack.readMetaAndCreate(createBuiltInPackLocation(id, name), resources, PackType.CLIENT_RESOURCES, BUILT_IN_SELECTION_CONFIG);
   }

   @Override
   protected void populatePackList(final BiConsumer<String, Function<String, Pack>> discoveredPacks) {
      super.populatePackList(discoveredPacks);
      if (this.externalAssetDir != null) {
         this.discoverPacksInPath(this.externalAssetDir, discoveredPacks);
      }
      this.populateBundledLightweightShaders(discoveredPacks);
   }

   /**
    * Castle Client: expose the bundled ReShaded pack as a normal built-in
    * resource pack under the id {@code reshaded}. The Lightweight Shaders mod
    * only adds/removes this id from the selected pack list, so the normal
    * resource reload path (and the normal Resource Packs screen) still owns it.
    *
    * <p>The files are unzipped into {@code reshaded/} under the asset EPK rather
    * than kept as a zip because the web pack reader cannot open nested archives.
    */
   private void populateBundledLightweightShaders(
         final BiConsumer<String, Function<String, Pack>> discoveredPacks) {
      if (!net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()
            || net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.webAssetMapSupplier == null) {
         return;
      }
      Map<String, byte[]> all = net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.webAssetMapSupplier.get();
      if (all == null || !all.containsKey("reshaded/pack.mcmeta")) {
         return;
      }
      final String prefix = "reshaded/";
      Map<String, byte[]> packAssets = new HashMap<>();
      for (Map.Entry<String, byte[]> entry : all.entrySet()) {
         if (entry.getKey().startsWith(prefix)) {
            packAssets.put(entry.getKey().substring(prefix.length()), entry.getValue());
         }
      }
      Set<String> namespaces = net.lax1dude.eaglercraft.v1_8.minecraft.EaglerEPKPackResources
         .discoverNamespaces(PackType.CLIENT_RESOURCES,
            Set.of("minecraft", "sodium", "sodiumcoreshadersupport"), packAssets);
      PackLocationInfo location = new PackLocationInfo("reshaded",
         Component.literal("Lightweight Shaders"), PackSource.BUILT_IN, Optional.empty());
      final net.lax1dude.eaglercraft.v1_8.minecraft.EaglerEPKPackResources resources =
         new net.lax1dude.eaglercraft.v1_8.minecraft.EaglerEPKPackResources(
            location, BUILT_IN_METADATA, namespaces, packAssets);
      discoveredPacks.accept("reshaded", id -> Pack.readMetaAndCreate(location,
         fixedResources(resources), PackType.CLIENT_RESOURCES, BUILT_IN_SELECTION_CONFIG));
   }
}
