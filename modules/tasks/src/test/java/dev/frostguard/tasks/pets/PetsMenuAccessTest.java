package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class PetsMenuAccessTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 22, 8, 0);
    private static final LocalDateTime RESET = LocalDateTime.of(2026, 12, 22, 17, 0);

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void treatsAClearHomeScreenWithoutThePetsButtonAsUnavailableUntilReset() throws IOException {
        byte[] frame;
        try (InputStream stream = PetsMenuAccessTest.class.getResourceAsStream(
                "/pets/home-without-pets-20261222.png")) {
            frame = Objects.requireNonNull(stream).readAllBytes();
        }

        PetsMenuAccess access = PetsMenuAccess.classify(
                found(frame, TemplatesEnum.GAME_HOME_PETS, AreaData.of(0, 0, 720, 1280)),
                found(frame, TemplatesEnum.MAIL_MENU, CommonGameAreas.HOME_MAIL_ICON));

        assertEquals(PetsMenuAccess.UNAVAILABLE, access);
        assertEquals(RESET, access.nextCheck(NOW, RESET));
    }

    @Test
    void retriesSoonWhenTheHomeControlsAreHidden() {
        PetsMenuAccess access = PetsMenuAccess.classify(false, false);

        assertEquals(PetsMenuAccess.UNKNOWN, access);
        assertEquals(NOW.plusMinutes(5), access.nextCheck(NOW, RESET));
    }

    private static boolean found(byte[] frame, TemplatesEnum template, AreaData area) {
        return OpenCvPatternLocator.locatePattern(frame, template, area.topLeft(), area.bottomRight(), 90).isFound();
    }
}
