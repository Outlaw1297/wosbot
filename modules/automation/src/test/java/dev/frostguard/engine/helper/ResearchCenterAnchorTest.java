package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class ResearchCenterAnchorTest {

    @Test
    void recognizesCenteredResearchCenter() throws Exception {
        String title = title("research-center-centered-20261227.png");
        assertTrue(ResearchCenterAnchor.isResearchCenter(title), title);
    }

    @Test
    void rejectsCameraAwayFromResearchCenter() throws Exception {
        String title = title("research-center-offscreen-20261227.png");
        assertFalse(ResearchCenterAnchor.isResearchCenter(title), title);
    }

    @Test
    void rejectsAnotherSelectedBuilding() throws Exception {
        String title = title("research-center-other-building-20261223.png");
        assertFalse(ResearchCenterAnchor.isResearchCenter(title), title);
    }

    private String title(String name) throws Exception {
        return ResearchCenterAnchor.readTitle(EventDialogBlockerTest.rgbaFrame(ImageIO.read(Objects.requireNonNull(
                getClass().getResourceAsStream("/navigation/" + name)))));
    }
}
