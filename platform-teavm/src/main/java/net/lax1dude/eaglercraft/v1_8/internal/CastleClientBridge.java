/*
 * Copyright (c) 2025 lax1dude. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
 * NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 */

package net.lax1dude.eaglercraft.v1_8.internal;

import org.teavm.jso.JSBody;

/**
 * Web implementation of the Castle Client shell bridge. The overlay itself is
 * plain DOM; this only asks the page to open or close it.
 */
public class CastleClientBridge {

	@JSBody(params = {}, script = "if (typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.mods && window.CastleClient.mods.toggle) {"
			+ " window.CastleClient.mods.toggle(); }")
	public static native void toggleModMenu();

	/**
	 * True while the Fullbright mod is enabled. The shell keeps the flag in sync
	 * with the mod menu and localStorage; the lightmap reads it every frame.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.fullbright);")
	public static native boolean isFullbright();

	/**
	 * True while the Keystrokes mod is enabled. The HUD reads it every frame.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.keystrokes);")
	public static native boolean isKeystrokesEnabled();

	/**
	 * True while the AppleSkin mod is enabled. The HUD and item tooltips read it.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.appleSkin);")
	public static native boolean isAppleSkinEnabled();

	/**
	 * True while the Totem Counter mod is enabled. The HUD reads it every frame.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.totemCounter);")
	public static native boolean isTotemCounterEnabled();

	/**
	 * True while the Minimap mod is enabled. The HUD reads it every frame.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.minimap);")
	public static native boolean isMinimapEnabled();

	/**
	 * True while the Armor HUD mod is enabled. The HUD reads it every frame.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.armorHud);")
	public static native boolean isArmorHudEnabled();

	/**
	 * True while the Smaller Tools mod is enabled. The first-person item
	 * renderer shrinks the held item while this is on.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.smallerTools);")
	public static native boolean isSmallerToolsEnabled();

	/**
	 * True while the No Hurt Cam mod is enabled. The camera shake from taking
	 * damage is skipped while this is on.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.noHurtCam);")
	public static native boolean isNoHurtCamEnabled();

	/**
	 * True while the Dynamic FOV mod is enabled. When off, sprinting, speed
	 * effects and other movement modifiers no longer change the field of view.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.dynamicFov);")
	public static native boolean isDynamicFovEnabled();

	/**
	 * True while the Entity Culling mod is enabled. Distant entities and entities
	 * hidden behind blocks are skipped before their render state is extracted.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.entityCulling);")
	public static native boolean isEntityCullingEnabled();

	/**
	 * True while the No Glint mod is enabled. Enchanted items render without the
	 * enchantment glint overlay.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.noGlint);")
	public static native boolean isNoGlintEnabled();

	/**
	 * True while the Visual FPS Boosts mod is enabled. It lowers the internal
	 * render resolution and applies entity, particle and block-entity budgets.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.visualFpsBoosts);")
	public static native boolean isVisualFpsBoostsEnabled();

	/**
	 * Internal render resolution multiplier. The browser canvas keeps its CSS
	 * size, so the backing store is simply rendered smaller and upscaled by the
	 * compositor. 1.0 = native resolution.
	 */
	public static float renderScale() {
		return isVisualFpsBoostsEnabled() ? 0.7F : 1.0F;
	}

