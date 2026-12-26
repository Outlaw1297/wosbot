package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.awt.image.RescaleOp;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BearTrapJoinScanTest {

    private final BearTrapJoinScan scan = new BearTrapJoinScan();

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void aFullRallyIsSkippedForTheNextOne() {
        FakeWar war = new FakeWar(List.of("full", "open"), Set.of("full"), Set.of());

        assertTrue(scan.joinOne(war));
        assertEquals(List.of("full", "open"), war.tried);
        assertEquals(1, war.backOuts);
    }

    @Test
    void theNextCheckStartsBehindTheRallyThatWasRefused() {
        scan.joinOne(new FakeWar(List.of("late", "open", "other"), Set.of(), Set.of("late")));

        FakeWar next = new FakeWar(List.of("late", "other"), Set.of(), Set.of("late"));
        assertTrue(scan.joinOne(next));
        assertEquals(List.of("other"), next.tried);
    }

    @Test
    void aMarchTheGameRefusesIsNotAJoin() {
        FakeWar war = new FakeWar(List.of("too big"), Set.of(), Set.of("too big"));

        assertFalse(scan.joinOne(war));
        assertEquals(List.of("too big"), war.tried, "the only rally is tried once per check");
        assertEquals(1, war.backOuts);
    }

    @Test
    void stopsAfterThreeRefusals() {
        List<String> names = List.of("a", "b", "c", "d", "e");
        FakeWar war = new FakeWar(names, Set.copyOf(names), Set.of());

        assertFalse(scan.joinOne(war));
        assertEquals(List.of("a", "b", "c"), war.tried);
    }

    @Test
    void anEmptyOrHiddenListEndsTheCheck() {
        FakeWar war = new FakeWar(List.of(), Set.of(), Set.of());

        assertFalse(scan.joinOne(war));
        assertEquals(0, war.backOuts);
    }

    @Test
    void theMarchLeftOnlyWhenTheFormationScreenCloses() {
        assertTrue(marchLeft(List.of(false), 0));
        assertTrue(marchLeft(List.of(true, false), 1), "a slow change of screen is not a refusal");
        assertFalse(marchLeft(List.of(true, true), 1));
    }

    @Test
    void recognizesDeployBelowADimmingDialog() throws Exception {
        BufferedImage frame = ImageIO.read(getClass().getResource(
                "/exploration/labyrinth-deploy-empty-hero-20261208.png"));
        BufferedImage rgb = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_RGB);
        rgb.getGraphics().drawImage(frame, 0, 0, null);
        for (float brightness : new float[] {1f, 0.5f, 0.3f}) {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(new RescaleOp(brightness, 0, null).filter(rgb, null), "png", png);
            assertTrue(OpenCvPatternLocator.locatePattern(png.toByteArray(),
                    TemplatesEnum.BEAR_DEPLOY_BUTTON.getTemplate(),
                    new PointData(0, 0), new PointData(720, 1280), 90).isFound(),
                    "brightness " + brightness);
        }
    }

    private static boolean marchLeft(List<Boolean> deployVisible, int expectedEvidence) {
        Deque<Boolean> looks = new ArrayDeque<>(deployVisible);
        int[] evidence = {0};
        boolean left = BearTrapJoinScan.marchLeft(looks::pop, () -> { }, () -> evidence[0]++);
        assertEquals(expectedEvidence, evidence[0]);
        assertTrue(looks.isEmpty());
        return left;
    }

    private static final class FakeWar implements BearTrapJoinScan.WarScreen {
        private final List<String> rallies;
        private final Set<String> full;
        private final Set<String> refusedOnDeploy;
        private final List<String> tried = new ArrayList<>();
        private String current;
        private int backOuts;

        private FakeWar(List<String> rallies, Set<String> full, Set<String> refusedOnDeploy) {
            this.rallies = rallies;
            this.full = full;
            this.refusedOnDeploy = refusedOnDeploy;
        }

        @Override
        public int openRallies() {
            return rallies.size();
        }

        @Override
        public boolean openFormation(int index) {
            current = rallies.get(index);
            tried.add(current);
            return !full.contains(current);
        }

        @Override
        public boolean send() {
            return !refusedOnDeploy.contains(current);
        }

        @Override
        public void backOut() {
            backOuts++;
        }
    }
}
