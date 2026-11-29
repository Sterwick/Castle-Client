package net.minecraft.client.gui.screens;

import com.mojang.authlib.minecraft.BanDetails;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommonButtons;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Panorama;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.quickplay.QuickPlay;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public class TitleScreen extends Screen {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final Component TITLE = Component.translatable("narrator.screen.title");
   private static final Component COPYRIGHT_TEXT = Component.translatable("title.credits");
   private static final String DEMO_LEVEL_ID = "Demo_World";
   private @Nullable SplashRenderer splash;
   private boolean fading;
   private long fadeInStart;
   private final LogoRenderer logoRenderer;
   private int menuX;
   private int logoX;
   private int logoY;
   private int panelX;
   private int panelY;
   private static final int MENU_WIDTH = 200;
   private static final int PANEL_WIDTH = 200;
   private static final int PANEL_HEIGHT = 250;

   public TitleScreen() {
      this(false);
   }

   public TitleScreen(final boolean fading) {
      this(fading, null);
   }

   public TitleScreen(final boolean fading, final @Nullable LogoRenderer logoRenderer) {
      super(TITLE);
      this.fading = fading;
      this.logoRenderer = Objects.requireNonNullElseGet(logoRenderer, () -> new LogoRenderer(false));
      this.minecraft.gameRenderer.panorama().startSpin();
   }

   public static void registerTextures(final TextureManager textureManager) {
      textureManager.registerForNextReload(LogoRenderer.CASTLE_LOGO);
      textureManager.registerForNextReload(Panorama.PANORAMA_OVERLAY);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public boolean shouldCloseOnEsc() {
      return false;
   }

   @Override
   protected void init() {
      if (this.splash == null) {
         this.splash = this.minecraft.gui.splashManager().getSplash();
      }

      int copyrightWidth = this.font.width(COPYRIGHT_TEXT);
      int copyrightX = this.width - copyrightWidth - 2;
      int spacing = 24;
      int totalWidth = MENU_WIDTH + 64 + PANEL_WIDTH;
      this.menuX = Math.max(8, this.width / 2 - totalWidth / 2);
      this.panelX = this.menuX + MENU_WIDTH + 64;
      this.panelY = Math.max(24, this.height / 2 - PANEL_HEIGHT / 2);
      this.logoX = this.menuX + MENU_WIDTH / 2 - LogoRenderer.LOGO_WIDTH / 2;
      this.logoY = Math.max(20, this.height / 4 - 20);
      int topPos = this.height / 4 + 100;
      boolean liteMode = net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.liteModeEnabled;
      boolean demoMode = !liteMode && this.minecraft.isDemo();
      if (demoMode) {
         topPos = this.createDemoMenuOptions(topPos, 24);
      } else {
         topPos = this.createNormalMenuOptions(topPos, 24, liteMode);
      }

      // Top-right utility icons, as in the reformatted title screen.
      int iconY = 6;
      int iconX = this.width - 3 * 20 - 2 * 4 - 4;
      if (!demoMode) {
         SpriteIconButton profile = this.addRenderableWidget(
            CommonButtons.profile(
               20,
               var1x -> this.minecraft.gui.setScreen(new net.lax1dude.eaglercraft.v1_8.profile.EaglerProfileScreen26(this)),
               true
            )
         );
         profile.setPosition(iconX, iconY);
         iconX += 24;
      }
      SpriteIconButton language = this.addRenderableWidget(
         CommonButtons.language(
            20, var1x -> this.minecraft.gui.setScreen(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager())), true
         )
      );
      language.setPosition(iconX, iconY);
      iconX += 24;
      SpriteIconButton accessibility = this.addRenderableWidget(
         CommonButtons.accessibility(20, var1x -> this.minecraft.gui.setScreen(new AccessibilityOptionsScreen(this, this.minecraft.options)), true)
      );
      accessibility.setPosition(iconX, iconY);

      int optionsY = topPos + spacing; // below the Mods row
      this.addRenderableWidget(
         Button.builder(Component.translatable("menu.options"),
            var1x -> this.minecraft.gui.setScreen(new OptionsScreen(this, this.minecraft.options, false)))
            .bounds(this.menuX, optionsY, MENU_WIDTH, 20).build()
      );
      boolean eaglerHosted = net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive();
      if (!eaglerHosted) {
         this.addRenderableWidget(
            Button.builder(Component.translatable("menu.quit"), var1x -> this.minecraft.stop())
               .bounds(this.menuX, optionsY + spacing, MENU_WIDTH, 20).build()
         );
      }

      // Right-hand profile showcase.
      int skinX = this.panelX + (PANEL_WIDTH - 76) / 2;
      int skinY = this.panelY + 22;
      this.addRenderableWidget(new net.lax1dude.eaglercraft.v1_8.profile.EaglerCapedSkinWidget26(
         76, 126, this.minecraft.getEntityModels(),
         net.lax1dude.eaglercraft.v1_8.profile.EaglerProfile::getPlayerSkin,
         net.lax1dude.eaglercraft.v1_8.profile.EaglerProfile::getActiveCapeResourceLocation,
         true
      )).setPosition(skinX, skinY);
      int profileButtonY = this.panelY + 176;
      this.addRenderableWidget(
         Button.builder(Component.literal("Edit Profile"),
            var1x -> this.minecraft.gui.setScreen(new net.lax1dude.eaglercraft.v1_8.profile.EaglerProfileScreen26(this)))
            .bounds(this.panelX + 20, profileButtonY, PANEL_WIDTH - 40, 20).build()
      );
      this.addRenderableWidget(
         Button.builder(Component.literal("Credits"), var1x -> {
            if (eaglerHosted) {
               this.minecraft.gui.setScreen(new EaglerCreditsScreen(this));
            } else {
               this.minecraft.gui.setScreen(new CreditsAndAttributionScreen(this));
            }
         }).bounds(this.panelX + 20, profileButtonY + 26, PANEL_WIDTH - 40, 20).build()
      );
      this.addRenderableWidget(
         new PlainTextButton(
            copyrightX,
            this.height - 10,
            copyrightWidth,
            10,
            COPYRIGHT_TEXT,
            var1x -> this.minecraft.gui.setScreen(new CreditsAndAttributionScreen(this)),
            this.font
         )
      );
      // Keep the title screen cold. A stopped integrated-server worker owns a
      // private Wasm-GC heap, and starting fresh mesh workers here immediately
      // after Save and Quit defeats deterministic world teardown. The selected
      // play mode starts only the workers it actually needs below.
      // Eagler headless autotest: __eaglerAutoTest='sp' (set by a CDP probe before boot)
      // auto-creates a world to validate the integrated-server path without UI input.
      // Use a NORMAL world (openFresh), not the FLAT testWorld — a flat world skips
      // structure/feature generation and so does NOT exercise the gen steps that a real
      // player's normal world hits (e.g. the gap #14 chunk-gen crash).
      String startupServer = this.minecraft.gui.screen() == this ? pendingStartupServer() : null;
      if (startupServer != null) {
         this.minecraft.execute(() -> {
            if (this.minecraft.gui.screen() == this && consumeStartupServer(startupServer)) {
               QuickPlay.connectStartupServer(this.minecraft, this, startupServer);
            }
         });
      } else if (!liteMode && !autoTestFired && net.lax1dude.eaglercraft.v1_8.internal.PlatformBootSignal.autoTestSp()) {
	         autoTestFired = true;
	         net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(this.minecraft, () -> {});
	      }
   }

   // Eagler headless autotest latch (init() re-runs on resize)
   private static boolean autoTestFired = false;
   private static boolean startupServerLoaded = false;
   private static boolean startupServerConsumed = false;
   private static @Nullable String startupServerPending = null;

   private static @Nullable String pendingStartupServer() {
      if (startupServerConsumed) {
         return null;
      }
      if (!startupServerLoaded) {
         startupServerLoaded = true;
         String value = net.lax1dude.eaglercraft.v1_8.EagRuntime.getConfiguration().getServerToJoin();
         startupServerPending = value == null || value.isBlank() ? null : value.trim();
      }
      return startupServerPending;
   }

   private static boolean consumeStartupServer(final String expected) {
      if (startupServerConsumed || startupServerPending == null || !startupServerPending.equals(expected)) {
         return false;
      }
      startupServerConsumed = true;
      startupServerPending = null;
      return true;
   }

   private int getHorizontalPosition(final int currentButton, final int numberOfButtons, final int buttonWidth) {
      int totalWidth = numberOfButtons * buttonWidth + (numberOfButtons - 1) * 4;
      return this.width / 2 - totalWidth / 2 + (currentButton - 1) * (buttonWidth + 4);
   }

   private int createNormalMenuOptions(int topPos, final int spacing, final boolean liteMode) {
      int multiplayerPos = topPos + spacing;
      if (!liteMode) {
         Button singleplayerButton = this.addRenderableWidget(
            Button.builder(Component.translatable("menu.singleplayer"), var1 -> {
               if (net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()) {
                  net.lax1dude.eaglercraft.v1_8.mesh.MeshWorkerRuntime.prewarm();
                  net.lax1dude.eaglercraft.v1_8.sp.SingleplayerServerController26.prewarmServerWorker();
               }
               if (net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()
                     && net.lax1dude.eaglercraft.v1_8.sp.internal.ClientPlatformSingleplayer.isServerWorkerModeRequested()
                     && net.lax1dude.eaglercraft.v1_8.sp.SingleplayerServerController26.getState()
                        != net.lax1dude.eaglercraft.v1_8.sp.SingleplayerServerController26.STATE_WORKER_IDLE) {
                  this.minecraft.gui.setScreen(
                     new net.lax1dude.eaglercraft.v1_8.sp.gui.EaglerIntegratedServerStartupScreen(this)
                  );
               } else {
                  this.minecraft.gui.setScreen(new SelectWorldScreen(this));
               }
            })
            .bounds(this.menuX, topPos, MENU_WIDTH, 20)
            .build()
         );
         if (SharedConstants.IS_RUNNING_IN_IDE) {
            this.addRenderableWidget(
               Button.builder(Component.literal("TW"), var1 -> CreateWorldScreen.testWorld(this.minecraft, () -> this.minecraft.gui.setScreen(this)))
                  .bounds(singleplayerButton.getX() + singleplayerButton.getWidth() + 2, topPos, 20, 20)
                  .build()
            );
         }
      }

      Component multiplayerDisabledReason = this.getMultiplayerDisabledReason();
      boolean multiplayerAllowed = multiplayerDisabledReason == null;
      Tooltip tooltip = multiplayerDisabledReason != null ? Tooltip.create(multiplayerDisabledReason) : null;
      this.addRenderableWidget(Button.builder(Component.translatable("menu.multiplayer"), button -> {
         if (!liteMode && net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()) {
            net.lax1dude.eaglercraft.v1_8.sp.SingleplayerServerController26.prepareForRemoteMultiplayer();
         }
         Screen screen = this.minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this);
         this.minecraft.gui.setScreen(screen);
      }).bounds(this.menuX, multiplayerPos, MENU_WIDTH, 20).tooltip(tooltip).build()).active = multiplayerAllowed;

      // Castle Client: the mod list lives in the page shell as a DOM overlay, so the
      // native button only has to ask the shell to open or close it.
      int modsPos = multiplayerPos + spacing;
      this.addRenderableWidget(
         Button.builder(
            Component.translatableWithFallback("menu.mods", "Mods"),
            var1 -> net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge.toggleModMenu()
         ).bounds(this.menuX, modsPos, MENU_WIDTH, 20).build()
      );
      return modsPos;
   }

   private @Nullable Component getMultiplayerDisabledReason() {
      if (this.minecraft.allowsMultiplayer()) {
         return null;
      } else if (this.minecraft.isNameBanned()) {
         return Component.translatable("title.multiplayer.disabled.banned.name");
      } else {
         BanDetails multiplayerBan = this.minecraft.multiplayerBan();
         if (multiplayerBan != null) {
            return multiplayerBan.expires() != null
               ? Component.translatable("title.multiplayer.disabled.banned.temporary")
               : Component.translatable("title.multiplayer.disabled.banned.permanent");
         } else {
            return Component.translatable("title.multiplayer.disabled");
         }
      }
   }

   private int createDemoMenuOptions(int topPos, final int spacing) {
      boolean demoWorldPresent = this.checkDemoWorldPresence();
      this.addRenderableWidget(
         Button.builder(
               Component.translatable("menu.playdemo"),
               button -> {
                  if (demoWorldPresent) {
                     this.minecraft.createWorldOpenFlows().openWorld("Demo_World", () -> this.minecraft.gui.setScreen(this));
                  } else {
                     this.minecraft
                        .createWorldOpenFlows()
                        .createFreshLevel(
                           "Demo_World", MinecraftServer.DEMO_SETTINGS, WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, this
                        );
                  }
               }
            )
            .bounds(this.menuX, topPos, MENU_WIDTH, 20)
            .build()
      );
      int var5;
      Button resetDemoButton = this.addRenderableWidget(
         Button.builder(
               Component.translatable("menu.resetdemo"),
               button -> {
                  LevelStorageSource levelSource = this.minecraft.getLevelSource();

                  try (LevelStorageSource.LevelStorageAccess levelAccess = levelSource.createAccess("Demo_World")) {
                     if (levelAccess.hasWorldData()) {
                        this.minecraft
                           .gui
                           .setScreen(
                              new ConfirmScreen(
                                 this::confirmDemo,
                                 Component.translatable("selectWorld.deleteQuestion"),
                                 Component.translatable("selectWorld.deleteWarning", MinecraftServer.DEMO_SETTINGS.levelName()),
                                 Component.translatable("selectWorld.deleteButton"),
                                 CommonComponents.GUI_CANCEL
                              )
                           );
                     }
                  } catch (IOException e) {
                     SystemToast.onWorldAccessFailure(this.minecraft, "Demo_World");
                     LOGGER.warn("Failed to access demo world", e);
                  }
               }
            )
            .bounds(this.menuX, var5 = topPos + spacing, MENU_WIDTH, 20)
            .build()
      );
      resetDemoButton.active = demoWorldPresent;
      return var5;
   }

   private boolean checkDemoWorldPresence() {
      try (LevelStorageSource.LevelStorageAccess levelSource = this.minecraft.getLevelSource().createAccess("Demo_World")) {
         return levelSource.hasWorldData();
      } catch (IOException e) {
         SystemToast.onWorldAccessFailure(this.minecraft, "Demo_World");
         LOGGER.warn("Failed to read demo world data", e);
         return false;
      }
   }

   @Override
   public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
      if (this.fadeInStart == 0L && this.fading) {
         this.fadeInStart = Util.getMillis();
      }

      float widgetFade = 1.0F;
      if (this.fading) {
         float fade = (float)(Util.getMillis() - this.fadeInStart) / 2000.0F;
         if (fade > 1.0F) {
            this.fading = false;
         } else {
            fade = Mth.clamp(fade, 0.0F, 1.0F);
            widgetFade = Mth.clampedMap(fade, 0.5F, 1.0F, 0.0F, 1.0F);
         }

         this.fadeWidgets(widgetFade);
      }

      this.extractPanorama(graphics, a);
      this.renderProfilePanel(graphics, widgetFade);
      super.extractRenderState(graphics, mouseX, mouseY, a);
      this.logoRenderer.extractRenderStateAt(graphics, this.logoX, this.logoY,
         this.logoRenderer.keepLogoThroughFade() ? 1.0F : widgetFade);
      if (this.splash != null && !this.minecraft.options.hideSplashTexts().get()) {
         this.splash.extractRenderStateAt(graphics, this.logoX + LogoRenderer.LOGO_WIDTH / 2.0F + 60.0F,
            this.logoY + LogoRenderer.LOGO_HEIGHT + 16, this.font, widgetFade);
      }

      String versionString = "Castle Client · Minecraft " + SharedConstants.getCurrentVersion().name();
      if (this.minecraft.isDemo()) {
         versionString = versionString + " Demo";
      }

      if (Minecraft.checkModStatus().shouldReportAsModified()) {
         versionString = versionString + I18n.get("menu.modded");
      }

      if (net.lax1dude.eaglercraft.v1_8.minecraft.EaglerHosted.isActive()) {
         // Castle Client branding on the bottom-left corner.
         graphics.text(this.font, Component.literal(versionString), 2, this.height - 20, ARGB.white(widgetFade));
         graphics.text(this.font, Component.literal("Client by sterwickg"), 2, this.height - 10, ARGB.white(widgetFade));
      } else {
         graphics.text(this.font, versionString, 2, this.height - 10, ARGB.white(widgetFade));
      }
   }

   private void renderProfilePanel(final GuiGraphicsExtractor graphics, final float alpha) {
      int right = this.panelX + PANEL_WIDTH;
      int bottom = this.panelY + PANEL_HEIGHT;
      int background = ARGB.colorFromFloat(alpha * 0.78F, 12.0F / 255.0F, 16.0F / 255.0F, 22.0F / 255.0F);
      int border = ARGB.colorFromFloat(alpha * 0.85F, 70.0F / 255.0F, 82.0F / 255.0F, 96.0F / 255.0F);
      graphics.fill(this.panelX - 1, this.panelY - 1, right + 1, bottom + 1, border);
      graphics.fill(this.panelX, this.panelY, right, bottom, background);
      int center = this.panelX + PANEL_WIDTH / 2;
      String header = "CASTLE CLIENT";
      graphics.text(this.font, Component.literal(header), center - this.font.width(header) / 2,
         this.panelY + 8, ARGB.white(alpha * 0.85F));
      String name = net.lax1dude.eaglercraft.v1_8.profile.EaglerProfile.getName();
      if (name == null || name.isBlank()) {
         name = "Player";
      }
      graphics.text(this.font, Component.literal(name), center - this.font.width(name) / 2,
         this.panelY + 156, ARGB.white(alpha));
   }

   @Override
   public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
   }

   private void confirmDemo(final boolean result) {
      if (result) {
         try (LevelStorageSource.LevelStorageAccess levelSource = this.minecraft.getLevelSource().createAccess("Demo_World")) {
            levelSource.deleteLevel();
         } catch (IOException e) {
            SystemToast.onWorldDeleteFailure(this.minecraft, "Demo_World");
            LOGGER.warn("Failed to delete demo world", e);
         }
      }

      this.minecraft.gui.setScreen(this);
   }

   @Override
   public boolean canInterruptWithAnotherScreen() {
      return true;
   }
}
