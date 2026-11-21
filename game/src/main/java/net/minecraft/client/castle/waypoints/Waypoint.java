package net.minecraft.client.castle.waypoints;

/**
 * One named place in a world: a colour, an icon, a position and its own show/beam
 * switches. Waypoints are stored per dimension by identifier so a world can be
 * reopened without its numeric registry ids shifting underneath them.
 */
public final class Waypoint {

   public static final int ICON_CIRCLE = 0;
   public static final int ICON_SQUARE = 1;
   public static final int ICON_DIAMOND = 2;
   public static final int ICON_TRIANGLE = 3;
   public static final int ICON_STAR = 4;
   public static final int ICON_HEART = 5;
   public static final int ICON_HEXAGON = 6;
   public static final int ICON_CROSS = 7;

   /** The twelve presets the list cycles through, plus room for any hex colour. */
   public static final int[] PRESET_COLORS = {
      0xFFFFFFFF,
      0xFFFF5555,
      0xFFFFA64D,
      0xFFFFE14D,
      0xFF9CFF4D,
      0xFF4DFF7A,
      0xFF4DFFE1,
      0xFF4DA6FF,
      0xFF7A6BFF,
      0xFFB44DFF,
      0xFFFF4DE1,
      0xFFB8C2CC
   };

   private final long id;
   private String name;
   private final String dimension;
   private final int x;
   private final int y;
   private final int z;
   private int color;
   private final int icon;
   private final boolean beam;
   private final boolean visible;
   private final boolean death;

   /** Set once the player has been far enough away to re-arm death clearing. */
   private transient boolean armed;

   public Waypoint(
      final long id,
      final String name,
      final String dimension,
      final int x,
      final int y,
      final int z,
      final int color,
      final int icon,
      final boolean beam,
      final boolean visible,
      final boolean death
   ) {
      this.id = id;
      this.name = name;
      this.dimension = dimension;
      this.x = x;
      this.y = y;
      this.z = z;
      this.color = color;
      this.icon = icon;
      this.beam = beam;
      this.visible = visible;
      this.death = death;
   }

   /** Stable identifier used by the settings panel, independent of list position. */
   public long id() {
      return this.id;
   }

   public String name() {
      return this.name;
   }

   /** Renames in place so the renderer and the settings panel see one object. */
   public void rename(final String name) {
      this.name = name;
   }

   /** Recolours in place; {@code color} is opaque ARGB. */
   public void recolor(final int color) {
      this.color = color;
   }

   public String dimension() {
      return this.dimension;
   }

   public int x() {
      return this.x;
   }

   public int y() {
      return this.y;
   }

   public int z() {
      return this.z;
   }

   public int color() {
      return this.color;
   }

   public int icon() {
      return this.icon;
   }

   public boolean beam() {
      return this.beam;
   }

   public boolean visible() {
      return this.visible;
   }

   public boolean death() {
      return this.death;
   }

   public boolean armed() {
      return this.armed;
   }

   public void arm() {
      this.armed = true;
   }
}
