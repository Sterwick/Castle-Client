package net.minecraft.client.gui;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Ordering;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.datafixers.util.Pair;
import java.util.Collection;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.Optionull;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.spectator.SpectatorGui;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.client.gui.contextualbar.JumpableVehicleBar;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.WaypointStyleManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringUtil;
import net.minecraft.util.Util;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;
import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import org.jspecify.annotations.Nullable;

public class Hud {
   private static final Identifier CROSSHAIR_SPRITE = Identifier.withDefaultNamespace("hud/crosshair");
   private static final Identifier CROSSHAIR_ATTACK_INDICATOR_FULL_SPRITE = Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_full");
   private static final Identifier CROSSHAIR_ATTACK_INDICATOR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_background");
   private static final Identifier CROSSHAIR_ATTACK_INDICATOR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/crosshair_attack_indicator_progress");
   private static final Identifier EFFECT_BACKGROUND_AMBIENT_SPRITE = Identifier.withDefaultNamespace("hud/effect_background_ambient");
   private static final Identifier EFFECT_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/effect_background");
   private static final Identifier HOTBAR_SPRITE = Identifier.withDefaultNamespace("hud/hotbar");
   private static final Identifier HOTBAR_SELECTION_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_selection");
   private static final Identifier HOTBAR_OFFHAND_LEFT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
   private static final Identifier HOTBAR_OFFHAND_RIGHT_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_offhand_right");
   private static final Identifier HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_background");
   private static final Identifier HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE = Identifier.withDefaultNamespace("hud/hotbar_attack_indicator_progress");
   private static final Identifier ARMOR_EMPTY_SPRITE = Identifier.withDefaultNamespace("hud/armor_empty");
   private static final Identifier ARMOR_HALF_SPRITE = Identifier.withDefaultNamespace("hud/armor_half");
   private static final Identifier ARMOR_FULL_SPRITE = Identifier.withDefaultNamespace("hud/armor_full");
   private static final Identifier FOOD_EMPTY_HUNGER_SPRITE = Identifier.withDefaultNamespace("hud/food_empty_hunger");
   private static final Identifier FOOD_HALF_HUNGER_SPRITE = Identifier.withDefaultNamespace("hud/food_half_hunger");
   private static final Identifier FOOD_FULL_HUNGER_SPRITE = Identifier.withDefaultNamespace("hud/food_full_hunger");
   private static final Identifier FOOD_EMPTY_SPRITE = Identifier.withDefaultNamespace("hud/food_empty");
   private static final Identifier FOOD_HALF_SPRITE = Identifier.withDefaultNamespace("hud/food_half");
   private static final Identifier FOOD_FULL_SPRITE = Identifier.withDefaultNamespace("hud/food_full");
   // Castle Client: AppleSkin-style saturation icons. These are the vanilla
   // food_empty sprites cloned, hollowed out (interior alpha cleared) and
   // recoloured to the saturation gold by wasm-toolchain/make-hud-sprites.js.
   // Drawn over the black vanilla outline, so the rim of every covered hunger
   // icon changes colour instead of gaining a halo or a thick bar.
   private static final Identifier FOOD_EMPTY_SATURATION_SPRITE = Identifier.withDefaultNamespace("hud/food_empty_saturation");
   private static final Identifier FOOD_EMPTY_SATURATION_HUNGER_SPRITE = Identifier.withDefaultNamespace("hud/food_empty_saturation_hunger");
   private static final Identifier AIR_SPRITE = Identifier.withDefaultNamespace("hud/air");
   private static final Identifier AIR_POPPING_SPRITE = Identifier.withDefaultNamespace("hud/air_bursting");
   private static final Identifier AIR_EMPTY_SPRITE = Identifier.withDefaultNamespace("hud/air_empty");
   private static final Identifier HEART_VEHICLE_CONTAINER_SPRITE = Identifier.withDefaultNamespace("hud/heart/vehicle_container");
   private static final Identifier HEART_VEHICLE_FULL_SPRITE = Identifier.withDefaultNamespace("hud/heart/vehicle_full");
   private static final Identifier HEART_VEHICLE_HALF_SPRITE = Identifier.withDefaultNamespace("hud/heart/vehicle_half");
   // Castle Client: Health Indicators' world-space hearts.
   /** Beyond this many blocks an indicator is not drawn. */
   private static final double CASTLE_HEALTH_BAR_MAX_DISTANCE = 30.0;
   private static final Identifier INDICATOR_HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
   private static final Identifier INDICATOR_HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
   private static final Identifier INDICATOR_HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
   private static final Identifier INDICATOR_HEART_POISONED_FULL = Identifier.withDefaultNamespace("hud/heart/poisoned_full");
   private static final Identifier INDICATOR_HEART_POISONED_HALF = Identifier.withDefaultNamespace("hud/heart/poisoned_half");
   private static final Identifier INDICATOR_HEART_WITHERED_FULL = Identifier.withDefaultNamespace("hud/heart/withered_full");
   private static final Identifier INDICATOR_HEART_WITHERED_HALF = Identifier.withDefaultNamespace("hud/heart/withered_half");
   private static final Identifier INDICATOR_HEART_FROZEN_FULL = Identifier.withDefaultNamespace("hud/heart/frozen_full");
   private static final Identifier INDICATOR_HEART_FROZEN_HALF = Identifier.withDefaultNamespace("hud/heart/frozen_half");
   private static final Identifier INDICATOR_HEART_ABSORBING_FULL = Identifier.withDefaultNamespace("hud/heart/absorbing_full");
   private static final Identifier INDICATOR_HEART_ABSORBING_HALF = Identifier.withDefaultNamespace("hud/heart/absorbing_half");
   private static final Identifier VIGNETTE_LOCATION = Identifier.withDefaultNamespace("textures/misc/vignette.png");
   public static final Identifier NAUSEA_LOCATION = Identifier.withDefaultNamespace("textures/misc/nausea.png");
   private static final Identifier SPYGLASS_SCOPE_LOCATION = Identifier.withDefaultNamespace("textures/misc/spyglass_scope.png");
   private static final Identifier POWDER_SNOW_OUTLINE_LOCATION = Identifier.withDefaultNamespace("textures/misc/powder_snow_outline.png");
   private static final Comparator<PlayerScoreEntry> SCORE_DISPLAY_ORDER = Comparator.comparing(PlayerScoreEntry::value)
      .reversed()
      .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);
   private static final Component DEMO_EXPIRED_TEXT = Component.translatable("demo.demoExpired");
   private static final Component SAVING_TEXT = Component.translatable("menu.savingLevel");
   private static final float MIN_CROSSHAIR_ATTACK_SPEED = 5.0F;
   private static final int EXPERIENCE_BAR_DISPLAY_TICKS = 100;
   private static final int NUM_HEARTS_PER_ROW = 10;
   private static final int LINE_HEIGHT = 10;
   private static final String SPACER = ": ";
   private static final float PORTAL_OVERLAY_ALPHA_MIN = 0.2F;
   private static final int HEART_SIZE = 9;
   private static final int HEART_SEPARATION = 8;
   private static final int NUM_AIR_BUBBLES = 10;
   private static final int AIR_BUBBLE_SIZE = 9;
   private static final int AIR_BUBBLE_SEPERATION = 8;
   private static final int AIR_BUBBLE_POPPING_DURATION = 2;
   private static final int EMPTY_AIR_BUBBLE_DELAY_DURATION = 1;
   private static final float AIR_BUBBLE_POP_SOUND_VOLUME_BASE = 0.5F;
   private static final float AIR_BUBBLE_POP_SOUND_VOLUME_INCREMENT = 0.1F;
   private static final float AIR_BUBBLE_POP_SOUND_PITCH_BASE = 1.0F;
   private static final float AIR_BUBBLE_POP_SOUND_PITCH_INCREMENT = 0.1F;
   private static final int NUM_AIR_BUBBLE_POPPED_BEFORE_SOUND_VOLUME_INCREASE = 3;
   private static final int NUM_AIR_BUBBLE_POPPED_BEFORE_SOUND_PITCH_INCREASE = 5;
   private static final float AUTOSAVE_FADE_SPEED_FACTOR = 0.2F;
   private static final int SAVING_INDICATOR_WIDTH_PADDING_RIGHT = 5;
   private static final int SAVING_INDICATOR_HEIGHT_PADDING_BOTTOM = 5;
   private final RandomSource random = RandomSource.create();
   private final Minecraft minecraft;
   private final ChatComponent chat;
   private final WaypointStyleManager waypointStyles = new WaypointStyleManager();
   private boolean isHidden;
   private int tickCount;
   private @Nullable Component overlayMessageString;
   private int overlayMessageTime;
   private boolean animateOverlayMessageColor;
   public float vignetteBrightness = 1.0F;
   private int toolHighlightTimer;
   private ItemStack lastToolHighlight = ItemStack.EMPTY;
   private final DebugScreenOverlay debugOverlay;
   private final SubtitleOverlay subtitleOverlay;
   private final SpectatorGui spectatorGui;
   private final PlayerTabOverlay tabList;
   private final BossHealthOverlay bossOverlay;
   private int titleTime;
   private @Nullable Component title;
   private @Nullable Component subtitle;
   private int titleFadeInTime;
   private int titleStayTime;
   private int titleFadeOutTime;
   private int lastHealth;
   private int displayHealth;
   private long lastHealthTime;
   private long healthBlinkTime;
   private int lastBubblePopSoundPlayed;
   private @Nullable Runnable deferredSubtitles;
   private float autosaveIndicatorValue;
   private float lastAutosaveIndicatorValue;
   private Pair<Hud.ContextualInfo, ContextualBar> contextualInfoBar = Pair.of(Hud.ContextualInfo.EMPTY, ContextualBar.EMPTY);
   private final Map<Hud.ContextualInfo, Supplier<ContextualBar>> contextualInfoBars;
   private float scopeScale;
   // Castle Client: Keystrokes mod animation + CPS state.
   private final float[] castleKeyPress = new float[7];
   private long castleLastFrameMillis;
   private final Hud.CastleClickCounter castleLeftClicks = new Hud.CastleClickCounter();
   private final Hud.CastleClickCounter castleRightClicks = new Hud.CastleClickCounter();
   private boolean castleLeftWasDown;
   private boolean castleRightWasDown;
   // Castle Client: Minimap mod state. One 128x128 texture is reused for the
   // life of the HUD and re-rasterized only when the player moves or the world
   // changes, so the per-frame cost is a single textured quad.
   private static final Identifier CASTLE_MINIMAP_TEXTURE = Identifier.fromNamespaceAndPath("castleclient", "minimap");
   private static final int CASTLE_MINIMAP_TEXELS = 128;
   private static final long CASTLE_MINIMAP_MIN_INTERVAL_MS = 250L;
   private static final long CASTLE_MINIMAP_MAX_INTERVAL_MS = 2000L;
   private static final int CASTLE_MINIMAP_UNLOADED_COLOR = 0xFF10161C;
   private DynamicTexture castleMinimapTexture;
   private NativeImage castleMinimapPixels;
   private final int[] castleMinimapRowHeights = new int[CASTLE_MINIMAP_TEXELS];
   private final int[] castleMinimapPrevHeights = new int[CASTLE_MINIMAP_TEXELS];
   private int castleMinimapCenterX;
   private int castleMinimapCenterZ;
   private long castleMinimapBuiltAt;
   private ResourceKey<Level> castleMinimapDimension;
   // In-progress rebuild: rows are rasterized a few at a time so a moving
   // player never pays for the whole 128x128 map in one frame.
   private boolean castleMinimapBuilding;
   private int castleMinimapBuildRow;
   private int castleMinimapBuildCenterX;
   private int castleMinimapBuildCenterZ;
   private ResourceKey<Level> castleMinimapBuildDimension;
   // Castle Client: Armor HUD mod. uku's Armor HUD draws a 22px hotbar-style
   // strip with 20px slot steps, always in helmet/chest/legs/boots order.
   private static final EquipmentSlot[] CASTLE_ARMOR_SLOTS = new EquipmentSlot[]{
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
   };
   private static final Identifier[] CASTLE_ARMOR_EMPTY_ICONS = new Identifier[]{
      InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
      InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
      InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
      InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
   };
   private static final int CASTLE_ARMOR_SLOT_SIZE = 22;
   private static final int CASTLE_ARMOR_SLOT_STEP = 20;
   private static final int CASTLE_ARMOR_WARNING_SIZE = 8;
   private static final int CASTLE_ARMOR_WARNING_BOB = 3;
   // The mod's 8x8 warn.png, embedded so the HUD needs no extra texture asset.
   private static final int[][] CASTLE_ARMOR_WARNING_PIXELS = new int[][]{
      {0x00000000, 0x00000000, 0xFF9D0D0D, 0xFF9D0D0D, 0xFF9D0D0D, 0xFF9D0D0D, 0x00000000, 0x00000000},
      {0x00000000, 0xFFE4B9B9, 0xFFDD3232, 0xFFEABDBD, 0xFFD22323, 0xFFE4B9B9, 0xFF8C0B0B, 0x00000000},
      {0xFF9D0D0D, 0xFFEABDBD, 0xFFD22323, 0xFFE4B9B9, 0xFFB90F0F, 0xFFE4B9B9, 0xFFB90F0F, 0xFF740A0A},
      {0xFF9D0D0D, 0xFFEABDBD, 0xFFB90F0F, 0xFFE4B9B9, 0xFFB90F0F, 0xFFE4B9B9, 0xFFB90F0F, 0xFF740A0A},
      {0xFF9D0D0D, 0xFFD22323, 0xFFB90F0F, 0xFFB90F0F, 0xFFB90F0F, 0xFFB90F0F, 0xFFB90F0F, 0xFF740A0A},
      {0xFF9D0D0D, 0xFFE4B9B9, 0xFFB90F0F, 0xFFE4B9B9, 0xFFB90F0F, 0xFFE4B9B9, 0xFFB90F0F, 0xFF740A0A},
      {0x00000000, 0xFF8C0B0B, 0xFFB90F0F, 0xFFB90F0F, 0xFFB90F0F, 0xFFB90F0F, 0xFF740A0A, 0x00000000},
      {0x00000000, 0x00000000, 0xFF740A0A, 0xFF740A0A, 0xFF740A0A, 0xFF740A0A, 0x00000000, 0x00000000}
   };

   public Hud(final Minecraft minecraft) {
      this.minecraft = minecraft;
      this.debugOverlay = new DebugScreenOverlay(minecraft);
      this.spectatorGui = new SpectatorGui(minecraft);
      this.chat = new ChatComponent(minecraft);
      this.tabList = new PlayerTabOverlay(minecraft, this);
      this.bossOverlay = new BossHealthOverlay(minecraft);
      this.subtitleOverlay = new SubtitleOverlay(minecraft);
      this.contextualInfoBars = ImmutableMap.of(
         Hud.ContextualInfo.EMPTY,
         (Supplier<ContextualBar>)() -> ContextualBar.EMPTY,
         Hud.ContextualInfo.EXPERIENCE,
         (Supplier<ContextualBar>)() -> new ExperienceBar(minecraft),
         Hud.ContextualInfo.LOCATOR,
         (Supplier<ContextualBar>)() -> new LocatorBar(minecraft),
         Hud.ContextualInfo.JUMPABLE_VEHICLE,
         (Supplier<ContextualBar>)() -> new JumpableVehicleBar(minecraft)
      );
      this.resetTitleTimes();
   }

   public void registerReloadListeners(final ReloadableResourceManager resourceManager) {
      resourceManager.registerReloadListener(this.waypointStyles);
   }

   public void toggle() {
      this.isHidden = !this.isHidden;
   }

   public boolean isHidden() {
      return this.isHidden;
   }

   public void resetTitleTimes() {
      this.titleFadeInTime = 10;
      this.titleStayTime = 70;
      this.titleFadeOutTime = 20;
   }

   public void extractRenderState(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      this.minecraft.gameRenderer.gameRenderState().guiRenderState.isHudHidden = this.isHidden;
      if (!(this.minecraft.gui.screen() instanceof LevelLoadingScreen)) {
         if (!this.isHidden) {
            this.extractCameraOverlays(graphics, deltaTracker);
            this.extractCrosshair(graphics, deltaTracker);
            graphics.nextStratum();
            this.extractHotbarAndDecorations(graphics, deltaTracker);
            int castleHudTop = this.extractCastleKeystrokes(graphics);
            this.extractCastleTotemCounter(graphics, castleHudTop == 0 ? 3 : castleHudTop + 3);
            this.extractCastleMinimap(graphics, deltaTracker);
            net.minecraft.client.castle.waypoints.WaypointManager.INSTANCE.extractHud(graphics);
            this.extractCastleClock(graphics);
            this.extractCastleComboCounter(graphics);
            this.extractCastleTntTimers(graphics);
            net.minecraft.client.castle.elytra.ElytraPitch.INSTANCE.extractHud(graphics);
            this.extractCastleHealthBars(graphics);
            this.extractEffects(graphics, deltaTracker);
            this.extractBossOverlay(graphics, deltaTracker);
         }

         this.extractSleepOverlay(graphics, deltaTracker);
         if (!this.isHidden) {
            this.extractDemoOverlay(graphics, deltaTracker);
            this.extractScoreboardSidebar(graphics, deltaTracker);
            this.extractOverlayMessage(graphics, deltaTracker);
            this.extractTitle(graphics, deltaTracker);
            this.extractChat(graphics, deltaTracker);
            this.extractTabList(graphics, deltaTracker);
            this.extractSubtitleOverlay(graphics, this.minecraft.gui.screen() == null || this.minecraft.gui.screen().isInGameUi());
         } else if (this.minecraft.gui.screen() != null && this.minecraft.gui.screen().isInGameUi()) {
            this.extractSubtitleOverlay(graphics, true);
         }
      }
   }

   private void extractBossOverlay(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      this.bossOverlay.extractRenderState(graphics);
   }

   public void extractDebugOverlay(final GuiGraphicsExtractor graphics) {
      this.debugOverlay.extractRenderState(graphics);
   }

   private void extractSubtitleOverlay(final GuiGraphicsExtractor graphics, final boolean deferRendering) {
      if (deferRendering) {
         this.deferredSubtitles = () -> this.subtitleOverlay.extractRenderState(graphics);
      } else {
         this.deferredSubtitles = null;
         this.subtitleOverlay.extractRenderState(graphics);
      }
   }

   public void extractDeferredSubtitles() {
      if (this.deferredSubtitles != null) {
         this.deferredSubtitles.run();
         this.deferredSubtitles = null;
      }
   }

   private void extractCameraOverlays(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.options.vignette().get()) {
         this.extractVignette(graphics, this.minecraft.getCameraEntity());
      }

      LocalPlayer player = this.minecraft.player;
      float gameTimeDeltaTicks = deltaTracker.getGameTimeDeltaTicks();
      this.scopeScale = Mth.lerp(0.5F * gameTimeDeltaTicks, this.scopeScale, 1.125F);
      if (this.minecraft.options.getCameraType().isFirstPerson()) {
         if (player.isScoping()) {
            this.extractSpyglassOverlay(graphics, this.scopeScale);
         } else {
            this.scopeScale = 0.5F;

            for (EquipmentSlot slot : EquipmentSlot.values()) {
               ItemStack item = player.getItemBySlot(slot);
               Equippable equippable = item.get(DataComponents.EQUIPPABLE);
               if (equippable != null && equippable.slot() == slot && equippable.cameraOverlay().isPresent()) {
                  this.extractTextureOverlay(graphics, equippable.cameraOverlay().get().withPath(p -> "textures/" + p + ".png"), 1.0F);
               }
            }
         }
      }

      if (player.getTicksFrozen() > 0) {
         this.extractTextureOverlay(graphics, POWDER_SNOW_OUTLINE_LOCATION, player.getPercentFrozen());
      }

      float partialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
      float portalIntensity = Mth.lerp(partialTicks, player.oPortalEffectIntensity, player.portalEffectIntensity);
      float nauseaIntensity = player.getEffectBlendFactor(MobEffects.NAUSEA, partialTicks);
      if (portalIntensity > 0.0F) {
         this.extractPortalOverlay(graphics, portalIntensity);
      } else if (nauseaIntensity > 0.0F) {
         float screenEffectScale = this.minecraft.options.screenEffectScale().get().floatValue();
         if (screenEffectScale < 1.0F) {
            float overlayStrength = nauseaIntensity * (1.0F - screenEffectScale);
            this.extractConfusionOverlay(graphics, overlayStrength);
         }
      }
   }

   private void extractSleepOverlay(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.player.getSleepTimer() > 0) {
         Profiler.get().push("sleep");
         graphics.nextStratum();
         float sleepTimer = this.minecraft.player.getSleepTimer();
         float amount = sleepTimer / 100.0F;
         if (amount > 1.0F) {
            amount = 1.0F - (sleepTimer - 100.0F) / 10.0F;
         }

         int color = (int)(220.0F * amount) << 24 | 1052704;
         graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), color);
         Profiler.get().pop();
      }
   }

   private void extractOverlayMessage(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Font font = this.getFont();
      if (this.overlayMessageString != null && this.overlayMessageTime > 0) {
         Profiler.get().push("overlayMessage");
         float t = this.overlayMessageTime - deltaTracker.getGameTimeDeltaPartialTick(false);
         int alpha = (int)(t * 255.0F / 20.0F);
         if (alpha > 255) {
            alpha = 255;
         }

         if (alpha > 0) {
            graphics.nextStratum();
            graphics.pose().pushMatrix();
            graphics.pose().translate(graphics.guiWidth() / 2, graphics.guiHeight() - 68);
            int color;
            if (this.animateOverlayMessageColor) {
               color = Mth.hsvToArgb(t / 50.0F, 0.7F, 0.6F, alpha);
            } else {
               color = ARGB.white(alpha);
            }

            int width = font.width(this.overlayMessageString);
            graphics.textWithBackdrop(font, this.overlayMessageString, -width / 2, -4, width, color);
            graphics.pose().popMatrix();
         }

         Profiler.get().pop();
      }
   }

   private void extractTitle(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.title != null && this.titleTime > 0) {
         Font font = this.getFont();
         Profiler.get().push("titleAndSubtitle");
         float t = this.titleTime - deltaTracker.getGameTimeDeltaPartialTick(false);
         int alpha = 255;
         if (this.titleTime > this.titleFadeOutTime + this.titleStayTime) {
            float time = this.titleFadeInTime + this.titleStayTime + this.titleFadeOutTime - t;
            alpha = (int)(time * 255.0F / this.titleFadeInTime);
         }

         if (this.titleTime <= this.titleFadeOutTime) {
            alpha = (int)(t * 255.0F / this.titleFadeOutTime);
         }

         alpha = Mth.clamp(alpha, 0, 255);
         if (alpha > 0) {
            graphics.nextStratum();
            graphics.pose().pushMatrix();
            graphics.pose().translate(graphics.guiWidth() / 2, graphics.guiHeight() / 2);
            graphics.pose().pushMatrix();
            graphics.pose().scale(4.0F, 4.0F);
            int titleWidth = font.width(this.title);
            int textColor = ARGB.white(alpha);
            graphics.textWithBackdrop(font, this.title, -titleWidth / 2, -10, titleWidth, textColor);
            graphics.pose().popMatrix();
            if (this.subtitle != null) {
               graphics.pose().pushMatrix();
               graphics.pose().scale(2.0F, 2.0F);
               int subtitleWidth = font.width(this.subtitle);
               graphics.textWithBackdrop(font, this.subtitle, -subtitleWidth / 2, 5, subtitleWidth, textColor);
               graphics.pose().popMatrix();
            }

            graphics.pose().popMatrix();
         }

         Profiler.get().pop();
      }
   }

   private void extractChat(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.player != null && !this.chat.isChatFocused()) {
         Window window = this.minecraft.getWindow();
         int mouseX = Mth.floor(this.minecraft.mouseHandler.getScaledXPos(window));
         int mouseY = Mth.floor(this.minecraft.mouseHandler.getScaledYPos(window));
         graphics.nextStratum();
         this.chat.extractRenderState(graphics, this.getFont(), this.tickCount, mouseX, mouseY, ChatComponent.DisplayMode.BACKGROUND, false);
      }
   }

   private void extractScoreboardSidebar(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Scoreboard scoreboard = this.minecraft.level.getScoreboard();
      Objective teamObjective = null;
      PlayerTeam playerTeam = scoreboard.getPlayersTeam(this.minecraft.player.getScoreboardName());
      if (playerTeam != null) {
         Optional<TeamColor> teamColor = playerTeam.getColor();
         if (teamColor.isPresent()) {
            teamObjective = scoreboard.getDisplayObjective(teamColor.get().displaySlot());
         }
      }

      Objective displayObjective = teamObjective != null ? teamObjective : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
      if (displayObjective != null) {
         graphics.nextStratum();
         this.displayScoreboardSidebar(graphics, displayObjective);
      }
   }

   private void extractTabList(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Scoreboard scoreboard = this.minecraft.level.getScoreboard();
      Objective displayObjective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
      if (!this.minecraft.options.keyPlayerList.isDown()
         || this.minecraft.isLocalServer() && this.minecraft.player.connection.getListedOnlinePlayers().size() <= 1 && displayObjective == null) {
         this.tabList.setVisible(false);
      } else {
         this.tabList.setVisible(true);
         graphics.nextStratum();
         this.tabList.extractRenderState(graphics, graphics.guiWidth(), scoreboard, displayObjective);
      }
   }

   private void extractCrosshair(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Options options = this.minecraft.options;
      if (options.getCameraType().isFirstPerson()) {
         if (this.minecraft.gameMode.getPlayerMode() != GameType.SPECTATOR || this.canRenderCrosshairForSpectator(this.minecraft.hitResult)) {
            if (!this.minecraft.debugEntries.isCurrentlyEnabled(DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR)) {
               graphics.nextStratum();
               int size = 15;
               graphics.blitSprite(RenderPipelines.CROSSHAIR, CROSSHAIR_SPRITE, (graphics.guiWidth() - 15) / 2, (graphics.guiHeight() - 15) / 2, 15, 15);
               if (this.minecraft.options.attackIndicator().get() == AttackIndicatorStatus.CROSSHAIR) {
                  float attackStrengthScale = this.minecraft.player.getAttackStrengthScale(0.0F);
                  boolean renderMaxAttackIndicator = false;
                  if (this.minecraft.crosshairPickEntity != null && this.minecraft.crosshairPickEntity instanceof LivingEntity && attackStrengthScale >= 1.0F) {
                     renderMaxAttackIndicator = this.minecraft.player.getCurrentItemAttackStrengthDelay() > 5.0F;
                     renderMaxAttackIndicator &= this.minecraft.crosshairPickEntity.isAlive();
                     AttackRange attackRange = this.minecraft.player.getActiveItem().get(DataComponents.ATTACK_RANGE);
                     renderMaxAttackIndicator &= attackRange == null || attackRange.isInRange(this.minecraft.player, this.minecraft.hitResult.getLocation());
                  }

                  int y = graphics.guiHeight() / 2 - 7 + 16;
                  int x = graphics.guiWidth() / 2 - 8;
                  if (renderMaxAttackIndicator) {
                     graphics.blitSprite(RenderPipelines.CROSSHAIR, CROSSHAIR_ATTACK_INDICATOR_FULL_SPRITE, x, y, 16, 16);
                  } else if (attackStrengthScale < 1.0F) {
                     int progress = (int)(attackStrengthScale * 17.0F);
                     graphics.blitSprite(RenderPipelines.CROSSHAIR, CROSSHAIR_ATTACK_INDICATOR_BACKGROUND_SPRITE, x, y, 16, 4);
                     graphics.blitSprite(RenderPipelines.CROSSHAIR, CROSSHAIR_ATTACK_INDICATOR_PROGRESS_SPRITE, 16, 4, 0, 0, x, y, progress, 4);
                  }
               }
            }
         }
      }
   }

   private boolean canRenderCrosshairForSpectator(final @Nullable HitResult hitResult) {
      if (hitResult == null) {
         return false;
      } else if (hitResult.getType() == HitResult.Type.ENTITY) {
         return ((EntityHitResult)hitResult).getEntity() instanceof MenuProvider;
      } else if (hitResult.getType() == HitResult.Type.BLOCK) {
         BlockPos pos = ((BlockHitResult)hitResult).getBlockPos();
         Level level = this.minecraft.level;
         return level.getBlockState(pos).getMenuProvider(level, pos) != null;
      } else {
         return false;
      }
   }

   private void extractEffects(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Collection<MobEffectInstance> activeEffects = this.minecraft.player.getActiveEffects();
      if (!activeEffects.isEmpty() && (this.minecraft.gui.screen() == null || !this.minecraft.gui.screen().showsActiveEffects())) {
         int beneficialCount = 0;
         int harmfulCount = 0;
         int top = 1 + this.castleMinimapReservedHeight(graphics);

         for (MobEffectInstance instance : Ordering.natural().reverse().sortedCopy(activeEffects)) {
            Holder<MobEffect> effect = instance.getEffect();
            if (instance.showIcon()) {
               int x = graphics.guiWidth();
               int y = top;
               if (this.minecraft.isDemo()) {
                  y += 15;
               }

               if (effect.value().isBeneficial()) {
                  beneficialCount++;
                  x -= 25 * beneficialCount;
               } else {
                  harmfulCount++;
                  x -= 25 * harmfulCount;
                  y += 26;
               }

               float alpha = 1.0F;
               if (instance.isAmbient()) {
                  graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EFFECT_BACKGROUND_AMBIENT_SPRITE, x, y, 24, 24);
               } else {
                  graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EFFECT_BACKGROUND_SPRITE, x, y, 24, 24);
                  if (instance.endsWithin(200)) {
                     int remainingDuration = instance.getDuration();
                     int usedSeconds = 10 - remainingDuration / 20;
                     alpha = Mth.clamp(remainingDuration / 10.0F / 5.0F * 0.5F, 0.0F, 0.5F)
                        + Mth.cos(remainingDuration * (float) Math.PI / 5.0F) * Mth.clamp(usedSeconds / 10.0F * 0.25F, 0.0F, 0.25F);
                     alpha = Mth.clamp(alpha, 0.0F, 1.0F);
                  }
               }

               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, getMobEffectSprite(effect), x + 3, y + 3, 18, 18, ARGB.white(alpha));
            }
         }
      }
   }

   public static Identifier getMobEffectSprite(final Holder<MobEffect> effect) {
      return effect.unwrapKey().map(ResourceKey::identifier).map(id -> id.withPrefix("mob_effect/")).orElseGet(MissingTextureAtlasSprite::getLocation);
   }

   private void extractHotbarAndDecorations(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.gameMode.getPlayerMode() == GameType.SPECTATOR) {
         this.spectatorGui.extractHotbar(graphics);
      } else {
         this.extractItemHotbar(graphics, deltaTracker);
         this.extractCastleArmorHud(graphics, deltaTracker);
      }

      if (this.minecraft.gameMode.canHurtPlayer()) {
         this.extractPlayerHealth(graphics);
      }

      this.extractVehicleHealth(graphics);
      Hud.ContextualInfo nextContextualInfo = this.nextContextualInfoState();
      if (nextContextualInfo != this.contextualInfoBar.getFirst()) {
         this.contextualInfoBar = Pair.of(nextContextualInfo, this.contextualInfoBars.get(nextContextualInfo).get());
      }

      ((ContextualBar)this.contextualInfoBar.getSecond()).extractBackground(graphics, deltaTracker);
      if (this.minecraft.gameMode.hasExperience() && this.minecraft.player.experienceLevel > 0) {
         ContextualBar.extractExperienceLevel(graphics, this.minecraft.font, this.minecraft.player.experienceLevel);
      }

      ((ContextualBar)this.contextualInfoBar.getSecond()).extractRenderState(graphics, deltaTracker);
      if (this.minecraft.gameMode.getPlayerMode() != GameType.SPECTATOR) {
         this.extractSelectedItemName(graphics);
      } else if (this.minecraft.player.isSpectator()) {
         this.spectatorGui.extractAction(graphics);
      }
   }

   /**
    * Castle Client: Keystrokes mod. A KeystrokesMod-style panel: animated WASD,
    * a space bar, LMB/RMB with live CPS, and a compact FPS chip. Every key
    * eases toward its pressed state using frame time, so it looks the same at
    * any framerate.
    *
    * @return the bottom Y of the panel, or 0 when the mod is disabled
    */
   private int extractCastleKeystrokes(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.isKeystrokesEnabled()) {
         for (int i = 0; i < this.castleKeyPress.length; i++) {
            this.castleKeyPress[i] = 0.0F;
         }

         this.castleLeftWasDown = false;
         this.castleRightWasDown = false;
         this.castleLastFrameMillis = 0L;
         return 0;
      }

      long now = Util.getMillis();
      long elapsed = this.castleLastFrameMillis == 0L ? 16L : now - this.castleLastFrameMillis;
      elapsed = Mth.clamp(elapsed, 1L, 100L);
      this.castleLastFrameMillis = now;
      float step = Math.min(1.0F, elapsed / 55.0F);

      Options options = this.minecraft.options;
      this.castleKeyPress[0] = castleEase(this.castleKeyPress[0], options.keyUp.isDown() ? 1.0F : 0.0F, step);
      this.castleKeyPress[1] = castleEase(this.castleKeyPress[1], options.keyLeft.isDown() ? 1.0F : 0.0F, step);
      this.castleKeyPress[2] = castleEase(this.castleKeyPress[2], options.keyDown.isDown() ? 1.0F : 0.0F, step);
      this.castleKeyPress[3] = castleEase(this.castleKeyPress[3], options.keyRight.isDown() ? 1.0F : 0.0F, step);
      this.castleKeyPress[4] = castleEase(this.castleKeyPress[4], options.keyJump.isDown() ? 1.0F : 0.0F, step);

      boolean leftDown = this.minecraft.mouseHandler.isLeftPressed();
      if (leftDown && !this.castleLeftWasDown) {
         this.castleLeftClicks.record(now);
      }

      this.castleLeftWasDown = leftDown;
      boolean rightDown = this.minecraft.mouseHandler.isRightPressed();
      if (rightDown && !this.castleRightWasDown) {
         this.castleRightClicks.record(now);
      }

      this.castleRightWasDown = rightDown;
      this.castleKeyPress[5] = castleEase(this.castleKeyPress[5], leftDown ? 1.0F : 0.0F, step);
      this.castleKeyPress[6] = castleEase(this.castleKeyPress[6], rightDown ? 1.0F : 0.0F, step);

      Font font = this.getFont();
      int x = 4;
      int y = 3;
      int key = 18;
      int pitch = 20;
      int width = 58;
      this.castleDrawKey(graphics, font, x + pitch, y, key, key, "W", this.castleKeyPress[0]);
      this.castleDrawKey(graphics, font, x, y + pitch, key, key, "A", this.castleKeyPress[1]);
      this.castleDrawKey(graphics, font, x + pitch, y + pitch, key, key, "S", this.castleKeyPress[2]);
      this.castleDrawKey(graphics, font, x + pitch * 2, y + pitch, key, key, "D", this.castleKeyPress[3]);
      this.castleDrawKey(graphics, font, x, y + pitch * 2, width, 11, "SPACE", this.castleKeyPress[4]);
      int mouseY = y + pitch * 2 + 13;
      this.castleDrawMouseKey(
         graphics, font, x, mouseY, 28, 26, "LMB", this.castleLeftClicks.count(now), this.castleKeyPress[5]
      );
      this.castleDrawMouseKey(
         graphics, font, x + 30, mouseY, 28, 26, "RMB", this.castleRightClicks.count(now), this.castleKeyPress[6]
      );
      int fpsY = mouseY + 28;
      graphics.fill(x, fpsY, x + width, fpsY + 11, 0x78000000);
      String fpsText = this.minecraft.getFps() + " FPS";
      graphics.text(font, fpsText, x + (width - font.width(fpsText)) / 2, fpsY + 1, 0xFFB9C4D0, false);
      return fpsY + 11;
   }

   private void castleDrawKey(
      final GuiGraphicsExtractor graphics,
      final Font font,
      final int x,
      final int y,
      final int width,
      final int height,
      final String label,
      final float press
   ) {
      graphics.fill(x, y, x + width, y + height, castleLerpColor(0x78000000, 0xF2FFFFFF, press));
      graphics.text(
         font,
         label,
         x + (width - font.width(label)) / 2,
         y + (height - 8) / 2,
         castleLerpColor(0xFFD6DEE8, 0xFF0C0C0C, press),
         false
      );
   }

   private void castleDrawMouseKey(
      final GuiGraphicsExtractor graphics,
      final Font font,
      final int x,
      final int y,
      final int width,
      final int height,
      final String label,
      final int cps,
      final float press
   ) {
      graphics.fill(x, y, x + width, y + height, castleLerpColor(0x78000000, 0xF2FFFFFF, press));
      graphics.text(
         font,
         label,
         x + (width - font.width(label)) / 2,
         y + 4,
         castleLerpColor(0xFFD6DEE8, 0xFF0C0C0C, press),
         false
      );
      String cpsText = Integer.toString(cps);
      graphics.text(
         font,
         cpsText,
         x + (width - font.width(cpsText)) / 2,
         y + 15,
         castleLerpColor(0xFF8E99A6, 0xFF3A3A3A, press),
         false
      );
   }

   private static float castleEase(final float current, final float target, final float step) {
      return current + (target - current) * step;
   }

   private static int castleLerpColor(final int from, final int to, final float partial) {
      float t = Mth.clamp(partial, 0.0F, 1.0F);
      int a = Math.round(((from >>> 24) & 0xFF) + ((((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * t));
      int r = Math.round(((from >> 16) & 0xFF) + ((((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t));
      int g = Math.round(((from >> 8) & 0xFF) + ((((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t));
      int b = Math.round((from & 0xFF) + (((to & 0xFF) - (from & 0xFF)) * t));
      return (a << 24) | (r << 16) | (g << 8) | b;
   }

   /**
    * Castle Client: Totem Counter mod. Draws the totem icon plus a combined
    * count of every totem in the main inventory, hotbar, armor/equipment slots
    * and offhand, in the top-left corner.
    */
   private void extractCastleTotemCounter(final GuiGraphicsExtractor graphics, final int top) {
      if (!CastleClientBridge.isTotemCounterEnabled()) {
         return;
      }

      LocalPlayer player = this.minecraft.player;
      if (player == null) {
         return;
      }

      int totems = 0;
      Inventory inventory = player.getInventory();
      for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
         ItemStack stack = inventory.getItem(slot);
         if (!stack.isEmpty() && stack.is(Items.TOTEM_OF_UNDYING)) {
            totems += stack.getCount();
         }
      }

      Font font = this.getFont();
      String count = Integer.toString(totems);
      int iconX = 5;
      int iconY = top + 2;
      int textX = iconX + 19;
      int textY = iconY + 5;
      int backgroundRight = textX + font.width(count) + 4;
      graphics.fill(3, top, backgroundRight, top + 21, 0x90000000);
      graphics.item(new ItemStack(Items.TOTEM_OF_UNDYING), iconX, iconY);
      graphics.text(font, count, textX, textY, 0xFFFFFFFF, true);
   }

   /**
    * Castle Client: Minimap mod, modelled on Xaero's Minimap. Draws a circular,
    * north-up top-down view of the 128 blocks around the player in the top-right
    * corner, with a rotating player arrow, a north marker and the player's
    * coordinates underneath.
    */
   private void extractCastleMinimap(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (!CastleClientBridge.isMinimapEnabled()) {
         return;
      }

      LocalPlayer player = this.minecraft.player;
      ClientLevel level = this.minecraft.level;
      if (player == null || level == null) {
         return;
      }

      int display = this.castleMinimapDisplaySize(graphics);
      int x = graphics.guiWidth() - display - 4;
      int y = 4;
      int centerX = player.getBlockX();
      int centerZ = player.getBlockZ();
      long now = Util.getMillis();
      boolean moved = centerX != this.castleMinimapCenterX || centerZ != this.castleMinimapCenterZ;
      boolean dimensionChanged = !level.dimension().equals(this.castleMinimapDimension);
      if (this.castleMinimapTexture == null) {
         // First map of the session: fill it in one go so the HUD never shows a
         // half-painted texture. Later rebuilds are spread over several frames.
         this.castleBuildMinimap(level, centerX, centerZ);
      } else if (this.castleMinimapBuilding) {
         // A stale dimension means the build was interrupted by a portal.
         if (!level.dimension().equals(this.castleMinimapBuildDimension)) {
            this.castleMinimapBuilding = false;
         }
      } else if (dimensionChanged
            || (moved && now - this.castleMinimapBuiltAt >= CASTLE_MINIMAP_MIN_INTERVAL_MS)
            || now - this.castleMinimapBuiltAt >= CASTLE_MINIMAP_MAX_INTERVAL_MS) {
         this.castleBeginMinimapBuild(level, centerX, centerZ);
      }

      // 16 of 128 rows per frame: the map never blocks a frame, and a rebuild
      // still finishes in about 0.13 s at 60 FPS.
      if (this.castleMinimapBuilding) {
         this.castleAdvanceMinimapBuild(level, 16);
      }

      graphics.blit(
         RenderPipelines.GUI_TEXTURED,
         CASTLE_MINIMAP_TEXTURE,
         x,
         y,
         0.0F,
         0.0F,
         display,
         display,
         CASTLE_MINIMAP_TEXELS,
         CASTLE_MINIMAP_TEXELS
      );

      Font font = this.getFont();
      int mapCenterX = x + display / 2;
      int mapCenterY = y + display / 2;
      float yaw = player.getViewYRot(deltaTracker.getGameTimeDeltaPartialTick(false));
      this.castleDrawMinimapArrow(graphics, mapCenterX, mapCenterY, yaw);
      net.minecraft.client.castle.waypoints.WaypointManager.INSTANCE.drawMinimapDots(
         graphics, x, y, display, centerX, centerZ, level.dimension().identifier().toString()
      );

      // Xaero-style compass letter at the top of the circle.
      String north = "N";
      graphics.text(font, north, mapCenterX - font.width(north) / 2, y + 3, 0xFFFFFFFF, true);

      // Coordinate plate under the map, widened when the text needs it and
      // clamped to the right edge of the screen.
      String coords = "X " + centerX + "  Y " + player.getBlockY() + "  Z " + centerZ;
      int textWidth = font.width(coords);
      int plateWidth = Math.max(display, textWidth + 8);
      int plateX = Math.min(x + display / 2 - plateWidth / 2, graphics.guiWidth() - plateWidth - 4);
      int plateY = y + display + 2;
      graphics.fill(plateX, plateY, plateX + plateWidth, plateY + 12, 0x90000000);
      graphics.text(font, coords, plateX + (plateWidth - textWidth) / 2, plateY + 2, 0xFFE8EEF5, false);
   }

   private int castleMinimapDisplaySize(final GuiGraphicsExtractor graphics) {
      return Mth.clamp(graphics.guiWidth() / 3, 72, CASTLE_MINIMAP_TEXELS);
   }

   /**
    * Vertical space the minimap reserves in the top-right corner, so the vanilla
    * potion-effect icons can be pushed below it instead of being covered.
    */
   private int castleMinimapReservedHeight(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.isMinimapEnabled() || this.minecraft.player == null || this.minecraft.level == null) {
         return 0;
      }

      return 4 + this.castleMinimapDisplaySize(graphics) + 14;
   }

   /**
    * Full rebuild, used only for the very first map of the session. All later
    * updates go through {@link #castleBeginMinimapBuild} and
    * {@link #castleAdvanceMinimapBuild} so no single frame pays for 16k columns.
    */
   private void castleBuildMinimap(final ClientLevel level, final int centerX, final int centerZ) {
      this.castleBeginMinimapBuild(level, centerX, centerZ);
      while (this.castleMinimapBuilding) {
         this.castleAdvanceMinimapBuild(level, CASTLE_MINIMAP_TEXELS);
      }
   }

   private void castleBeginMinimapBuild(final ClientLevel level, final int centerX, final int centerZ) {
      if (this.castleMinimapTexture == null) {
         this.castleMinimapPixels = new NativeImage(CASTLE_MINIMAP_TEXELS, CASTLE_MINIMAP_TEXELS, false);
         this.castleMinimapTexture = new DynamicTexture(() -> "Castle Client minimap", this.castleMinimapPixels);
         this.minecraft.getTextureManager().register(CASTLE_MINIMAP_TEXTURE, this.castleMinimapTexture);
      }

      this.castleMinimapBuildCenterX = centerX;
      this.castleMinimapBuildCenterZ = centerZ;
      this.castleMinimapBuildDimension = level.dimension();
      this.castleMinimapBuildRow = 0;
      java.util.Arrays.fill(this.castleMinimapPrevHeights, Integer.MIN_VALUE);
      this.castleMinimapBuilding = true;
   }

   private void castleAdvanceMinimapBuild(final ClientLevel level, final int maxRows) {
      NativeImage pixels = this.castleMinimapPixels;
      int size = CASTLE_MINIMAP_TEXELS;
      int radius = size / 2;
      int frameInner = radius - 3;
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      int[] row = this.castleMinimapRowHeights;
      int[] prev = this.castleMinimapPrevHeights;
      int centerX = this.castleMinimapBuildCenterX;
      int centerZ = this.castleMinimapBuildCenterZ;
      int endRow = Math.min(size, this.castleMinimapBuildRow + maxRows);

      for (int py = this.castleMinimapBuildRow; py < endRow; py++) {
         int dz = py - radius;
         int westHeight = Integer.MIN_VALUE;
         for (int px = 0; px < size; px++) {
            int dx = px - radius;
            int distance = dx * dx + dz * dz;
            if (distance > radius * radius) {
               pixels.setPixel(px, py, 0);
               row[px] = Integer.MIN_VALUE;
               westHeight = Integer.MIN_VALUE;
               continue;
            }

            int worldX = centerX + dx;
            int worldZ = centerZ + dz;
            int height = Integer.MIN_VALUE;
            int argb = CASTLE_MINIMAP_UNLOADED_COLOR;
            if (level.isLoaded(pos.set(worldX, level.getMinY(), worldZ))) {
               height = castleMinimapSurfaceY(level, worldX, worldZ, pos);
               if (height != Integer.MIN_VALUE) {
                  MapColor color = level.getBlockState(pos.set(worldX, height, worldZ)).getMapColor(level, pos);
                  if (color == MapColor.NONE) {
                     color = MapColor.STONE;
                  }

                  int rgb = color.calculateARGBColor(MapColor.Brightness.NORMAL);
                  float light = 1.0F;
                  if (westHeight != Integer.MIN_VALUE) {
                     light += (height - westHeight) * 0.05F;
                  }

                  if (prev[px] != Integer.MIN_VALUE) {
                     light += (height - prev[px]) * 0.05F;
                  }

                  light = Mth.clamp(light, 0.72F, 1.26F);
                  int red = Mth.clamp((int)(((rgb >> 16) & 0xFF) * light), 0, 255);
                  int green = Mth.clamp((int)(((rgb >> 8) & 0xFF) * light), 0, 255);
                  int blue = Mth.clamp((int)((rgb & 0xFF) * light), 0, 255);
                  argb = 0xFF000000 | red << 16 | green << 8 | blue;
               }
            }

            // Beveled frame ring, like the Xaero window edge.
            if (distance >= frameInner * frameInner) {
               argb = distance >= (radius - 1) * (radius - 1) ? 0xFF0B0E11 : 0xFF2C333A;
            }

            pixels.setPixel(px, py, argb);
            row[px] = height;
            westHeight = height;
         }

         System.arraycopy(row, 0, prev, 0, size);
      }

      this.castleMinimapBuildRow = endRow;
      if (endRow >= size) {
         // Upload only once the whole map is ready, so the player keeps seeing
         // the previous frame's complete map while the new one is rasterized.
         this.castleMinimapTexture.upload();
         this.castleMinimapBuilding = false;
         this.castleMinimapCenterX = centerX;
         this.castleMinimapCenterZ = centerZ;
         this.castleMinimapDimension = this.castleMinimapBuildDimension;
         this.castleMinimapBuiltAt = Util.getMillis();
      }
   }

   /**
    * Finds the first block below the world-surface height that has a map colour,
    * so leaves, snow layers and water still render their own colour.
    *
    * @return the block Y, or {@link Integer#MIN_VALUE} for a void/invalid column
    */
   private static int castleMinimapSurfaceY(
      final ClientLevel level, final int x, final int z, final BlockPos.MutableBlockPos pos
   ) {
      int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
      for (int i = 0; i < 6 && y > level.getMinY(); i++, y--) {
         pos.set(x, y, z);
         BlockState state = level.getBlockState(pos);
         if (!state.isAir() && state.getMapColor(level, pos) != MapColor.NONE) {
            return y;
         }
      }

      return Integer.MIN_VALUE;
   }

   private void castleDrawMinimapArrow(
      final GuiGraphicsExtractor graphics, final int centerX, final int centerY, final float yaw
   ) {
      double radians = Math.toRadians(yaw);
      float forwardX = (float)(-Math.sin(radians));
      float forwardY = (float)Math.cos(radians);
      float rightX = -forwardY;
      float rightY = forwardX;
      float tipX = centerX + forwardX * 7.0F;
      float tipY = centerY + forwardY * 7.0F;
      float backX = centerX - forwardX * 4.0F;
      float backY = centerY - forwardY * 4.0F;
      float leftX = backX - rightX * 4.5F;
      float leftY = backY - rightY * 4.5F;
      float rightBackX = backX + rightX * 4.5F;
      float rightBackY = backY + rightY * 4.5F;

      this.castleFillTriangle(graphics, tipX, tipY, leftX, leftY, rightBackX, rightBackY, 0xFF0C0C0C);
      float inset = 0.74F;
      this.castleFillTriangle(
         graphics,
         centerX + (tipX - centerX) * inset,
         centerY + (tipY - centerY) * inset,
         centerX + (leftX - centerX) * inset,
         centerY + (leftY - centerY) * inset,
         centerX + (rightBackX - centerX) * inset,
         centerY + (rightBackY - centerY) * inset,
         0xFFFFFFFF
      );
   }

   private void castleFillTriangle(
      final GuiGraphicsExtractor graphics,
      final float x0,
      final float y0,
      final float x1,
      final float y1,
      final float x2,
      final float y2,
      final int color
   ) {      int minY = (int)Math.floor(Math.min(y0, Math.min(y1, y2)));
      int maxY = (int)Math.ceil(Math.max(y0, Math.max(y1, y2)));
      for (int scanY = minY; scanY <= maxY; scanY++) {
         float scan = scanY + 0.5F;
         float lo = Float.MAX_VALUE;
         float hi = -Float.MAX_VALUE;
         if (y0 != y1 && (scan >= Math.min(y0, y1) && scan < Math.max(y0, y1))) {
            float ix = x0 + (x1 - x0) * ((scan - y0) / (y1 - y0));
            lo = Math.min(lo, ix);
            hi = Math.max(hi, ix);
         }

         if (y1 != y2 && (scan >= Math.min(y1, y2) && scan < Math.max(y1, y2))) {
            float ix = x1 + (x2 - x1) * ((scan - y1) / (y2 - y1));
            lo = Math.min(lo, ix);
            hi = Math.max(hi, ix);
         }

         if (y2 != y0 && (scan >= Math.min(y2, y0) && scan < Math.max(y2, y0))) {
            float ix = x2 + (x0 - x2) * ((scan - y2) / (y0 - y2));
            lo = Math.min(lo, ix);
            hi = Math.max(hi, ix);
         }

         if (lo < hi) {
            graphics.fill(Math.round(lo), scanY, Math.round(hi), scanY + 1, color);
         }
      }
   }

   /**
    * Castle Client: Armor HUD mod, reproducing the default look of uku's Armor
    * HUD: a vanilla-hotbar-style strip attached to the left of the hotbar with
    * the four armor slots, empty-slot icons, item durability bars and a red
    * warning badge over pieces that are about to break.
    */
   /**
    * Castle Client: basic Health Bars mod. Projects living entities into screen
    * space and draws a small bar above each one, including other players.
    * Occlusion is ignored, which is why some servers treat this as cheating.
    */
   private void extractCastleClock(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.getCastleBoolean("clock") || this.minecraft.level == null) {
         return;
      }

      long dayTime = Math.floorMod(this.minecraft.level.getOverworldClockTime(), 24000L);
      int hours = (int)((dayTime / 1000L + 6L) % 24L);
      int minutes = (int)(dayTime % 1000L * 60L / 1000L);
      String label = String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
      Font font = this.getFont();
      int x = graphics.guiWidth() / 2 - font.width(label) / 2;
      graphics.fill(x - 4, 2, x + font.width(label) + 4, 13, 0x90000000);
      graphics.text(font, label, x, 4, 0xFFFFFFFF, true);
   }

   private void extractCastleComboCounter(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.getCastleBoolean("comboCounter")) {
         return;
      }

      int count = net.minecraft.client.castle.combo.ComboCounter.count();
      if (count <= 0) {
         return;
      }

      String label = count + " COMBO";
      Font font = this.getFont();
      int x = graphics.guiWidth() / 2 - font.width(label) / 2;
      int y = graphics.guiHeight() - 64;
      graphics.fill(x - 4, y - 2, x + font.width(label) + 4, y + 10, 0x90000000);
      graphics.text(font, label, x, y, count >= 10 ? 0xFFFFD23A : 0xFFFFFFFF, true);
   }

   private void extractCastleTntTimers(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.getCastleBoolean("tntTimer") || this.minecraft.level == null || this.minecraft.player == null) {
         return;
      }

      Camera camera = this.minecraft.gameRenderer.mainCamera();
      Vec3 cameraPos = camera.position();
      float yaw = camera.yRot() * Mth.DEG_TO_RAD;
      float pitch = camera.xRot() * Mth.DEG_TO_RAD;
      double forwardX = -Mth.sin(yaw) * Mth.cos(pitch);
      double forwardY = -Mth.sin(pitch);
      double forwardZ = Mth.cos(yaw) * Mth.cos(pitch);
      int screenWidth = graphics.guiWidth();
      int screenHeight = graphics.guiHeight();
      Font font = this.getFont();

      for (Entity entity : this.minecraft.level.entitiesForRendering()) {
         if (!(entity instanceof PrimedTnt tnt) || tnt.isInvisible()) {
            continue;
         }

         double dx = tnt.getX() - cameraPos.x();
         double dy = tnt.getY() + tnt.getBbHeight() * 0.75 - cameraPos.y();
         double dz = tnt.getZ() - cameraPos.z();
         if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0 || dx * forwardX + dy * forwardY + dz * forwardZ <= 0.05) {
            continue;
         }

         Vec3 screen = this.minecraft.gameRenderer.projectPointToScreen(
            new Vec3(tnt.getX(), tnt.getY() + tnt.getBbHeight() + 0.35, tnt.getZ())
         );
         if (screen.z < -1.0 || screen.z > 1.0) {
            continue;
         }

         int fuse = tnt.getFuse();
         String label = fuse < 20 ? String.format(Locale.ROOT, "%.1fs", Math.max(0, fuse) / 20.0F)
            : Integer.toString((fuse + 19) / 20) + "s";
         int x = (int)Math.round((screen.x * 0.5 + 0.5) * screenWidth) - font.width(label) / 2;
         int y = (int)Math.round((0.5 - screen.y * 0.5) * screenHeight);
         if (x < -40 || x > screenWidth + 40 || y < -20 || y > screenHeight + 20) {
            continue;
         }
         int color = fuse <= 20 ? 0xFFFF5555 : 0xFFFFD23A;
         graphics.fill(x - 3, y - 1, x + font.width(label) + 3, y + 9, 0x90000000);
         graphics.text(font, label, x, y, color, true);
      }
   }

   private void extractCastleHealthBars(final GuiGraphicsExtractor graphics) {
      if (!CastleClientBridge.isHealthBarsEnabled() || this.minecraft.level == null || this.minecraft.player == null) {
         return;
      }

      Camera camera = this.minecraft.gameRenderer.mainCamera();
      Vec3 cameraPos = camera.position();
      float yaw = camera.yRot() * Mth.DEG_TO_RAD;
      float pitch = camera.xRot() * Mth.DEG_TO_RAD;
      double forwardX = -Mth.sin(yaw) * Mth.cos(pitch);
      double forwardY = -Mth.sin(pitch);
      double forwardZ = Mth.cos(yaw) * Mth.cos(pitch);
      int screenWidth = graphics.guiWidth();
      int screenHeight = graphics.guiHeight();
      int heartSize = 9;
      int heartStep = 8;
      int heartsPerRow = 10;

      for (Entity entity : this.minecraft.level.entitiesForRendering()) {
         if (!(entity instanceof LivingEntity living)
            || living == this.minecraft.player
            || living.isDeadOrDying()
            || living.isInvisible()
            || living instanceof Player player && player.isSpectator()) {
            continue;
         }

         double dx = entity.getX() - cameraPos.x();
         double dy = entity.getEyeY() - cameraPos.y();
         double dz = entity.getZ() - cameraPos.z();
         double distanceSq = dx * dx + dy * dy + dz * dz;
         if (distanceSq < 1.0 || distanceSq > CASTLE_HEALTH_BAR_MAX_DISTANCE * CASTLE_HEALTH_BAR_MAX_DISTANCE) {
            continue;
         }
         if (dx * forwardX + dy * forwardY + dz * forwardZ <= 0.05) {
            continue;
         }

         Vec3 screen = this.minecraft.gameRenderer.projectPointToScreen(
            new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() + 0.35, entity.getZ())
         );
         if (screen.z < -1.0 || screen.z > 1.0) {
            continue;
         }

         int centerX = (int)Math.round((screen.x * 0.5 + 0.5) * screenWidth);
         int top = (int)Math.round((0.5 - screen.y * 0.5) * screenHeight);
         if (centerX < -80 || centerX > screenWidth + 80 || top < -80 || top > screenHeight + 80) {
            continue;
         }
         if (!this.castleHealthBarHasLineOfSight(cameraPos, entity)) {
            continue;
         }

         float health = Math.max(0.0F, living.getHealth());
         float absorption = Math.max(0.0F, living.getAbsorptionAmount());
         int healthHearts = Math.max(1, Mth.ceil(living.getMaxHealth() / 2.0F));
         int absorptionHearts = Mth.ceil(absorption / 2.0F);
         int totalHearts = healthHearts + absorptionHearts;
         if (totalHearts <= 0) {
            continue;
         }

         boolean poisoned = living.hasEffect(MobEffects.POISON);
         boolean withered = living.hasEffect(MobEffects.WITHER);
         boolean frozen = living.getTicksFrozen() > 0;
         Identifier full = poisoned ? INDICATOR_HEART_POISONED_FULL
            : withered ? INDICATOR_HEART_WITHERED_FULL
            : frozen ? INDICATOR_HEART_FROZEN_FULL
            : INDICATOR_HEART_FULL;
         Identifier half = poisoned ? INDICATOR_HEART_POISONED_HALF
            : withered ? INDICATOR_HEART_WITHERED_HALF
            : frozen ? INDICATOR_HEART_FROZEN_HALF
            : INDICATOR_HEART_HALF;
         int fullHealth = Math.min(healthHearts, (int)Math.floor(health / 2.0F));
         boolean halfHealth = healthHearts > fullHealth && health - fullHealth * 2.0F >= 0.5F;
         int fullAbsorption = Math.min(absorptionHearts, (int)Math.floor(absorption / 2.0F));
         boolean halfAbsorption = absorptionHearts > fullAbsorption && absorption - fullAbsorption * 2.0F >= 0.5F;

         for (int row = 0; row < (totalHearts + heartsPerRow - 1) / heartsPerRow; row++) {
            int first = row * heartsPerRow;
            int count = Math.min(heartsPerRow, totalHearts - first);
            int rowWidth = count * heartStep + 1;
            int left = centerX - rowWidth / 2;
            int y = top - 4 - row * 10;

            for (int col = 0; col < count; col++) {
               int index = first + col;
               int x = left + col * heartStep;
               if (index < healthHearts) {
                  graphics.blitSprite(RenderPipelines.GUI_TEXTURED, INDICATOR_HEART_CONTAINER, x, y, heartSize, heartSize);
                  if (index < fullHealth) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, full, x, y, heartSize, heartSize);
                  } else if (index == fullHealth && halfHealth) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, half, x, y, heartSize, heartSize);
                  }
               } else {
                  int absorptionIndex = index - healthHearts;
                  if (absorptionIndex < fullAbsorption) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, INDICATOR_HEART_ABSORBING_FULL, x, y, heartSize, heartSize);
                  } else if (absorptionIndex == fullAbsorption && halfAbsorption) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, INDICATOR_HEART_ABSORBING_HALF, x, y, heartSize, heartSize);
                  }
               }
            }
         }
      }
   }

   private boolean castleHealthBarHasLineOfSight(final Vec3 cameraPos, final Entity entity) {
      if (this.minecraft.level == null) {
         return false;
      }
      if (this.minecraft.player != null && this.minecraft.player.isSpectator()) {
         // Spectators see through terrain, so the bars should too.
         return true;
      }
      // Clip against block collision shapes so an indicator disappears as soon
      // as the mob is behind terrain, a wall, or a closed door. Fluids do not
      // block sight, matching how the mob itself remains visible underwater.
      Vec3 target = new Vec3(entity.getX(), entity.getEyeY(), entity.getZ());
      BlockHitResult hit = this.minecraft.level.clip(new ClipContext(cameraPos, target,
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.minecraft.player));
      return hit.getType() == HitResult.Type.MISS;
   }

   private void extractCastleArmorHud(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (!CastleClientBridge.isArmorHudEnabled()) {
         return;
      }

      Player player = this.getCameraPlayer();
      if (player == null) {
         return;
      }

      boolean anyArmor = false;
      for (int i = 0; i < CASTLE_ARMOR_SLOTS.length; i++) {
         if (!player.getItemBySlot(CASTLE_ARMOR_SLOTS[i]).isEmpty()) {
            anyArmor = true;
            break;
         }
      }
      if (!anyArmor) {
         return;
      }

      // uku's default config: side LEFT, anchored to the hotbar, shifting left
      // for the offhand slot (or the hotbar attack indicator on left-handed
      // players) so the strip never covers them.
      int sideOffset = 0;
      if (player.getMainArm() == HumanoidArm.LEFT) {
         if (this.minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR
               && player.getAttackStrengthScale(0.0F) < 1.0F) {
            sideOffset = 23;
         }
      } else if (!player.getOffhandItem().isEmpty()) {
         sideOffset = 29;
      }

      int stripWidth = CASTLE_ARMOR_SLOT_SIZE + (CASTLE_ARMOR_SLOTS.length - 1) * CASTLE_ARMOR_SLOT_STEP;
      int x = graphics.guiWidth() / 2 - 98 - sideOffset - stripWidth;
      int y = graphics.guiHeight() - CASTLE_ARMOR_SLOT_SIZE;

      // Vanilla hotbar background sliced into a strip: body plus right cap.
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, 182, 22, 0, 0, x, y,
            stripWidth - 3, CASTLE_ARMOR_SLOT_SIZE);
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, 182, 22, 179, 0,
            x + stripWidth - 3, y, 3, CASTLE_ARMOR_SLOT_SIZE);

      for (int i = 0; i < CASTLE_ARMOR_SLOTS.length; i++) {
         ItemStack stack = player.getItemBySlot(CASTLE_ARMOR_SLOTS[i]);
         int slotX = x + i * CASTLE_ARMOR_SLOT_STEP;

         if (stack.isEmpty()) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, CASTLE_ARMOR_EMPTY_ICONS[i], slotX + 3, y + 3, 16, 16);
         }

         this.extractSlot(graphics, slotX + 3, y + 3, deltaTracker, player, stack, i + 1);

         if (this.castleShouldWarnArmor(stack)) {
            int warnX = slotX + (CASTLE_ARMOR_SLOT_SIZE - CASTLE_ARMOR_WARNING_SIZE) / 2;
            int bob = this.random.nextInt(CASTLE_ARMOR_WARNING_BOB) - (CASTLE_ARMOR_WARNING_BOB + 1) / 2;
            this.castleDrawArmorWarning(graphics, warnX, y - 9 + bob);
         }
      }
   }

   /** uku's default warning: 10% or 20 points of durability left. */
   private boolean castleShouldWarnArmor(final ItemStack stack) {
      if (stack.isEmpty() || !stack.isDamageableItem()) {
         return false;
      }

      int maxDamage = stack.getMaxDamage();
      if (maxDamage <= 0) {
         return false;
      }

      int remaining = maxDamage - stack.getDamageValue();
      return remaining <= 20 || remaining <= maxDamage * 0.10D;
   }

   /** 8x8 red badge with a light exclamation mark, like the mod's warn.png. */
   private void castleDrawArmorWarning(final GuiGraphicsExtractor graphics, final int x, final int y) {
      for (int py = 0; py < CASTLE_ARMOR_WARNING_PIXELS.length; py++) {
         int[] row = CASTLE_ARMOR_WARNING_PIXELS[py];
         for (int px = 0; px < row.length; px++) {
            int color = row[px];
            if (color != 0) {
               graphics.fill(x + px, y + py, x + px + 1, y + py + 1, color);
            }
         }
      }
   }

   private void extractItemHotbar(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      Player player = this.getCameraPlayer();
      if (player != null) {
         ItemStack offhand = player.getOffhandItem();
         HumanoidArm offhandArm = player.getMainArm().getOpposite();
         int screenCenter = graphics.guiWidth() / 2;
         int hotbarWidth = 182;
         int halfHotbar = 91;
         graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SPRITE, screenCenter - 91, graphics.guiHeight() - 22, 182, 22);
         graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            HOTBAR_SELECTION_SPRITE,
            screenCenter - 91 - 1 + player.getInventory().getSelectedSlot() * 20,
            graphics.guiHeight() - 22 - 1,
            24,
            23
         );
         if (!offhand.isEmpty()) {
            if (offhandArm == HumanoidArm.LEFT) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_OFFHAND_LEFT_SPRITE, screenCenter - 91 - 29, graphics.guiHeight() - 23, 29, 24);
            } else {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_OFFHAND_RIGHT_SPRITE, screenCenter + 91, graphics.guiHeight() - 23, 29, 24);
            }
         }

         int seed = 1;

         for (int i = 0; i < 9; i++) {
            int x = screenCenter - 90 + i * 20 + 2;
            int y = graphics.guiHeight() - 16 - 3;
            this.extractSlot(graphics, x, y, deltaTracker, player, player.getInventory().getItem(i), seed++);
         }

         if (!offhand.isEmpty()) {
            int y = graphics.guiHeight() - 16 - 3;
            if (offhandArm == HumanoidArm.LEFT) {
               this.extractSlot(graphics, screenCenter - 91 - 26, y, deltaTracker, player, offhand, seed++);
            } else {
               this.extractSlot(graphics, screenCenter + 91 + 10, y, deltaTracker, player, offhand, seed++);
            }
         }

         if (this.minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
            float attackStrengthScale = this.minecraft.player.getAttackStrengthScale(0.0F);
            if (attackStrengthScale < 1.0F) {
               int y = graphics.guiHeight() - 20;
               int x = screenCenter + 91 + 6;
               if (offhandArm == HumanoidArm.RIGHT) {
                  x = screenCenter - 91 - 22;
               }

               int progress = (int)(attackStrengthScale * 19.0F);
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_ATTACK_INDICATOR_BACKGROUND_SPRITE, x, y, 18, 18);
               graphics.blitSprite(
                  RenderPipelines.GUI_TEXTURED, HOTBAR_ATTACK_INDICATOR_PROGRESS_SPRITE, 18, 18, 0, 18 - progress, x, y + 18 - progress, 18, progress
               );
            }
         }
      }
   }

   private void extractSelectedItemName(final GuiGraphicsExtractor graphics) {
      if (this.toolHighlightTimer > 0 && !this.lastToolHighlight.isEmpty()) {
         MutableComponent str = Component.empty().append(this.lastToolHighlight.getHoverName()).withStyle(this.lastToolHighlight.getRarity().color());
         if (this.lastToolHighlight.has(DataComponents.CUSTOM_NAME)) {
            str.withStyle(ChatFormatting.ITALIC);
         }

         int strWidth = this.getFont().width(str);
         int x = (graphics.guiWidth() - strWidth) / 2;
         int y = graphics.guiHeight() - 59;
         if (!this.minecraft.gameMode.canHurtPlayer()) {
            y += 14;
         }

         int alpha = (int)(this.toolHighlightTimer * 256.0F / 10.0F);
         if (alpha > 255) {
            alpha = 255;
         }

         if (alpha > 0) {
            graphics.textWithBackdrop(this.getFont(), str, x, y, strWidth, ARGB.white(alpha));
         }
      }
   }

   private void extractDemoOverlay(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.isDemo()) {
         Profiler.get().push("demo");
         graphics.nextStratum();
         Component msg;
         if (this.minecraft.level.getGameTime() >= 120500L) {
            msg = DEMO_EXPIRED_TEXT;
         } else {
            msg = Component.translatable(
               "demo.remainingTime",
               StringUtil.formatTickDuration((int)(120500L - this.minecraft.level.getGameTime()), this.minecraft.level.tickRateManager().tickrate())
            );
         }

         int width = this.getFont().width(msg);
         int textX = graphics.guiWidth() - width - 10;
         int textY = 5 + this.castleMinimapReservedHeight(graphics);
         graphics.textWithBackdrop(this.getFont(), msg, textX, textY, width, -1);
         Profiler.get().pop();
      }
   }

   private void displayScoreboardSidebar(final GuiGraphicsExtractor graphics, final Objective objective) {
      boolean castleCustom = CastleClientBridge.isCustomScoreboardEnabled();
      if (castleCustom) {
         float scale = CastleClientBridge.getCastleScoreboardScale();
         float offsetX = CastleClientBridge.getCastleScoreboardX();
         float offsetY = CastleClientBridge.getCastleScoreboardY();
         if (net.minecraft.client.castle.scoreboard.CustomScoreboardLayout.useCastleSmpDefaults(this.minecraft)) {
            scale = net.minecraft.client.castle.scoreboard.CustomScoreboardLayout.CASTLE_SMP_SCALE;
            offsetX = net.minecraft.client.castle.scoreboard.CustomScoreboardLayout.CASTLE_SMP_X;
            offsetY = net.minecraft.client.castle.scoreboard.CustomScoreboardLayout.CASTLE_SMP_Y;
         }
         graphics.pose().pushMatrix();
         graphics.pose().translate(offsetX, offsetY);
         graphics.pose().translate(graphics.guiWidth(), 0.0F);
         graphics.pose().scale(scale, scale);
         graphics.pose().translate(-graphics.guiWidth(), 0.0F);
      }
      try {
      Scoreboard scoreboard = objective.getScoreboard();
      NumberFormat objectiveScoreFormat = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);

      record DisplayEntry(Component name, Component score, int scoreWidth) {
      }

      DisplayEntry[] entriesToDisplay = scoreboard.listPlayerScores(objective)
         .stream()
         .filter(input -> !input.isHidden())
         .sorted(SCORE_DISPLAY_ORDER)
         .limit(15L)
         .map(score -> {
            PlayerTeam team = scoreboard.getPlayersTeam(score.owner());
            Component ownerName = score.ownerName();
            Component name = PlayerTeam.formatNameForTeam(team, ownerName);
            Component scoreString = score.formatValue(objectiveScoreFormat);
            int scoreWidth = this.getFont().width(scoreString);
            return new DisplayEntry(name, scoreString, scoreWidth);
         })
         .toArray(DisplayEntry[]::new);
      Component objectiveDisplayName = objective.getDisplayName();
      int objectiveDisplayNameWidth = this.getFont().width(objectiveDisplayName);
      int biggestWidth = objectiveDisplayNameWidth;
      int spacerWidth = this.getFont().width(": ");

      for (DisplayEntry entry : entriesToDisplay) {
         biggestWidth = Math.max(biggestWidth, this.getFont().width(entry.name) + (entry.scoreWidth > 0 ? spacerWidth + entry.scoreWidth : 0));
      }

      int width = biggestWidth;
      int entriesCount = entriesToDisplay.length;
      int height = entriesCount * 9;
      int bottom = graphics.guiHeight() / 2 + height / 3;
      int rightPadding = 3;
      int left = graphics.guiWidth() - width - 3;
      int right = graphics.guiWidth() - 3 + 2;
      int backgroundColor = this.minecraft.options.getBackgroundColor(0.3F);
      int headerBackgroundColor = this.minecraft.options.getBackgroundColor(0.4F);
      int headerY = bottom - entriesCount * 9;
      graphics.fill(left - 2, headerY - 9 - 1, right, headerY - 1, headerBackgroundColor);
      graphics.fill(left - 2, headerY - 1, right, bottom, backgroundColor);
      graphics.text(this.getFont(), objectiveDisplayName, left + width / 2 - objectiveDisplayNameWidth / 2, headerY - 9, -1, false);

      for (int i = 0; i < entriesCount; i++) {
         DisplayEntry e = entriesToDisplay[i];
         int y = bottom - (entriesCount - i) * 9;
         graphics.text(this.getFont(), e.name, left, y, -1, false);
         graphics.text(this.getFont(), e.score, right - e.scoreWidth, y, -1, false);
      }
      } finally {
         if (castleCustom) {
            graphics.pose().popMatrix();
         }
      }
   }

   private @Nullable Player getCameraPlayer() {
      return this.minecraft.getCameraEntity() instanceof Player player ? player : null;
   }

   private @Nullable LivingEntity getPlayerVehicleWithHealth() {
      Player player = this.getCameraPlayer();
      if (player != null) {
         Entity vehicle = player.getVehicle();
         if (vehicle == null) {
            return null;
         }

         if (vehicle instanceof LivingEntity livingEntity) {
            return livingEntity;
         }
      }

      return null;
   }

   private int getVehicleMaxHearts(final @Nullable LivingEntity vehicle) {
      if (vehicle != null && vehicle.showVehicleHealth()) {
         float maxVehicleHealth = vehicle.getMaxHealth();
         int hearts = (int)(maxVehicleHealth + 0.5F) / 2;
         if (hearts > 30) {
            hearts = 30;
         }

         return hearts;
      } else {
         return 0;
      }
   }

   private int getVisibleVehicleHeartRows(final int hearts) {
      return (int)Math.ceil(hearts / 10.0);
   }

   private void extractPlayerHealth(final GuiGraphicsExtractor graphics) {
      Player player = this.getCameraPlayer();
      if (player != null) {
         int currentHealth = Mth.ceil(player.getHealth());
         boolean blink = this.healthBlinkTime > this.tickCount && (this.healthBlinkTime - this.tickCount) / 3L % 2L == 1L;
         long timeMillis = Util.getMillis();
         if (currentHealth < this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = timeMillis;
            this.healthBlinkTime = this.tickCount + 20;
         } else if (currentHealth > this.lastHealth && player.invulnerableTime > 0) {
            this.lastHealthTime = timeMillis;
            this.healthBlinkTime = this.tickCount + 10;
         }

         if (timeMillis - this.lastHealthTime > 1000L) {
            this.displayHealth = currentHealth;
            this.lastHealthTime = timeMillis;
         }

         this.lastHealth = currentHealth;
         int oldHealth = this.displayHealth;
         this.random.setSeed(this.tickCount * 312871);
         int xLeft = graphics.guiWidth() / 2 - 91;
         int xRight = graphics.guiWidth() / 2 + 91;
         int yLineBase = graphics.guiHeight() - 39;
         float maxHealth = Math.max((float)player.getAttributeValue(Attributes.MAX_HEALTH), Math.max(oldHealth, currentHealth));
         int totalAbsorption = Mth.ceil(player.getAbsorptionAmount());
         int numHealthRows = Mth.ceil((maxHealth + totalAbsorption) / 2.0F / 10.0F);
         int healthRowHeight = Math.max(10 - (numHealthRows - 2), 3);
         int yLineAir = yLineBase - 10;
         int heartOffsetIndex = -1;
         if (player.hasEffect(MobEffects.REGENERATION)) {
            heartOffsetIndex = this.tickCount % Mth.ceil(maxHealth + 5.0F);
         }

         Profiler.get().push("armor");
         extractArmor(graphics, player, yLineBase, numHealthRows, healthRowHeight, xLeft);
         Profiler.get().popPush("health");
         this.extractHearts(graphics, player, xLeft, yLineBase, healthRowHeight, heartOffsetIndex, maxHealth, currentHealth, oldHealth, totalAbsorption, blink);
         LivingEntity vehicleWithHearts = this.getPlayerVehicleWithHealth();
         int vehicleHearts = this.getVehicleMaxHearts(vehicleWithHearts);
         if (vehicleHearts == 0) {
            Profiler.get().popPush("food");
            this.extractFood(graphics, player, yLineBase, xRight);
            yLineAir -= 10;
         }

         Profiler.get().popPush("air");
         this.extractAirBubbles(graphics, player, vehicleHearts, yLineAir, xRight);
         Profiler.get().pop();
      }
   }

   private static void extractArmor(
      final GuiGraphicsExtractor graphics, final Player player, final int yLineBase, final int numHealthRows, final int healthRowHeight, final int xLeft
   ) {
      int armor = player.getArmorValue();
      if (armor > 0) {
         int yLineArmor = yLineBase - (numHealthRows - 1) * healthRowHeight - 10;

         for (int i = 0; i < 10; i++) {
            int xo = xLeft + i * 8;
            if (i * 2 + 1 < armor) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_FULL_SPRITE, xo, yLineArmor, 9, 9);
            }

            if (i * 2 + 1 == armor) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_HALF_SPRITE, xo, yLineArmor, 9, 9);
            }

            if (i * 2 + 1 > armor) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ARMOR_EMPTY_SPRITE, xo, yLineArmor, 9, 9);
            }
         }
      }
   }

   private void extractHearts(
      final GuiGraphicsExtractor graphics,
      final Player player,
      final int xLeft,
      final int yLineBase,
      final int healthRowHeight,
      final int heartOffsetIndex,
      final float maxHealth,
      final int currentHealth,
      final int oldHealth,
      final int absorption,
      final boolean blink
   ) {
      Hud.HeartType type = Hud.HeartType.forPlayer(player);
      boolean isHardcore = player.level().getLevelData().isHardcore();
      int healthContainerCount = Mth.ceil(maxHealth / 2.0);
      int absorptionContainerCount = Mth.ceil(absorption / 2.0);
      int maxHealthHalvesCount = healthContainerCount * 2;

      for (int containerIndex = healthContainerCount + absorptionContainerCount - 1; containerIndex >= 0; containerIndex--) {
         int row = containerIndex / 10;
         int column = containerIndex % 10;
         int xo = xLeft + column * 8;
         int yo = yLineBase - row * healthRowHeight;
         if (currentHealth + absorption <= 4) {
            yo += this.random.nextInt(2);
         }

         if (containerIndex < healthContainerCount && containerIndex == heartOffsetIndex) {
            yo -= 2;
         }

         this.extractHeart(graphics, Hud.HeartType.CONTAINER, xo, yo, isHardcore, blink, false);
         int halves = containerIndex * 2;
         boolean isAbsorptionHeart = containerIndex >= healthContainerCount;
         if (isAbsorptionHeart) {
            int absorptionHalves = halves - maxHealthHalvesCount;
            if (absorptionHalves < absorption) {
               boolean halfHeart = absorptionHalves + 1 == absorption;
               this.extractHeart(graphics, type == Hud.HeartType.WITHERED ? type : Hud.HeartType.ABSORBING, xo, yo, isHardcore, false, halfHeart);
            }
         }

         if (blink && halves < oldHealth) {
            boolean halfHeart = halves + 1 == oldHealth;
            this.extractHeart(graphics, type, xo, yo, isHardcore, true, halfHeart);
         }

         if (halves < currentHealth) {
            boolean halfHeart = halves + 1 == currentHealth;
            this.extractHeart(graphics, type, xo, yo, isHardcore, false, halfHeart);
         }
      }
   }

   private void extractHeart(
      final GuiGraphicsExtractor graphics,
      final Hud.HeartType type,
      final int xo,
      final int yo,
      final boolean isHardcore,
      final boolean blinks,
      final boolean half
   ) {
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, type.getSprite(isHardcore, half, blinks), xo, yo, 9, 9);
   }

   private void extractAirBubbles(final GuiGraphicsExtractor graphics, final Player player, final int vehicleHearts, int yLineAir, final int xRight) {
      int maxAirSupplyTicks = player.getMaxAirSupply();
      int currentAirSupplyTicks = Math.clamp(player.getAirSupply(), 0, maxAirSupplyTicks);
      boolean isUnderWater = player.isEyeInFluid(FluidTags.WATER);
      if (isUnderWater || currentAirSupplyTicks < maxAirSupplyTicks) {
         yLineAir = this.getAirBubbleYLine(vehicleHearts, yLineAir);
         int fullAirBubbles = getCurrentAirSupplyBubble(currentAirSupplyTicks, maxAirSupplyTicks, -2);
         int poppingAirBubblePosition = getCurrentAirSupplyBubble(currentAirSupplyTicks, maxAirSupplyTicks, 0);
         int emptyAirBubbles = 10
            - getCurrentAirSupplyBubble(currentAirSupplyTicks, maxAirSupplyTicks, getEmptyBubbleDelayDuration(currentAirSupplyTicks, isUnderWater));
         boolean isPoppingBubble = fullAirBubbles != poppingAirBubblePosition;
         if (!isUnderWater) {
            this.lastBubblePopSoundPlayed = 0;
         }

         for (int airBubble = 1; airBubble <= 10; airBubble++) {
            int airBubbleXPos = xRight - (airBubble - 1) * 8 - 9;
            if (airBubble <= fullAirBubbles) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR_SPRITE, airBubbleXPos, yLineAir, 9, 9);
            } else if (isPoppingBubble && airBubble == poppingAirBubblePosition && isUnderWater) {
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR_POPPING_SPRITE, airBubbleXPos, yLineAir, 9, 9);
               this.playAirBubblePoppedSound(airBubble, player, emptyAirBubbles);
            } else if (airBubble > 10 - emptyAirBubbles) {
               int wobbleYOffset = emptyAirBubbles == 10 && this.tickCount % 2 == 0 ? this.random.nextInt(2) : 0;
               graphics.blitSprite(RenderPipelines.GUI_TEXTURED, AIR_EMPTY_SPRITE, airBubbleXPos, yLineAir + wobbleYOffset, 9, 9);
            }
         }
      }
   }

   private int getAirBubbleYLine(final int vehicleHearts, int yLineAir) {
      int rowOffset = this.getVisibleVehicleHeartRows(vehicleHearts) - 1;
      return yLineAir - rowOffset * 10;
   }

   private static int getCurrentAirSupplyBubble(final int currentAirSupplyTicks, final int maxAirSupplyTicks, final int tickOffset) {
      return Mth.ceil((float)((currentAirSupplyTicks + tickOffset) * 10) / maxAirSupplyTicks);
   }

   private static int getEmptyBubbleDelayDuration(final int currentAirSupplyTicks, final boolean isUnderWater) {
      return currentAirSupplyTicks != 0 && isUnderWater ? 1 : 0;
   }

   private void playAirBubblePoppedSound(final int bubble, final Player player, final int emptyAirBubbles) {
      if (this.lastBubblePopSoundPlayed != bubble) {
         float soundVolume = 0.5F + 0.1F * Math.max(0, emptyAirBubbles - 3 + 1);
         float soundPitch = 1.0F + 0.1F * Math.max(0, emptyAirBubbles - 5 + 1);
         player.playSound(SoundEvents.BUBBLE_POP, soundVolume, soundPitch);
         this.lastBubblePopSoundPlayed = bubble;
      }
   }

   private void extractFood(final GuiGraphicsExtractor graphics, final Player player, final int yLineBase, final int xRight) {
      FoodData foodData = player.getFoodData();
      int food = foodData.getFoodLevel();

      for (int i = 0; i < 10; i++) {
         int yo = yLineBase;
         Identifier empty;
         Identifier half;
         Identifier full;
         if (player.hasEffect(MobEffects.HUNGER)) {
            empty = FOOD_EMPTY_HUNGER_SPRITE;
            half = FOOD_HALF_HUNGER_SPRITE;
            full = FOOD_FULL_HUNGER_SPRITE;
         } else {
            empty = FOOD_EMPTY_SPRITE;
            half = FOOD_HALF_SPRITE;
            full = FOOD_FULL_SPRITE;
         }

         if (player.getFoodData().getSaturationLevel() <= 0.0F && this.tickCount % (food * 3 + 1) == 0) {
            yo += this.random.nextInt(3) - 1;
         }

         int xo = xRight - i * 8 - 9;
         graphics.blitSprite(RenderPipelines.GUI_TEXTURED, empty, xo, yo, 9, 9);
         if (i * 2 + 1 < food) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, full, xo, yo, 9, 9);
         }

         if (i * 2 + 1 == food) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, half, xo, yo, 9, 9);
         }
      }

      // Must run last: the rim is drawn over the vanilla icons so it replaces
      // their black outline instead of being covered by it.
      this.extractCastleSaturationOverlay(graphics, player, yLineBase, xRight);
   }

   /**
    * Castle Client: AppleSkin-style saturation overlay. The vanilla hunger
    * icons are left untouched; each icon covered by the player's saturation
    * gets its cloned, hollowed, gold rim sprite drawn on top, so the black
    * outline becomes the saturation colour (one full bar = 20 saturation).
    */
   private void extractCastleSaturationOverlay(
      final GuiGraphicsExtractor graphics, final Player player, final int yLineBase, final int xRight
   ) {
      if (!CastleClientBridge.isAppleSkinEnabled()) {
         return;
      }

      float saturation = player.getFoodData().getSaturationLevel();
      if (saturation <= 0.0F) {
         return;
      }

      int width = Math.round(81.0F * Mth.clamp(saturation / 20.0F, 0.0F, 1.0F));
      if (width <= 0) {
         return;
      }

      // Hunger keeps its own tinted sprite family, exactly like vanilla.
      Identifier rim = player.hasEffect(MobEffects.HUNGER)
         ? FOOD_EMPTY_SATURATION_HUNGER_SPRITE
         : FOOD_EMPTY_SATURATION_SPRITE;

      // Icons fill from the right, 8 px apart and 9 px wide, so the leftmost
      // covered icon is usually only partially inside the saturation span.
      for (int i = 0; i < 10; i++) {
         int covered = Math.min(9, width - i * 8);
         if (covered <= 0) {
            break;
         }

         int xo = xRight - i * 8 - 9;
         boolean partial = covered < 9;
         if (partial) {
            graphics.enableScissor(xo + 9 - covered, yLineBase, xo + 9, yLineBase + 9);
         }

         graphics.blitSprite(RenderPipelines.GUI_TEXTURED, rim, xo, yLineBase, 9, 9);

         if (partial) {
            graphics.disableScissor();
         }
      }
   }

   private void extractVehicleHealth(final GuiGraphicsExtractor graphics) {
      LivingEntity vehicleWithHearts = this.getPlayerVehicleWithHealth();
      if (vehicleWithHearts != null) {
         int hearts = this.getVehicleMaxHearts(vehicleWithHearts);
         if (hearts != 0) {
            int currentHealth = (int)Math.ceil(vehicleWithHearts.getHealth());
            Profiler.get().popPush("mountHealth");
            int yLine1 = graphics.guiHeight() - 39;
            int xRight = graphics.guiWidth() / 2 + 91;
            int yo = yLine1;

            for (int baseHealth = 0; hearts > 0; baseHealth += 20) {
               int rowHearts = Math.min(hearts, 10);
               hearts -= rowHearts;

               for (int i = 0; i < rowHearts; i++) {
                  int xo = xRight - i * 8 - 9;
                  graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_VEHICLE_CONTAINER_SPRITE, xo, yo, 9, 9);
                  if (i * 2 + 1 + baseHealth < currentHealth) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_VEHICLE_FULL_SPRITE, xo, yo, 9, 9);
                  }

                  if (i * 2 + 1 + baseHealth == currentHealth) {
                     graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_VEHICLE_HALF_SPRITE, xo, yo, 9, 9);
                  }
               }

               yo -= 10;
            }
         }
      }
   }

   private void extractTextureOverlay(final GuiGraphicsExtractor graphics, final Identifier texture, final float alpha) {
      int color = ARGB.white(alpha);
      graphics.blit(
         RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, graphics.guiWidth(), graphics.guiHeight(), graphics.guiWidth(), graphics.guiHeight(), color
      );
   }

   private void extractSpyglassOverlay(final GuiGraphicsExtractor graphics, final float scale) {
      float srcWidth = Math.min(graphics.guiWidth(), graphics.guiHeight());
      float srcHeight = srcWidth;
      float ratio = Math.min(graphics.guiWidth() / srcWidth, graphics.guiHeight() / srcHeight) * scale;
      int width = Mth.floor(srcWidth * ratio);
      int height = Mth.floor(srcHeight * ratio);
      int left = (graphics.guiWidth() - width) / 2;
      int top = (graphics.guiHeight() - height) / 2;
      int right = left + width;
      int bottom = top + height;
      graphics.blit(RenderPipelines.GUI_TEXTURED, SPYGLASS_SCOPE_LOCATION, left, top, 0.0F, 0.0F, width, height, width, height);
      graphics.fill(RenderPipelines.GUI, 0, bottom, graphics.guiWidth(), graphics.guiHeight(), -16777216);
      graphics.fill(RenderPipelines.GUI, 0, 0, graphics.guiWidth(), top, -16777216);
      graphics.fill(RenderPipelines.GUI, 0, top, left, bottom, -16777216);
      graphics.fill(RenderPipelines.GUI, right, top, graphics.guiWidth(), bottom, -16777216);
   }

   private void updateVignetteBrightness(final Entity camera) {
      BlockPos blockPos = BlockPos.containing(camera.getX(), camera.getEyeY(), camera.getZ());
      float levelBrightness = Lightmap.getBrightness(camera.level().dimensionType(), camera.level().getMaxLocalRawBrightness(blockPos));
      float brightness = Mth.clamp(1.0F - levelBrightness, 0.0F, 1.0F);
      this.vignetteBrightness = this.vignetteBrightness + (brightness - this.vignetteBrightness) * 0.01F;
   }

   private void extractVignette(final GuiGraphicsExtractor graphics, final @Nullable Entity camera) {
      WorldBorder worldBorder = this.minecraft.level.getWorldBorder();
      float borderWarningStrength = 0.0F;
      if (camera != null) {
         float distToBorder = (float)worldBorder.getDistanceToBorder(camera);
         double movingBlocksThreshold = Math.min(
            worldBorder.getLerpSpeed() * worldBorder.getWarningTime(), Math.abs(worldBorder.getLerpTarget() - worldBorder.getSize())
         );
         double warningDistance = Math.max(worldBorder.getWarningBlocks(), movingBlocksThreshold);
         if (distToBorder < warningDistance) {
            borderWarningStrength = 1.0F - (float)(distToBorder / warningDistance);
         }
      }

      float brightness = Mth.clamp(this.vignetteBrightness, 0.0F, 1.0F);
      int color;
      if (borderWarningStrength > 0.0F) {
         borderWarningStrength = Mth.clamp(borderWarningStrength, 0.0F, 1.0F);
         float red = brightness * (1.0F - borderWarningStrength);
         float greenBlue = brightness + (1.0F - brightness) * borderWarningStrength;
         color = ARGB.colorFromFloat(1.0F, red, greenBlue, greenBlue);
      } else {
         color = ARGB.colorFromFloat(1.0F, brightness, brightness, brightness);
      }

      graphics.blit(
         RenderPipelines.VIGNETTE,
         VIGNETTE_LOCATION,
         0,
         0,
         0.0F,
         0.0F,
         graphics.guiWidth(),
         graphics.guiHeight(),
         graphics.guiWidth(),
         graphics.guiHeight(),
         color
      );
   }

   private void extractPortalOverlay(final GuiGraphicsExtractor graphics, float alpha) {
      if (alpha < 1.0F) {
         alpha *= alpha;
         alpha *= alpha;
         alpha = alpha * 0.8F + 0.2F;
      }

      int color = ARGB.white(alpha);
      TextureAtlasSprite slot = this.minecraft.getModelManager().getBlockStateModelSet().getParticleMaterial(Blocks.NETHER_PORTAL.defaultBlockState()).sprite();
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, slot, 0, 0, graphics.guiWidth(), graphics.guiHeight(), color);
   }

   private void extractConfusionOverlay(final GuiGraphicsExtractor graphics, final float strength) {
      int screenWidth = graphics.guiWidth();
      int screenHeight = graphics.guiHeight();
      graphics.pose().pushMatrix();
      float size = Mth.lerp(strength, 2.0F, 1.0F);
      graphics.pose().translate(screenWidth / 2.0F, screenHeight / 2.0F);
      graphics.pose().scale(size, size);
      graphics.pose().translate(-screenWidth / 2.0F, -screenHeight / 2.0F);
      float red = 0.2F * strength;
      float green = 0.4F * strength;
      float blue = 0.2F * strength;
      graphics.blit(
         RenderPipelines.GUI_NAUSEA_OVERLAY,
         NAUSEA_LOCATION,
         0,
         0,
         0.0F,
         0.0F,
         screenWidth,
         screenHeight,
         screenWidth,
         screenHeight,
         ARGB.colorFromFloat(1.0F, red, green, blue)
      );
      graphics.pose().popMatrix();
   }

   private void extractSlot(
      final GuiGraphicsExtractor graphics,
      final int x,
      final int y,
      final DeltaTracker deltaTracker,
      final Player player,
      final ItemStack itemStack,
      final int seed
   ) {
      if (!itemStack.isEmpty()) {
         float pop = itemStack.getPopTime() - deltaTracker.getGameTimeDeltaPartialTick(false);
         if (pop > 0.0F) {
            float squeeze = 1.0F + pop / 5.0F;
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 8, y + 12);
            graphics.pose().scale(1.0F / squeeze, (squeeze + 1.0F) / 2.0F);
            graphics.pose().translate(-(x + 8), -(y + 12));
         }

         graphics.item(player, itemStack, x, y, seed);
         if (pop > 0.0F) {
            graphics.pose().popMatrix();
         }

         graphics.itemDecorations(this.minecraft.font, itemStack, x, y);
      }
   }

   public void tick(final boolean pause) {
      this.tickAutosaveIndicator();
      if (!pause) {
         this.tick();
      }
   }

   private void tick() {
      if (this.overlayMessageTime > 0) {
         this.overlayMessageTime--;
      }

      if (this.titleTime > 0) {
         this.titleTime--;
         if (this.titleTime <= 0) {
            this.title = null;
            this.subtitle = null;
         }
      }

      this.tickCount++;
      Entity camera = this.minecraft.getCameraEntity();
      if (camera != null) {
         this.updateVignetteBrightness(camera);
      }

      if (this.minecraft.player != null) {
         ItemStack selected = this.minecraft.player.getInventory().getSelectedItem();
         if (selected.isEmpty()) {
            this.toolHighlightTimer = 0;
         } else if (this.lastToolHighlight.isEmpty()
            || !selected.is(this.lastToolHighlight.getItem())
            || !selected.getHoverName().equals(this.lastToolHighlight.getHoverName())) {
            this.toolHighlightTimer = (int)(40.0 * this.minecraft.options.notificationDisplayTime().get());
         } else if (this.toolHighlightTimer > 0) {
            this.toolHighlightTimer--;
         }

         this.lastToolHighlight = selected;
      }

      this.chat.tick();
   }

   private void tickAutosaveIndicator() {
      MinecraftServer server = this.minecraft.getSingleplayerServer();
      boolean isAutosaving = server != null && server.isCurrentlySaving();
      this.lastAutosaveIndicatorValue = this.autosaveIndicatorValue;
      this.autosaveIndicatorValue = Mth.lerp(0.2F, this.autosaveIndicatorValue, isAutosaving ? 1.0F : 0.0F);
   }

   public void setNowPlaying(final Component string) {
      Component message = Component.translatable("record.nowPlaying", string);
      this.setOverlayMessage(message, true);
      this.minecraft.getNarrator().saySystemNow(message);
   }

   public void setOverlayMessage(final Component string, final boolean animate) {
      this.overlayMessageString = string;
      this.overlayMessageTime = 60;
      this.animateOverlayMessageColor = animate;
   }

   public void setTimes(final int fadeInTime, final int stayTime, final int fadeOutTime) {
      if (fadeInTime >= 0) {
         this.titleFadeInTime = fadeInTime;
      }

      if (stayTime >= 0) {
         this.titleStayTime = stayTime;
      }

      if (fadeOutTime >= 0) {
         this.titleFadeOutTime = fadeOutTime;
      }

      if (this.titleTime > 0) {
         this.titleTime = this.titleFadeInTime + this.titleStayTime + this.titleFadeOutTime;
      }
   }

   public void setSubtitle(final Component subtitle) {
      this.subtitle = subtitle;
   }

   public void setTitle(final Component title) {
      this.title = title;
      this.titleTime = this.titleFadeInTime + this.titleStayTime + this.titleFadeOutTime;
   }

   public void clearTitles() {
      this.title = null;
      this.subtitle = null;
      this.titleTime = 0;
   }

   public ChatComponent getChat() {
      return this.chat;
   }

   public WaypointStyleManager getWaypointStyles() {
      return this.waypointStyles;
   }

   public int getGuiTicks() {
      return this.tickCount;
   }

   public Font getFont() {
      return this.minecraft.font;
   }

   public SpectatorGui getSpectatorGui() {
      return this.spectatorGui;
   }

   public PlayerTabOverlay getTabList() {
      return this.tabList;
   }

   public void onDisconnected() {
      this.tabList.reset();
      this.bossOverlay.reset();
      this.minecraft.gui.toastManager().clear();
      this.debugOverlay.reset();
      this.chat.clearMessages(true);
      this.clearTitles();
      this.resetTitleTimes();
   }

   public BossHealthOverlay getBossOverlay() {
      return this.bossOverlay;
   }

   public DebugScreenOverlay getDebugOverlay() {
      return this.debugOverlay;
   }

   public void clearCache() {
      this.debugOverlay.clearChunkCache();
   }

   public void extractSavingIndicator(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
      if (this.minecraft.options.showAutosaveIndicator().get() && (this.autosaveIndicatorValue > 0.0F || this.lastAutosaveIndicatorValue > 0.0F)) {
         int alpha = Mth.floor(
            255.0F * Mth.clamp(Mth.lerp(deltaTracker.getRealtimeDeltaTicks(), this.lastAutosaveIndicatorValue, this.autosaveIndicatorValue), 0.0F, 1.0F)
         );
         if (alpha > 0) {
            Font font = this.getFont();
            int width = font.width(SAVING_TEXT);
            int color = ARGB.color(alpha, -1);
            int textX = graphics.guiWidth() - width - 5;
            int textY = graphics.guiHeight() - 9 - 5;
            graphics.nextStratum();
            graphics.textWithBackdrop(font, SAVING_TEXT, textX, textY, width, color);
         }
      }
   }

   private boolean willPrioritizeExperienceInfo() {
      return this.minecraft.player.experienceDisplayStartTick + 100 > this.minecraft.player.tickCount;
   }

   private boolean willPrioritizeJumpInfo() {
      return this.minecraft.player.getJumpRidingScale() > 0.0F
         || Optionull.mapOrDefault(this.minecraft.player.jumpableVehicle(), PlayerRideableJumping::getJumpCooldown, 0) > 0;
   }

   private Hud.ContextualInfo nextContextualInfoState() {
      boolean canShowLocatorInfo = this.minecraft.player.connection.getWaypointManager().hasWaypoints();
      boolean canShowVehicleJumpInfo = this.minecraft.player.jumpableVehicle() != null;
      boolean canShowExperienceInfo = this.minecraft.gameMode.hasExperience();
      if (canShowLocatorInfo) {
         if (canShowVehicleJumpInfo && this.willPrioritizeJumpInfo()) {
            return Hud.ContextualInfo.JUMPABLE_VEHICLE;
         } else {
            return canShowExperienceInfo && this.willPrioritizeExperienceInfo() ? Hud.ContextualInfo.EXPERIENCE : Hud.ContextualInfo.LOCATOR;
         }
      } else if (canShowVehicleJumpInfo) {
         return Hud.ContextualInfo.JUMPABLE_VEHICLE;
      } else {
         return canShowExperienceInfo ? Hud.ContextualInfo.EXPERIENCE : Hud.ContextualInfo.EMPTY;
      }
   }

   private enum ContextualInfo {
      EMPTY,
      EXPERIENCE,
      LOCATOR,
      JUMPABLE_VEHICLE;
   }

   private enum HeartType {
      CONTAINER(
         Identifier.withDefaultNamespace("hud/heart/container"),
         Identifier.withDefaultNamespace("hud/heart/container_blinking"),
         Identifier.withDefaultNamespace("hud/heart/container"),
         Identifier.withDefaultNamespace("hud/heart/container_blinking"),
         Identifier.withDefaultNamespace("hud/heart/container_hardcore"),
         Identifier.withDefaultNamespace("hud/heart/container_hardcore_blinking"),
         Identifier.withDefaultNamespace("hud/heart/container_hardcore"),
         Identifier.withDefaultNamespace("hud/heart/container_hardcore_blinking")
      ),
      NORMAL(
         Identifier.withDefaultNamespace("hud/heart/full"),
         Identifier.withDefaultNamespace("hud/heart/full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/half"),
         Identifier.withDefaultNamespace("hud/heart/half_blinking"),
         Identifier.withDefaultNamespace("hud/heart/hardcore_full"),
         Identifier.withDefaultNamespace("hud/heart/hardcore_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/hardcore_half"),
         Identifier.withDefaultNamespace("hud/heart/hardcore_half_blinking")
      ),
      POISIONED(
         Identifier.withDefaultNamespace("hud/heart/poisoned_full"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_half"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_half_blinking"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_hardcore_full"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_hardcore_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_hardcore_half"),
         Identifier.withDefaultNamespace("hud/heart/poisoned_hardcore_half_blinking")
      ),
      WITHERED(
         Identifier.withDefaultNamespace("hud/heart/withered_full"),
         Identifier.withDefaultNamespace("hud/heart/withered_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/withered_half"),
         Identifier.withDefaultNamespace("hud/heart/withered_half_blinking"),
         Identifier.withDefaultNamespace("hud/heart/withered_hardcore_full"),
         Identifier.withDefaultNamespace("hud/heart/withered_hardcore_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/withered_hardcore_half"),
         Identifier.withDefaultNamespace("hud/heart/withered_hardcore_half_blinking")
      ),
      ABSORBING(
         Identifier.withDefaultNamespace("hud/heart/absorbing_full"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_half"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_half_blinking"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_hardcore_full"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_hardcore_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_hardcore_half"),
         Identifier.withDefaultNamespace("hud/heart/absorbing_hardcore_half_blinking")
      ),
      FROZEN(
         Identifier.withDefaultNamespace("hud/heart/frozen_full"),
         Identifier.withDefaultNamespace("hud/heart/frozen_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/frozen_half"),
         Identifier.withDefaultNamespace("hud/heart/frozen_half_blinking"),
         Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_full"),
         Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_full_blinking"),
         Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_half"),
         Identifier.withDefaultNamespace("hud/heart/frozen_hardcore_half_blinking")
      );

      private final Identifier full;
      private final Identifier fullBlinking;
      private final Identifier half;
      private final Identifier halfBlinking;
      private final Identifier hardcoreFull;
      private final Identifier hardcoreFullBlinking;
      private final Identifier hardcoreHalf;
      private final Identifier hardcoreHalfBlinking;

      HeartType(
         final Identifier full,
         final Identifier fullBlinking,
         final Identifier half,
         final Identifier halfBlinking,
         final Identifier hardcoreFull,
         final Identifier hardcoreFullBlinking,
         final Identifier hardcoreHalf,
         final Identifier hardcoreHalfBlinking
      ) {
         this.full = full;
         this.fullBlinking = fullBlinking;
         this.half = half;
         this.halfBlinking = halfBlinking;
         this.hardcoreFull = hardcoreFull;
         this.hardcoreFullBlinking = hardcoreFullBlinking;
         this.hardcoreHalf = hardcoreHalf;
         this.hardcoreHalfBlinking = hardcoreHalfBlinking;
      }

      public Identifier getSprite(final boolean isHardcore, final boolean isHalf, final boolean isBlink) {
         if (!isHardcore) {
            if (isHalf) {
               return isBlink ? this.halfBlinking : this.half;
            } else {
               return isBlink ? this.fullBlinking : this.full;
            }
         } else if (isHalf) {
            return isBlink ? this.hardcoreHalfBlinking : this.hardcoreHalf;
         } else {
            return isBlink ? this.hardcoreFullBlinking : this.hardcoreFull;
         }
      }

      private static Hud.HeartType forPlayer(final Player player) {
         Hud.HeartType type;
         if (player.hasEffect(MobEffects.POISON)) {
            type = POISIONED;
         } else if (player.hasEffect(MobEffects.WITHER)) {
            type = WITHERED;
         } else if (player.isFullyFrozen()) {
            type = FROZEN;
         } else {
            type = NORMAL;
         }

         return type;
      }
   }

   /** Castle Client: fixed-size sliding window of click timestamps for CPS. */
   private static final class CastleClickCounter {
      private static final int WINDOW_MILLIS = 1000;
      private final long[] times = new long[64];
      private int head;
      private int size;

      void record(final long now) {
         if (this.size == this.times.length) {
            this.head = (this.head + 1) % this.times.length;
            this.size--;
         }

         this.times[(this.head + this.size) % this.times.length] = now;
         this.size++;
      }

      int count(final long now) {
         while (this.size > 0 && now - this.times[this.head] > WINDOW_MILLIS) {
            this.head = (this.head + 1) % this.times.length;
            this.size--;
         }

         return this.size;
      }
   }
}
