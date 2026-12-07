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

/**
 * Hooks from the game UI into the Castle Client web shell. Non-web targets have
 * no DOM overlay, so every entry point is a no-op there.
 */
public class CastleClientBridge {

	public static void toggleModMenu() {
		// Nothing to toggle outside the browser client.
	}

	public static boolean isFullbright() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isTotemCounterEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isKeystrokesEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isAppleSkinEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isMinimapEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isArmorHudEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isSmallerToolsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isNoHurtCamEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isDynamicFovEnabled() {
		// No mod menu outside the browser client; keep vanilla FOV.
		return true;
	}

	public static boolean isEntityCullingEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isNoGlintEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isVisualFpsBoostsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	/** Internal render resolution multiplier; 1.0 keeps native resolution. */
	public static float renderScale() {
		return isVisualFpsBoostsEnabled() ? 0.7F : 1.0F;
	}

	public static boolean isHealthBarsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isFastCrystalsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isAnchorOptimizerEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isBlockOutlineEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static int getCastleBlockOutlineColor() {
		// -1 keeps the vanilla black outline outside the browser client.
		return -1;
	}

	public static boolean isLowFireEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isShulkerTooltipsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isSmartHitboxesEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isMouseTweaksEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isSchematicsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static boolean isWaypointsEnabled() {
		// No mod menu outside the browser client.
		return false;
	}

	public static int getCastleKeybind(String action, int fallback) {
		// No rebinding UI outside the browser client; keep the game default.
		return fallback;
	}

	public static String takeCastleSchematicAction() {
		// No settings panel outside the browser client.
		return null;
	}

	public static String takeCastleSchematicUpload() {
		// No settings panel outside the browser client.
		return null;
	}

	public static void adjustCastleSchematicLayerY(int delta) {
		// No settings panel outside the browser client.
	}

	public static boolean isCastleSchematicSingleLayer() {
		// Desktop always shows the full schematic.
		return false;
	}

	public static int getCastleSchematicLayerY() {
		return 64;
	}

	public static String takeCastleWaypointAction() {
		// No settings panel outside the browser client.
		return null;
	}

	public static void setCastleSchematicStatus(String data) {
		// No settings panel outside the browser client.
	}

	public static void setCastleWaypointData(String data) {
		// No settings panel outside the browser client.
	}

	public static boolean isNoFogEnabled() {
		return false;
	}

	public static boolean isHitboxesEnabled() {
		return false;
	}

	public static boolean isPasswordHiderEnabled() {
		return false;
	}

	public static boolean isClearWeatherEnabled() {
		return false;
	}

	public static boolean isAutoSprintEnabled() {
		return false;
	}

	public static boolean isFreelookEnabled() {
		return false;
	}

	public static int getCastleFreelookMode() {
		return 0;
	}

	public static int getCastleFreelookView() {
		return 0;
	}

	public static boolean isCastleFreelookInvert() {
		return false;
	}

	public static boolean isCustomScoreboardEnabled() {
		return false;
	}

	public static int getCastleScoreboardX() {
		return 0;
	}

	public static int getCastleScoreboardY() {
		return 0;
	}

	public static float getCastleScoreboardScale() {
		return 1.0F;
	}

	public static boolean isClearChatEnabled() {
		return false;
	}

	public static boolean getCastleBoolean(String name) {
		return false;
	}

	public static void setCastleBoolean(String name, boolean value) {
	}

	public static double getCastleNumber(String name, double def) {
		return def;
	}

	public static String getCastleString(String name, String def) {
		return def;
	}

	public static String takeShaderPackUpload() {
		return null;
	}

	public static void setShaderPackStatus(String status) {
		// No shader-pack panel outside the browser client.
	}

	public static void storeCastleScreenshot(int width, int height, String rgba) {
		// No browser gallery outside the browser client.
	}

	public static void openScreenshotManager() {
		// No browser gallery outside the browser client.
	}

	public static void setCastleTyping(boolean typing) {
		// No web shell outside the browser client.
	}


	public static boolean isSmoothFontAvailable() {
		return false;
	}

	public static boolean loadSmoothFont(String name, byte[] data) {
		// Desktop uses the game's FreeType TrueType provider.
		return false;
	}

	public static byte[] smoothFontGlyph(String name, float pixels, int codepoint) {
		return null;
	}

}
