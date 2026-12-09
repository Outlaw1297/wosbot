package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class ExpertListPortraitFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void locatesTrainableExpertPortraitsOnUnselectedList() throws IOException {
        byte[] frame = resource("/experts/expert-list-unselected-20261203.png");
        TemplatesEnum[] portraits = {
                TemplatesEnum.EXPERT_LIST_CYRILLE_PORTRAIT,
                TemplatesEnum.EXPERT_LIST_AGNES_PORTRAIT,
                TemplatesEnum.EXPERT_LIST_ROMULUS_PORTRAIT,
                TemplatesEnum.EXPERT_LIST_HOLGER_PORTRAIT,
                TemplatesEnum.EXPERT_LIST_FABIAN_PORTRAIT,
                TemplatesEnum.EXPERT_LIST_BALDUR_PORTRAIT
        };
        var area = ExpertSkillTrainingRoutine.EXPERT_LIST_PORTRAIT_AREA;
        for (TemplatesEnum portrait : portraits) {
            var hit = OpenCvPatternLocator.locatePattern(
                    frame,
                    portrait,
                    area.topLeft(),
                    area.bottomRight(),
                    75);
            assertTrue(hit.isFound(), () -> portrait.name() + " missing from Expert List frame");
        }
    }

    private byte[] resource(String path) throws IOException {
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing fixture: " + path).readAllBytes();
        }
    }
}
