package dev.frostguard.engine.helper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.IntPredicate;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.ProfileCooldownException;

/**
 * Event dialogs that need an operator's choice. Frostguard never answers them
 * and pauses the profile instead.
 */
public final class EventDialogBlocker {

    static final Duration COOLDOWN = Duration.ofMinutes(30);

    public enum Kind {
        STORY_CHOICE("story-choice", "an event story dialog with reply choices"),
        VOYAGE_CHOICE("voyage-choice", "an event choice panel such as Sails Unfurled"),
        GEM_SHOP("gem-shop", "an event gem shop such as Grizzly Bazaar");

        private final String key;
        private final String description;

        Kind(String key, String description) {
            this.key = key;
            this.description = description;
        }

        public String key() {
            return key;
        }

        public String description() {
            return description;
        }
    }

    private EventDialogBlocker() {
    }

    public static Optional<Kind> detect(RawImageData frame) {
        FrameSampler image = FrameSampler.of(frame);
        if (image == null) {
            return Optional.empty();
        }
        if (isStoryChoice(image)) {
            return Optional.of(Kind.STORY_CHOICE);
        }
        if (isVoyageChoice(image)) {
            return Optional.of(Kind.VOYAGE_CHOICE);
        }
        if (isGemShop(image)) {
            return Optional.of(Kind.GEM_SHOP);
        }
        return Optional.empty();
    }

    public static ProfileCooldownException blocker(Kind kind, RawImageData frame, AccountDescriptor profile) {
        return cooldown(kind, LocalDateTime.now(), saveEvidence(frame, profile, kind.key()));
    }

    static String saveEvidence(RawImageData frame, AccountDescriptor profile, String type) {
        if (frame == null) {
            return "";
        }
        try {
            DiagnosticSnapshotStore store = DiagnosticSnapshotStore.forCurrentWorkspace();
            return store.isEnabled()
                    ? store.write(frame, "eventdialog", profile, type, Instant.now()).orElse("")
                    : "";
        } catch (RuntimeException ignored) {
            // The blocker must still pause the profile when evidence cannot be saved.
            return "";
        }
    }

    static ProfileCooldownException cooldown(Kind kind, LocalDateTime now, String evidence) {
        return new ProfileCooldownException(
                "Operator action needed: " + kind.description() + " is blocking the game",
                now.plus(COOLDOWN),
                new ActionRequiredContext(
                        "event-dialog." + kind.key(),
                        "An event dialog needs your choice",
                        "home/world",
                        kind.description(),
                        "No choice was made",
                        "Stop the game, release the slot, and retry after " + COOLDOWN.toMinutes() + " minutes"),
                evidence);
    }

    private static boolean isStoryChoice(FrameSampler image) {
        return ratio(image, 165, 825, 555, 890, EventDialogBlocker::replyBlue) >= 0.6
                && ratio(image, 165, 926, 555, 990, EventDialogBlocker::replyBlue) >= 0.6
                && ratio(image, 165, 904, 555, 912, EventDialogBlocker::replyBlue) <= 0.1
                && ratio(image, 580, 825, 640, 990, EventDialogBlocker::replyBlue) <= 0.1
                && ratio(image, 230, 630, 630, 740, EventDialogBlocker::white) >= 0.6;
    }

    private static boolean isVoyageChoice(FrameSampler image) {
        return ratio(image, 110, 830, 520, 905, EventDialogBlocker::voyageBlue) >= 0.6
                && ratio(image, 110, 970, 520, 1045, EventDialogBlocker::voyageBlue) >= 0.6
                && ratio(image, 545, 830, 620, 900, EventDialogBlocker::arrowOrange) >= 0.3
                && ratio(image, 545, 972, 620, 1042, EventDialogBlocker::arrowOrange) >= 0.3;
    }

