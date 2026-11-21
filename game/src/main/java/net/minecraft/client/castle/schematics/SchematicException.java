package net.minecraft.client.castle.schematics;

/** A schematic file that could not be read, with a message fit for the HUD. */
public final class SchematicException extends Exception {

   public SchematicException(final String message) {
      super(message);
   }

   public SchematicException(final String message, final Throwable cause) {
      super(message, cause);
   }
}