	/**
	 * True while the Health Bars mod is enabled. The HUD projects living
	 * entities to the screen and draws a small bar above each one.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.healthBars);")
	public static native boolean isHealthBarsEnabled();

	/**
	 * True while the Fast Crystals mod is enabled. Attacking an end crystal
	 * removes it from the client immediately instead of waiting for the server's
	 * removal packet, so the next placement ray does not hit the old crystal.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.fastCrystals);")
	public static native boolean isFastCrystalsEnabled();

	/**
	 * True while the Anchor Optimizer mod is enabled. A detonated respawn
	 * anchor is removed from the client level so the next placement can
	 * happen immediately.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.anchorOptimizer);")
	public static native boolean isAnchorOptimizerEnabled();

	/**
	 * True while the Block Outline mod is enabled. The selected block outline is
	 * drawn with the player's configured colour instead of vanilla black.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.blockOutline);")
	public static native boolean isBlockOutlineEnabled();

	/**
	 * ARGB colour for the Block Outline mod, seeded by the web shell from the
	 * per-mod settings panel. -1 means "not configured" and keeps vanilla black.
	 */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return -1;"
			+ " var c = window.CastleClient.blockOutlineColor;"
			+ " return (typeof c === \"number\") ? (c | 0) : -1;")
	public static native int getCastleBlockOutlineColor();

	/**
	 * True while the Low Fire mod is enabled. The first-person fire overlay is
	 * pushed lower on screen so it blocks less of the view.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.lowFire);")
	public static native boolean isLowFireEnabled();

	/**
	 * True while the Shulker Tooltips mod is enabled. Shulker boxes show their
	 * full 9x3 contents grid in the item tooltip.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.shulkerTooltips);")
	public static native boolean isShulkerTooltipsEnabled();

	/**
	 * True while the Smart Hitboxes mod is enabled. Only the entity under the
	 * crosshair, within vanilla reach, is outlined instead of every entity.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.smartHitboxes);")
	public static native boolean isSmartHitboxesEnabled();

	/**
	 * True while the Mouse Tweaks mod is enabled. Scrolling over a slot performs
	 * the same server-authoritative quick-move a shift-click would.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.mouseTweaks);")
	public static native boolean isMouseTweaksEnabled();

	/**
	 * True while the Schematics mod is enabled. Loads .litematic/.schem/.nbt files
	 * and draws the blocks still missing as ghost outlines.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.schematics);")
	public static native boolean isSchematicsEnabled();

	/**
	 * True while the Waypoints mod is enabled. N marks a waypoint, U lists them,
	 * and they are drawn over the world and on the minimap.
	 */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.waypoints);")
	public static native boolean isWaypointsEnabled();

	/**
	 * Reads a rebindable key from the shell as a GLFW key code. The shell stores
	 * one entry per action in {@code CastleClient.keybinds}; a missing entry uses
	 * the game's hard-coded default, which is also what every desktop target uses.
	 */
	@JSBody(params = { "action", "fallback" }, script = "if (typeof window === \"undefined\" || !window.CastleClient"
			+ " || !window.CastleClient.keybinds) return fallback | 0;"
			+ " var v = window.CastleClient.keybinds[action];"
			+ " return (typeof v === \"number\") ? (v | 0) : (fallback | 0);")
	public static native int getCastleKeybind(String action, int fallback);

	/**
	 * Pops one queued schematic action ("load", "place", "unload" or "ghosts")
	 * from the settings panel, or null when nothing is queued.
	 */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return null;"
			+ " var a = window.CastleClient.schematicAction;"
			+ " if (!a) return null; window.CastleClient.schematicAction = null; return String(a);")
	public static native String takeCastleSchematicAction();

	/**
	 * Pops a schematic file uploaded from the settings panel. The value is
	 * {@code fileName + "\t" + base64 bytes}, or null when nothing is queued.
	 */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return null;"
			+ " var a = window.CastleClient.schematicUpload;"
			+ " if (!a) return null; window.CastleClient.schematicUpload = null; return String(a);")
	public static native String takeCastleSchematicUpload();

	/** Moves the single-layer Y level up or down from the in-game key. */
	@JSBody(params = { "delta" }, script = "if (typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.adjustSchematicLayerY) window.CastleClient.adjustSchematicLayerY(delta | 0);")
	public static native void adjustCastleSchematicLayerY(int delta);

	/** True when the schematic overlay should show only one world Y layer. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.schematicSingleLayer);")
	public static native boolean isCastleSchematicSingleLayer();

	/** The world Y level used when single-layer mode is on. */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 64;"
			+ " var v = window.CastleClient.schematicLayerY;"
			+ " return (typeof v === \"number\") ? (v | 0) : 64;")
	public static native int getCastleSchematicLayerY();

	/**
	 * Pops one queued waypoint action from the settings panel. Actions are
	 * tab-separated: add, rename, color and delete.
	 */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient"
			+ " || !window.CastleClient.waypointActions) return null;"
			+ " var a = window.CastleClient.waypointActions;"
			+ " return a.length ? String(a.shift()) : null;")
	public static native String takeCastleWaypointAction();

	/**
	 * Publishes the loaded schematic's state for the settings panel. The blob is
	 * tab-separated and rebuilt only when something changes.
	 */
	@JSBody(params = { "data" }, script = "if (typeof window !== \"undefined\") {"
			+ " if (!window.CastleClient) window.CastleClient = {};"
			+ " window.CastleClient.schematicData = String(data); }")
	public static native void setCastleSchematicStatus(String data);

	/**
	 * Publishes the waypoint list for the settings panel. Each line is one
	 * waypoint and its fields are tab-separated.
	 */
	@JSBody(params = { "data" }, script = "if (typeof window !== \"undefined\") {"
			+ " if (!window.CastleClient) window.CastleClient = {};"
			+ " window.CastleClient.waypointData = String(data); }")
	public static native void setCastleWaypointData(String data);


	/** True while the No Fog mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.noFog);")
	public static native boolean isNoFogEnabled();

	/** True while the Hitbox mod is enabled; it forces vanilla entity hitboxes on. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.hitboxes);")
	public static native boolean isHitboxesEnabled();

	/** True while the Password Hider mod is enabled (auto-enabled by default). */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.passwordHider);")
	public static native boolean isPasswordHiderEnabled();

	/** True while the Clear Weather mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.clearWeather);")
	public static native boolean isClearWeatherEnabled();

	/** True while the Auto Sprint mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.autoSprint);")
	public static native boolean isAutoSprintEnabled();


	/** True while the Freelook mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.freelook);")
	public static native boolean isFreelookEnabled();

	/** 0 = hold, 1 = toggle. */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 0;"
			+ " var v = window.CastleClient.freelookMode; return (typeof v === \"number\") ? (v | 0) : 0;")
	public static native int getCastleFreelookMode();

	/** 0 = behind, 1 = in front, 2 = first person. */
	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 0;"
			+ " var v = window.CastleClient.freelookView; return (typeof v === \"number\") ? (v | 0) : 0;")
	public static native int getCastleFreelookView();

	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.freelookInvert);")
	public static native boolean isCastleFreelookInvert();

	/** True while the Custom Scoreboard mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.customScoreboard);")
	public static native boolean isCustomScoreboardEnabled();

	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 0;"
			+ " var v = window.CastleClient.scoreboardX; return (typeof v === \"number\") ? (v | 0) : 0;")
	public static native int getCastleScoreboardX();

	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 0;"
			+ " var v = window.CastleClient.scoreboardY; return (typeof v === \"number\") ? (v | 0) : 0;")
	public static native int getCastleScoreboardY();

	@JSBody(params = {}, script = "if (typeof window === \"undefined\" || !window.CastleClient) return 1.0;"
			+ " var v = window.CastleClient.scoreboardScale; return (typeof v === \"number\" && v > 0) ? v : 1.0;")
	public static native float getCastleScoreboardScale();

	/** True while the Clear Chat mod is enabled. */
	@JSBody(params = {}, script = "return !!(typeof window !== \"undefined\" && window.CastleClient"
			+ " && window.CastleClient.clearChat);")
	public static native boolean isClearChatEnabled();

	/** Reads one of the shell's boolean mod flags (toggle sprint/sneak, chat shrink, Easy F3). */
	@JSBody(params = { "name" }, script = "if (typeof window === \"undefined\" || !window.CastleClient) return false;"
			+ " return !!window.CastleClient[name];")
	public static native boolean getCastleBoolean(String name);

	/** Publishes the game option's actual value back to the shell card. */
	@JSBody(params = { "name", "value" }, script = "if (typeof window !== \"undefined\" && window.CastleClient)"
			+ " window.CastleClient[name] = !!value;")
	public static native void setCastleBoolean(String name, boolean value);

	/** Reads a numeric shell setting (Chat Shrink's scale). */
	@JSBody(params = { "name", "def" }, script = "if (typeof window === \"undefined\" || !window.CastleClient) return def;"
			+ " var v = window.CastleClient[name]; return (typeof v === \"number\" && isFinite(v)) ? v : def;")
	public static native double getCastleNumber(String name, double def);

	/** Reads a string shell setting (for example Elytra Pitch's HUD delimiter). */
	@JSBody(params = { "name", "def" }, script = "if (typeof window === \"undefined\" || !window.CastleClient) return def;"
			+ " var v = window.CastleClient[name]; return (typeof v === \"string\") ? v : def;")
	public static native String getCastleString(String name, String def);

	/** Stores one captured screenshot in the browser gallery. */
	@JSBody(params = { "width", "height", "rgba" }, script = "if (typeof window !== \"undefined\""
			+ " && window.CastleClient && window.CastleClient.storeScreenshot) {"
			+ " window.CastleClient.storeScreenshot(width | 0, height | 0, String(rgba)); }")
	public static native void storeCastleScreenshot(int width, int height, String rgba);

	/** Opens the browser's Castle screenshot gallery. */
	@JSBody(params = {}, script = "if (typeof window !== \"undefined\""
			+ " && window.CastleClient && window.CastleClient.openScreenshots) {"
			+ " window.CastleClient.openScreenshots(); }")
	public static native void openScreenshotManager();

	/**
	 * Tells the web shell whether an in-game text field (chat, sign, book, search
	 * box...) currently has focus. The shell reads it so the Right Shift mod-menu
	 * shortcut never fires while the player is typing.
	 */
	@JSBody(params = { "typing" }, script = "if (typeof window !== \"undefined\") {"
			+ " if (!window.CastleClient) window.CastleClient = {};"
			+ " window.CastleClient.typing = !!typing; }")
	public static native void setCastleTyping(boolean typing);

}