    private static boolean isGemShop(FrameSampler image) {
        return ratio(image, 95, 1028, 330, 1085, EventDialogBlocker::shopYellow) >= 0.6
                && ratio(image, 385, 1026, 625, 1085, EventDialogBlocker::shopBlue) >= 0.45
                && ratio(image, 95, 960, 625, 1000, EventDialogBlocker::shopYellow) <= 0.1;
    }

    private static double ratio(FrameSampler image, int x0, int y0, int x1, int y1, IntPredicate matcher) {
        return image.ratio(x0, y0, x1, y1, matcher);
    }

    private static boolean replyBlue(int rgb) {
        return near(rgb, 55, 148, 242, 16);
    }

    private static boolean white(int rgb) {
        return red(rgb) >= 245 && green(rgb) >= 245 && blue(rgb) >= 245;
    }

    private static boolean voyageBlue(int rgb) {
        return red(rgb) < 60 && green(rgb) > 100 && green(rgb) < 165 && blue(rgb) > 200;
    }

    private static boolean arrowOrange(int rgb) {
        return red(rgb) > 220 && green(rgb) > 120 && green(rgb) < 200 && blue(rgb) < 120;
    }

    private static boolean shopYellow(int rgb) {
        return near(rgb, 255, 184, 15, 20);
    }

    private static boolean shopBlue(int rgb) {
        return red(rgb) < 120 && green(rgb) > 130 && green(rgb) < 200 && blue(rgb) > 220;
    }

    static boolean near(int rgb, int r, int g, int b, int tolerance) {
        return Math.abs(red(rgb) - r) <= tolerance && Math.abs(green(rgb) - g) <= tolerance
                && Math.abs(blue(rgb) - b) <= tolerance;
    }

    static int red(int rgb) {
        return (rgb >> 16) & 0xFF;
    }

    static int green(int rgb) {
        return (rgb >> 8) & 0xFF;
    }

    static int blue(int rgb) {
        return rgb & 0xFF;
    }

    /** Reads a sparse grid straight from a 720x1280 capture. */
    static final class FrameSampler {
        private static final int WIDTH = 720;
        private static final int HEIGHT = 1280;
        private static final int STEP = 4;

        private final byte[] data;
        private final int bytesPerPixel;

        private FrameSampler(byte[] data, int bytesPerPixel) {
            this.data = data;
            this.bytesPerPixel = bytesPerPixel;
        }

        static FrameSampler of(RawImageData frame) {
            if (frame == null || frame.getWidth() != WIDTH || frame.getHeight() != HEIGHT) {
                return null;
            }
            int bytesPerPixel = switch (frame.getBpp()) {
                case 2, 16 -> 2;
                case 4, 32 -> 4;
                default -> 0;
            };
            byte[] data = frame.getData();
            if (bytesPerPixel == 0 || data == null || data.length < WIDTH * HEIGHT * bytesPerPixel) {
                return null;
            }
            return new FrameSampler(data, bytesPerPixel);
        }

        double ratio(int x0, int y0, int x1, int y1, IntPredicate matcher) {
            int hits = 0;
            int samples = 0;
            for (int y = y0; y <= y1; y += STEP) {
                for (int x = x0; x <= x1; x += STEP) {
                    samples++;
                    if (matcher.test(rgb(x, y))) {
                        hits++;
                    }
                }
            }
            return samples == 0 ? 0 : (double) hits / samples;
        }

        int rgb(int x, int y) {
            int offset = (y * WIDTH + x) * bytesPerPixel;
            if (bytesPerPixel == 2) {
                int packed = ((data[offset + 1] & 0xFF) << 8) | (data[offset] & 0xFF);
                return (((packed >> 11) & 0x1F) << 19) | (((packed >> 5) & 0x3F) << 10) | ((packed & 0x1F) << 3);
            }
            return ((data[offset] & 0xFF) << 16) | ((data[offset + 1] & 0xFF) << 8) | (data[offset + 2] & 0xFF);
        }
    }
}
