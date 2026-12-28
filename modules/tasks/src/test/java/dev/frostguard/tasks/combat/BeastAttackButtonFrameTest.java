package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BeastAttackButtonFrameTest {

    @Test
    void findsTheAttackButtonOnABeastPopup() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
        AreaData area = BeastSlayRoutine.ATTACK_AREA;
        try (InputStream stream = getClass().getResourceAsStream("/combat/beast-attack-button-20261225.png")) {
            ImageSearchResultData attack = OpenCvPatternLocator.locatePattern(
                    Objects.requireNonNull(stream).readAllBytes(), TemplatesEnum.GAME_HOME_SHORTCUTS_ATTACK,
                    area.topLeft(), area.bottomRight(), 90);

            assertTrue(attack.isFound(), "Attack should be detected: " + attack);
        }
    }
}
