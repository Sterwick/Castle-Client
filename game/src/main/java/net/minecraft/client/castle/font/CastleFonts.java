package net.minecraft.client.castle.font;

import net.lax1dude.eaglercraft.v1_8.internal.CastleClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Castle Client: picks the default text font from the shell's Custom Font card. */
public final class CastleFonts {

   public static final Identifier MONTSERRAT = Identifier.fromNamespaceAndPath("castle", "montserrat");
   public static final Identifier SILKSCREEN = Identifier.fromNamespaceAndPath("castle", "silkscreen");
   public static final Identifier VT323 = Identifier.fromNamespaceAndPath("castle", "vt323");
   public static final Identifier PRESS_START = Identifier.fromNamespaceAndPath("castle", "press_start");

   private CastleFonts() {
   }

   public static void tick(final Minecraft minecraft) {
      Identifier font = Minecraft.DEFAULT_FONT;
      if (CastleClientBridge.getCastleBoolean("customFont")) {
         String selected = CastleClientBridge.getCastleString("customFontName", "montserrat");
         font = switch (selected) {
            case "silkscreen" -> SILKSCREEN;
            case "vt323" -> VT323;
            case "press_start" -> PRESS_START;
            case "default", "vanilla" -> Minecraft.DEFAULT_FONT;
            default -> MONTSERRAT;
         };
      }

      minecraft.getFontManager().setCastleDefaultFont(font);
   }
}
