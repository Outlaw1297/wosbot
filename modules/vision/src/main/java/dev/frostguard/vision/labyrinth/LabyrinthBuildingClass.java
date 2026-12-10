package dev.frostguard.vision.labyrinth;

import java.util.List;

/**
 * The six Labyrinth event building classes plus {@link #UNKNOWN}.
 *
 * <p>Each class defines a canonical internal ID, display name, in-game aliases
 * (e.g. localized/live Whiteout Survival names), and normalized expected map
 * regions in [0, 1] coordinates so recognition scales cleanly across resolutions.
 */
public enum LabyrinthBuildingClass {
    LAND_OF_THE_BRAVE(
            "land_of_the_brave",
            "Land of the Brave",
            List.of("Land of the Brave", "Land of Heroes"),
            new NormalizedBox(0.35, 0.04, 0.52, 0.26),
            new NormalizedBox(0.35, 0.18, 0.46, 0.13)),
    CAVE_OF_MONSTERS(
            "cave_of_monsters",
            "Cave of Monsters",
            List.of("Cave of Monsters"),
            new NormalizedBox(0.00, 0.18, 0.46, 0.24),
            new NormalizedBox(0.08, 0.30, 0.42, 0.14)),
    EARTHLAB(
            "earthlab",
            "Earthlab",
            List.of("Earthlab", "Research Center"),
            new NormalizedBox(0.00, 0.38, 0.48, 0.30),
            new NormalizedBox(0.06, 0.50, 0.40, 0.14)),
    GLOWSTONE_MINE(
            "glowstone_mine",
            "Glowstone Mine",
            List.of("Glowstone Mine", "Charm Mine"),
            new NormalizedBox(0.46, 0.27, 0.50, 0.26),
            new NormalizedBox(0.50, 0.37, 0.44, 0.16)),
    DARK_FORGE(
            "dark_forge",
            "Dark Forge",
            List.of("Dark Forge", "Gear Forge"),
            new NormalizedBox(0.50, 0.48, 0.50, 0.30),
            new NormalizedBox(0.54, 0.58, 0.42, 0.14)),
    GAIA_HEART(
            "gaia_heart",
            "Gaia Heart",
            List.of("Gaia Heart"),
            new NormalizedBox(0.22, 0.62, 0.50, 0.26),
            new NormalizedBox(0.24, 0.74, 0.44, 0.14)),
    UNKNOWN(
            "unknown",
            "Unknown",
            List.of(),
            new NormalizedBox(0.0, 0.0, 1.0, 1.0),
            new NormalizedBox(0.0, 0.0, 1.0, 1.0));

    private static final List<LabyrinthBuildingClass> RECOGNIZABLE = List.of(
            LAND_OF_THE_BRAVE,
            CAVE_OF_MONSTERS,
            EARTHLAB,
            GLOWSTONE_MINE,
            DARK_FORGE,
            GAIA_HEART);

    private final String buildingId;
    private final String displayName;
    private final List<String> labelAliases;
    private final NormalizedBox buildingSearchRegion;
    private final NormalizedBox labelSearchRegion;

    LabyrinthBuildingClass(
            String buildingId,
            String displayName,
            List<String> labelAliases,
            NormalizedBox buildingSearchRegion,
            NormalizedBox labelSearchRegion) {
        this.buildingId = buildingId;
        this.displayName = displayName;
        this.labelAliases = List.copyOf(labelAliases);
        this.buildingSearchRegion = buildingSearchRegion;
        this.labelSearchRegion = labelSearchRegion;
    }

    public String buildingId() {
        return buildingId;
    }

    public String displayName() {
        return displayName;
    }

    public List<String> labelAliases() {
        return labelAliases;
    }

    public NormalizedBox buildingSearchRegion() {
        return buildingSearchRegion;
    }

    public NormalizedBox labelSearchRegion() {
        return labelSearchRegion;
    }

    public static List<LabyrinthBuildingClass> recognizableClasses() {
        return RECOGNIZABLE;
    }

    public record NormalizedBox(double x, double y, double width, double height) {
        public PixelBox toPixelBox(int imageWidth, int imageHeight) {
            int px = Math.max(0, (int) Math.round(x * imageWidth));
            int py = Math.max(0, (int) Math.round(y * imageHeight));
            int pw = Math.max(1, Math.min(imageWidth - px, (int) Math.round(width * imageWidth)));
            int ph = Math.max(1, Math.min(imageHeight - py, (int) Math.round(height * imageHeight)));
            return new PixelBox(px, py, pw, ph);
        }
    }

    public record PixelBox(int x, int y, int width, int height) {
        public int centerX() {
            return x + width / 2;
        }

        public int centerY() {
            return y + height / 2;
        }

        public double iou(PixelBox other) {
            int ix0 = Math.max(x, other.x);
            int iy0 = Math.max(y, other.y);
            int ix1 = Math.min(x + width, other.x + other.width);
            int iy1 = Math.min(y + height, other.y + other.height);
            int iw = Math.max(0, ix1 - ix0);
            int ih = Math.max(0, iy1 - iy0);
            double intersection = (double) iw * ih;
            if (intersection <= 0.0) {
                return 0.0;
            }
            double union = (double) width * height + (double) other.width * other.height - intersection;
            return union <= 0.0 ? 0.0 : intersection / union;
        }
    }
}
