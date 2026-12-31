package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class LabyrinthDeployFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void squadConfigOffersQuickDeployBesideDeploy() throws IOException {
        RawImageData frame = frame("/labyrinth/labyrinth-squad-config-20261221.png");

        assertTrue(found(frame, TemplatesEnum.LABYRINTH_DEPLOY, DailyLabyrinthRoutine.DEPLOY_BUTTON_AREA));
        assertTrue(found(frame, TemplatesEnum.LABYRINTH_QUICK_DEPLOY, DailyLabyrinthRoutine.QUICK_DEPLOY_BUTTON_AREA));
        assertFalse(found(frame, TemplatesEnum.RALLY_EQUALIZE_BUTTON, CommonGameAreas.RALLY_BOTTOM_BUTTON_BAR));
    }

    @Test
    void singleFormationOffersEqualizeInsteadOfQuickDeploy() throws IOException {
        RawImageData frame = frame("/exploration/labyrinth-deploy-empty-hero-20261208.png");

        assertTrue(found(frame, TemplatesEnum.LABYRINTH_DEPLOY, DailyLabyrinthRoutine.DEPLOY_BUTTON_AREA));
        assertFalse(found(frame, TemplatesEnum.LABYRINTH_QUICK_DEPLOY, DailyLabyrinthRoutine.QUICK_DEPLOY_BUTTON_AREA));
        assertTrue(found(frame, TemplatesEnum.RALLY_EQUALIZE_BUTTON, CommonGameAreas.RALLY_BOTTOM_BUTTON_BAR));
        assertFalse(LabyrinthDeployConfirmation.inspect(frame).present());
    }

    @Test
    void unrelatedConfirmationDialogsAreNotAccepted() throws IOException {
        for (String path : new String[] {
                "/labyrinth/confirmation-quit-game-20261213.png",
                "/startup/formation-confirmation-20261208.png"}) {
            LabyrinthDeployConfirmation.Evidence evidence = LabyrinthDeployConfirmation.inspect(frame(path));
            assertTrue(evidence.present(), path);
            assertFalse(evidence.accepted(), path + " " + evidence);
            assertFalse(evidence.right().isBlank(), path + " " + evidence);
        }
    }

    @Test
    void continuesTheSquadCapacityPromptWithItsSingleButton() throws IOException {
        LabyrinthDeployConfirmation.Evidence evidence = LabyrinthDeployConfirmation.inspect(
                frame("/labyrinth/deploy-capacity-continue-20261228.png"));

        assertTrue(evidence.present());
        assertEquals(CommonGameAreas.CONFIRMATION_DIALOG_CENTER_LABEL, evidence.confirm(), evidence::describe);
    }

    @Test
    void rejectsOtherSingleButtonPrompts() {
        String capacity = "Some of your squads still have availablecapacity Bringing enough Troops can "
                + "helpyou clear the stage Continue anyway";
        assertTrue(LabyrinthDeployConfirmation.acceptsSingle(capacity, "Continue"));
        assertFalse(LabyrinthDeployConfirmation.acceptsSingle(capacity, "Confirm"));
        assertFalse(LabyrinthDeployConfirmation.acceptsSingle(capacity, ""));
        assertFalse(LabyrinthDeployConfirmation.acceptsSingle("Spend Gems on capacity. Continue anyway?", "Continue"));
        assertFalse(LabyrinthDeployConfirmation.acceptsSingle("Quit game?", "Continue"));
    }

    @Test
    void acceptsOnlyATroopPromptWithCancelAndConfirm() {
        assertTrue(LabyrinthDeployConfirmation.accepts(
                "Your squad has not reached full capacity. Continue anyway?", "Cancel", "Confirm"));
        assertFalse(LabyrinthDeployConfirmation.accepts(
                "Spend Gems to continue deploying troops?", "Cancel", "Confirm"));
        assertFalse(LabyrinthDeployConfirmation.accepts(
                "Your squad has not reached full capacity. Continue anyway?", "Exit", "Save and Exit"));
        assertFalse(LabyrinthDeployConfirmation.accepts("", "Cancel", "Confirm"));
    }

    private static boolean found(RawImageData frame, TemplatesEnum template, AreaData area) {
        return OpenCvPatternLocator.locatePattern(frame, template.getTemplate(),
                area.topLeft(), area.bottomRight(), 90).isFound();
    }

    private static RawImageData frame(String path) throws IOException {
        BufferedImage image;
        try (InputStream stream = LabyrinthDeployFrameTest.class.getResourceAsStream(path)) {
            image = ImageIO.read(Objects.requireNonNull(stream, path));
        }
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
