package dev.frostguard.tasks.dailies;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import java.io.IOException;
import java.util.Objects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailMenuIconFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void findsTheMailIconBesideAnOverlappingRewardBubble() throws IOException {
        ImageSearchResultData result = locate("/mail/mail-menu-overlapped-20261227.png");

        assertTrue(result.isFound(), "Mail icon should be detected: " + result);
        AreaData tap = result.getMatchedArea();
        assertTrue(tap.topLeft().getX() >= 655, "Tap area should stay clear of the bubble: " + tap);
    }

    @Test
    void rejectsAScreenWithoutTheMailIcon() throws IOException {
        ImageSearchResultData result = locate("/mail/mail-menu-absent-20261225.png");

        assertFalse(result.isFound(), "No mail icon is present: " + result);
    }

    private static ImageSearchResultData locate(String path) throws IOException {
        AreaData area = MailRewardsRoutine.MAIL_MENU_SEARCH_AREA;
        try (var stream = MailMenuIconFrameTest.class.getResourceAsStream(path)) {
            byte[] frame = Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
            return OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.MAIL_MENU,
                    area.topLeft(), area.bottomRight(), 90);
        }
    }
}
