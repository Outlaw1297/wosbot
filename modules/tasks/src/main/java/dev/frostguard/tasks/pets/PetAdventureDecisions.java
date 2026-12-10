package dev.frostguard.tasks.pets;

import java.util.List;
import java.util.Locale;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

/**
 * Pure decisions for Pet Adventure map pins and the start overlay.
 *
 * <p>An idle pin is a coloured chest without a countdown. An occupied pin
 * still matches the red/purple/blue rim crops, but it has a dark timer
 * pill under the marker. After Start, the accepted screen is the overlay
 * whose subtitle is {@code In Adventure}.</p>
 */
final class PetAdventureDecisions {

    static final double TEMPLATE_THRESHOLD = 90.0;

    /** Orange clock on the occupied-pin pill; second pin can sit a bit below 90. */
    static final double TIMER_THRESHOLD = 80.0;

    /** Horizontal slack from the chest centre to its countdown pill. */
    static final int TIMER_MAX_DX = 90;

    /** Countdown sits under the pin, not on the chest art. */
    static final int TIMER_MIN_DY = 40;

    static final int TIMER_MAX_DY = 200;

    private PetAdventureDecisions() {
    }

    static boolean inAdventureOverlay(ImageSearchResultData overlay) {
        return overlay != null && overlay.isFound();
    }

    /**
     * Fallback OCR check for the "In Adventure" subtitle when an animated pet
     * walks behind the text and occludes the background pixels of
     * {@code PETS_CHEST_IN_ADVENTURE}.
     */
    static boolean inAdventureSubtitle(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String normalized = ocrText.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z]+", " ")
                .trim();
        return normalized.contains("in adventure");
    }

    static boolean occupiedByTimer(PointData chest, List<ImageSearchResultData> timers) {
        if (chest == null || timers == null) {
            return false;
        }
        for (ImageSearchResultData timer : timers) {
            if (timer == null || !timer.isFound()) {
                continue;
            }
            int dx = Math.abs(timer.getHitX() - chest.getX());
            int dy = timer.getHitY() - chest.getY();
            if (dx <= TIMER_MAX_DX && dy >= TIMER_MIN_DY && dy <= TIMER_MAX_DY) {
                return true;
            }
        }
        return false;
    }

    /**
     * Select Pet overlay when every tile is below the adventure power gate.
     * Live frames read lines such as "300,000 Pet Power required! Current: 60,480".
     */
    static boolean insufficientPetPower(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String normalized = ocrText.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
        // Tile overlays often wrap as "Insufficien" / "t Power".
        String compact = normalized.replace(" ", "");
        return normalized.contains("pet power required")
                || normalized.contains("insufficient power")
                || compact.contains("insufficientpower")
                || compact.contains("petpowerrequired");
    }
}
