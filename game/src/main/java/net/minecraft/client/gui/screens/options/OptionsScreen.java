package net.minecraft.client.gui.screens.options;

import java.util.Objects;
import java.util.function.Supplier;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.packs.repository.PackRepository;
import org.jspecify.annotations.Nullable;

public class OptionsScreen extends Screen implements HasGamemasterPermissionReaction {
   private static final Component TITLE = Component.translatable("options.title");
   private static final Component SKIN_CUSTOMIZATION = Component.translatable("options.skinCustomisation");
   private static final Component SOUNDS = Component.translatable("options.sounds");
   private static final Component VIDEO = Component.translatable("options.video");
   public static final Component CONTROLS = Component.translatable("options.controls");
   private static final Component LANGUAGE = Component.translatable("options.language");
   private static final Component CHAT = Component.translatable("options.chat");
   private static final Component RESOURCEPACK = Component.translatable("options.resourcepack");
   private static final Component ACCESSIBILITY = Component.translatable("options.accessibility");
   private static final Component PERFORMANCE_MODE = Component.translatable("options.performanceMode");
   private static final Component SCREENSHOTS = Component.translatable("options.screenshots");
   private static final Component CREDITS_AND_ATTRIBUTION = Component.translatable("options.credits_and_attribution");
   private static final int COLUMNS = 2;
   private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, 61, 33);
   private final Screen lastScreen;
   private final Options options;
   private final boolean inWorld;
   private @Nullable Button performanceButton;
   // Castle Client: values replaced by Performance Mode, remembered for the session
   // so switching it off restores what the player had before.
   private static @Nullable PerformanceSnapshot performanceSnapshot;

   public OptionsScreen(final Screen lastScreen, final Options options, final boolean inWorld) {
      super(TITLE);
      this.lastScreen = lastScreen;
      this.options = options;
      this.inWorld = inWorld;
   }

   @Override
   protected void init() {
      LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(8));
      header.addChild(new StringWidget(TITLE, this.font), LayoutSettings::alignHorizontallyCenter);
      LinearLayout subHeader = header.addChild(LinearLayout.horizontal()).spacing(8);
      subHeader.addChild(this.options.fov().createButton(this.minecraft.options));
      if (this.inWorld) {
         subHeader.addChild(
            Button.builder(
                  Component.translatable("options.worldOptions.button"),
                  var1x -> this.minecraft.gui.setScreen(new WorldOptionsScreen(this, Objects.requireNonNull(this.minecraft.level)))
               )
               .build()
         );
      } else {
         subHeader.addChild(this.createOnlineButton());
      }

      GridLayout gridLayout = new GridLayout();
      gridLayout.defaultCellSetting().paddingHorizontal(4).paddingBottom(4).alignHorizontallyCenter();
      GridLayout.RowHelper helper = gridLayout.createRowHelper(2);
      helper.addChild(this.openScreenButton(SKIN_CUSTOMIZATION, () -> new SkinCustomizationScreen(this, this.options)));
      helper.addChild(this.openScreenButton(SOUNDS, () -> new SoundOptionsScreen(this, this.options)));
      helper.addChild(this.openScreenButton(VIDEO, () -> new VideoSettingsScreen(this, this.minecraft, this.options)));
      helper.addChild(this.openScreenButton(CONTROLS, () -> new ControlsScreen(this, this.options)));
      helper.addChild(this.openScreenButton(LANGUAGE, () -> new LanguageSelectScreen(this, this.options, this.minecraft.getLanguageManager())));
      helper.addChild(this.openScreenButton(CHAT, () -> new ChatOptionsScreen(this, this.options)));
      helper.addChild(
         this.openScreenButton(
            RESOURCEPACK,
            () -> new PackSelectionScreen(
               this.minecraft.getResourcePackRepository(),
               this::applyPacks,
               this.minecraft.getResourcePackDirectory(),
               Component.translatable("resourcePack.title")
            )
         )
      );
      helper.addChild(this.openScreenButton(ACCESSIBILITY, () -> new AccessibilityOptionsScreen(this, this.options)));
      helper.addChild(this.openScreenButton(CREDITS_AND_ATTRIBUTION, () -> new CreditsAndAttributionScreen(this)));
      // Castle Client: screenshot gallery replaces the old Performance Mode button.
      helper.addChild(Button.builder(SCREENSHOTS, button -> CastleClientBridge.openScreenshotManager()).build());
      this.layout.addToContents(gridLayout);
      this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).width(200).build());
      this.layout.visitWidgets(x$0 -> this.addRenderableWidget(x$0));
      this.repositionElements();
   }

   @Override
   protected void repositionElements() {
      this.layout.arrangeElements();
   }

   @Override
   public void onClose() {
      this.minecraft.gui.setScreen(this.lastScreen);
   }

   public Screen getLastScreen() {
      return this.lastScreen;
   }

   private void applyPacks(final PackRepository packRepository) {
      this.options.updateResourcePacks(packRepository);
      this.minecraft.gui.setScreen(this);
   }

   private LayoutElement createOnlineButton() {
      return Button.builder(Component.translatable("options.online"), var1 -> this.minecraft.gui.setScreen(new OnlineOptionsScreen(this, this.options)))
         .bounds(this.width / 2 + 5, this.height / 6 - 12 + 24, 150, 20)
         .build();
   }

   @Override
   public void removed() {
      this.options.save();
   }

   private Button openScreenButton(final Component message, final Supplier<Screen> screenToScreen) {
      return Button.builder(message, var2 -> this.minecraft.gui.setScreen(screenToScreen.get())).build();
   }

   private static Component performanceModeLabel(final boolean enabled) {
      return CommonComponents.optionStatus(PERFORMANCE_MODE, enabled);
   }

   /**
    * Castle Client: toggles Performance Mode. Turning it on snapshots the current
    * video settings and drops below the web FAST defaults (view distance 4 / sim 4);
    * turning it off puts the snapshot back.
    */
   private void togglePerformanceMode() {
      boolean enabling = !this.options.castlePerformanceMode().get();
      if (enabling) {
         if (performanceSnapshot == null) {
            performanceSnapshot = new PerformanceSnapshot(this.options);
         }
         this.applyPerformanceSettings();
         this.options.castlePerformanceMode().set(true);
         this.options.save();
         this.showPerformanceToast(Component.translatable("options.performanceMode.toast"));
      } else {
         if (performanceSnapshot != null) {
            performanceSnapshot.restore(this.options);
            performanceSnapshot = null;
         } else {
            // The toggle was left on across a restart, so there is no snapshot for
            // this session; fall back to the web FAST preset.
            this.options.applyGraphicsPreset(GraphicsPreset.FAST);
            this.options.graphicsPreset().set(GraphicsPreset.FAST);
         }
         this.options.castlePerformanceMode().set(false);
         this.options.save();
         this.showPerformanceToast(Component.translatable("options.performanceMode.toast.off"));
      }
      if (this.performanceButton != null) {
         this.performanceButton.setMessage(performanceModeLabel(enabling));
      }
   }

   private void applyPerformanceSettings() {
      this.options.renderDistance().set(2);
      this.options.simulationDistance().set(2);
      this.options.framerateLimit().set(60);
      this.options.mipmapLevels().set(0);
      this.options.textureFiltering().set(TextureFilteringMethod.NONE);
      this.options.maxAnisotropyBit().set(1);
      this.options.particles().set(ParticleStatus.MINIMAL);
      this.options.entityShadows().set(false);
      this.options.entityDistanceScaling().set(0.5);
      this.options.cloudStatus().set(CloudStatus.OFF);
      this.options.ambientOcclusion().set(false);
      this.options.biomeBlendRadius().set(0);
      this.options.cutoutLeaves().set(false);
      this.options.menuBackgroundBlurriness().set(2);
      this.options.graphicsPreset().set(GraphicsPreset.CUSTOM);
   }

   private void showPerformanceToast(final Component message) {
      SystemToast.add(this.minecraft.gui.toastManager(), new SystemToast.SystemToastId(), PERFORMANCE_MODE, message);
   }

   /** Session snapshot of every option Performance Mode overwrites. */
   private static final class PerformanceSnapshot {
      private final int renderDistance;
      private final int simulationDistance;
      private final int framerateLimit;
      private final int mipmapLevels;
      private final int maxAnisotropyBit;
      private final int biomeBlendRadius;
      private final int menuBackgroundBlurriness;
      private final double entityDistanceScaling;
      private final TextureFilteringMethod textureFiltering;
      private final ParticleStatus particles;
      private final CloudStatus cloudStatus;
      private final boolean ambientOcclusion;
      private final boolean entityShadows;
      private final boolean cutoutLeaves;
      private final GraphicsPreset preset;

      private PerformanceSnapshot(final Options options) {
         this.renderDistance = options.renderDistance().get();
         this.simulationDistance = options.simulationDistance().get();
         this.framerateLimit = options.framerateLimit().get();
         this.mipmapLevels = options.mipmapLevels().get();
         this.maxAnisotropyBit = options.maxAnisotropyBit().get();
         this.biomeBlendRadius = options.biomeBlendRadius().get();
         this.menuBackgroundBlurriness = options.menuBackgroundBlurriness().get();
         this.entityDistanceScaling = options.entityDistanceScaling().get();
         this.textureFiltering = options.textureFiltering().get();
         this.particles = options.particles().get();
         this.cloudStatus = options.cloudStatus().get();
         this.ambientOcclusion = options.ambientOcclusion().get();
         this.entityShadows = options.entityShadows().get();
         this.cutoutLeaves = options.cutoutLeaves().get();
         this.preset = options.graphicsPreset().get();
      }

      private void restore(final Options options) {
         options.renderDistance().set(this.renderDistance);
         options.simulationDistance().set(this.simulationDistance);
         options.framerateLimit().set(this.framerateLimit);
         options.mipmapLevels().set(this.mipmapLevels);
         options.maxAnisotropyBit().set(this.maxAnisotropyBit);
         options.biomeBlendRadius().set(this.biomeBlendRadius);
         options.menuBackgroundBlurriness().set(this.menuBackgroundBlurriness);
         options.entityDistanceScaling().set(this.entityDistanceScaling);
         options.textureFiltering().set(this.textureFiltering);
         options.particles().set(this.particles);
         options.cloudStatus().set(this.cloudStatus);
         options.ambientOcclusion().set(this.ambientOcclusion);
         options.entityShadows().set(this.entityShadows);
         options.cutoutLeaves().set(this.cutoutLeaves);
         if (this.preset == GraphicsPreset.FAST || this.preset == GraphicsPreset.FANCY || this.preset == GraphicsPreset.FABULOUS) {
            options.graphicsPreset().set(this.preset);
         }
      }
   }

   @Override
   public void onGamemasterPermissionChanged(final boolean hasGamemasterPermission) {
      this.minecraft.gui.setScreen(new OptionsScreen(this.lastScreen, this.minecraft.options, true));
   }
}
