package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.ProfileCooldownException;

class EventDialogBlockerTest {

    @Test
    void recognizesStoryChoiceDialog() throws Exception {
        assertEquals(Optional.of(EventDialogBlocker.Kind.STORY_CHOICE), detect("story-choice-20261222.png"));
    }

    @Test
    void recognizesVoyageChoicePanel() throws Exception {
        assertEquals(Optional.of(EventDialogBlocker.Kind.VOYAGE_CHOICE), detect("voyage-choice-20261227.png"));
    }

    @Test
    void recognizesEventGemShop() throws Exception {
        assertEquals(Optional.of(EventDialogBlocker.Kind.GEM_SHOP), detect("gem-shop-20261221.png"));
    }

    @Test
    void ignoresStoryDialogWithoutChoices() throws Exception {
        assertTrue(detect("story-without-choice-20261221.png").isEmpty());
    }

    @Test
    void ignoresFortuneHutWish() throws Exception {
        assertTrue(detect("fortune-hut-wish-20261225.png").isEmpty());
    }

    @Test
    void recognizesStoryChoiceOnSixteenBitCapture() throws Exception {
        BufferedImage image = image("story-choice-20261222.png");
        byte[] packed = new byte[image.getWidth() * image.getHeight() * 2];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                int value = (((rgb >> 19) & 0x1F) << 11) | (((rgb >> 10) & 0x3F) << 5) | ((rgb >> 3) & 0x1F);
                packed[offset++] = (byte) value;
                packed[offset++] = (byte) (value >> 8);
            }
        }
        RawImageData frame = RawImageData.capture(packed, image.getWidth(), image.getHeight(), 16);
        assertEquals(Optional.of(EventDialogBlocker.Kind.STORY_CHOICE), EventDialogBlocker.detect(frame));
    }

    @Test
    void reportsBlockerForOperatorActionWithBoundedCooldown() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 12, 0);
        ProfileCooldownException blocker = EventDialogBlocker.cooldown(
                EventDialogBlocker.Kind.GEM_SHOP, now, "logs/snapshot/eventdialog/x.png");

        assertEquals(now.plusMinutes(30), blocker.getRetryAt());
        ActionRequiredContext context = blocker.getActionRequiredContext().orElseThrow();
        assertEquals("event-dialog.gem-shop", context.signature());
        assertEquals("No choice was made", context.lastAction());
        assertEquals("logs/snapshot/eventdialog/x.png", blocker.getEvidencePath());
    }

    private static Optional<EventDialogBlocker.Kind> detect(String name) throws Exception {
        return EventDialogBlocker.detect(rgbaFrame(image(name)));
    }

    static BufferedImage image(String name) throws Exception {
        return ImageIO.read(Objects.requireNonNull(
                EventDialogBlockerTest.class.getResourceAsStream("/eventdialog/" + name)));
    }

    static RawImageData rgbaFrame(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
