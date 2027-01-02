package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.awt.image.RescaleOp;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BearTrapJoinScanTest {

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

        assertTrue(BearTrapJoinScan.joinOne(war));
        assertEquals(List.of("full", "open"), war.tried);
        assertEquals(1, war.backOuts);
    }

    @Test
    void aBusyFormationRetriesTheSameRallyWithTheNextOne() {
        FakeWar war = new FakeWar(List.of("open", "other"), Set.of(), Set.of());
        war.busyFormations = 1;

        assertTrue(BearTrapJoinScan.joinOne(war));
        assertEquals(List.of("open", "open"), war.tried);
        assertTrue(war.refused.isEmpty());
    }

    @Test
    void aMarchTheGameRefusesIsNotAJoin() {
        FakeWar war = new FakeWar(List.of("too big"), Set.of(), Set.of("too big"));

        assertFalse(BearTrapJoinScan.joinOne(war));
        assertEquals(List.of("too big"), war.tried, "the only rally is tried once per check");
        assertEquals(1, war.backOuts);
    }

    @Test
    void stopsAfterThreeRefusals() {
        List<String> names = List.of("a", "b", "c", "d", "e");
        FakeWar war = new FakeWar(names, Set.copyOf(names), Set.of());

        assertFalse(BearTrapJoinScan.joinOne(war));
        assertEquals(List.of("a", "b", "c"), war.tried);
    }

    @Test
    void anEmptyOrHiddenListEndsTheCheck() {
        FakeWar war = new FakeWar(List.of(), Set.of(), Set.of());

        assertFalse(BearTrapJoinScan.joinOne(war));
        assertEquals(0, war.backOuts);
    }

    @Test
    void theMarchLeftOnlyWhenTheFormationScreenStaysClosed() {
        assertTrue(marchLeft(List.of(false, false), 0));
        assertTrue(marchLeft(List.of(true, false, false), 1), "a slow change of screen is not a refusal");
        assertFalse(marchLeft(List.of(true, true), 1));
        assertFalse(marchLeft(List.of(false, true, true), 1), "a dialog that is still opening hides Deploy");
    }

    @Test
    void theLateArrivalWarningIsRecognizedAlthoughItHidesDeploy() throws Exception {
        byte[] frame = resource("/events/bearhunt/deploy-late-arrival-warning.png");

        assertFalse(find(frame, TemplatesEnum.BEAR_DEPLOY_BUTTON, AreaData.of(0, 0, 720, 1280), 90));
        assertTrue(find(frame, TemplatesEnum.DEPLOY_CONFIRMATION_DIALOG,
                BearTrapJoinScan.WARNING_TITLE, BearTrapJoinScan.WARNING_THRESHOLD));
    }

    @Test
    void theWarListAndTheRallyDetailAreToldApartByTheTabBar() throws Exception {
        BufferedImage list = image(resource("/events/bearhunt/war-joined-and-open.png"));
        BufferedImage detail = image(resource("/events/bearhunt/war-detail-rally-label-20261229.png"));
        BufferedImage warning = image(resource("/events/bearhunt/deploy-late-arrival-warning.png"));

        assertTrue(BearTrapJoinScan.warRallyListOpen(list));
        assertFalse(BearTrapJoinScan.rallyDetailOpen(list));
        assertTrue(BearTrapJoinScan.rallyDetailOpen(detail));
        assertFalse(BearTrapJoinScan.warRallyListOpen(detail));
        assertFalse(BearTrapJoinScan.warRallyListOpen(warning));
        assertFalse(BearTrapJoinScan.rallyDetailOpen(warning));
    }

    @Test
    void openScreensAreNotMistakenForTheWarning() throws Exception {
        for (String name : List.of("/events/bearhunt/war-joined-and-open.png",
                "/exploration/labyrinth-deploy-empty-hero-20261208.png")) {
            assertFalse(find(resource(name), TemplatesEnum.DEPLOY_CONFIRMATION_DIALOG,
                    BearTrapJoinScan.WARNING_TITLE, BearTrapJoinScan.WARNING_THRESHOLD), name);
        }
    }

    @Test
    void onlyTheGreenPlusIsOpenWhenAnotherRallyWasJoined() throws Exception {
        byte[] png = resource("/events/bearhunt/war-joined-and-open.png");
        List<ImageSearchResultData> pluses = pluses(png);
        assertEquals(2, pluses.size());

        List<ImageSearchResultData> open = BearTrapRoutine.greenJoinPluses(image(png), pluses);
        assertEquals(1, open.size());
        assertEquals(800, open.get(0).getPoint().getY(), 5);
    }

    @Test
    void aRefusedRallyIsRecognizedByItsLeaderAfterAScroll() throws Exception {
        byte[] png = resource("/events/bearhunt/war-joined-and-open.png");
        BufferedImage frame = image(png);
        List<PointData> buttons = pluses(png).stream().map(ImageSearchResultData::getPoint)
                .sorted(Comparator.comparingInt(PointData::getY)).toList();
        MutableClock clock = new MutableClock();
        BearTrapRefusedRallies refused = new BearTrapRefusedRallies(clock);
        refused.add(frame, buttons.get(1));

        PointData scrolled = new PointData(buttons.get(1).getX(), buttons.get(1).getY() - 300);
        assertTrue(refused.contains(scrolled(frame, 300), scrolled));
        assertFalse(refused.contains(frame, buttons.get(0)), "another leader");

        clock.now = clock.now.plus(BearTrapRefusedRallies.MEMORY);
        assertFalse(refused.contains(frame, buttons.get(1)), "the leader's next rally is open again");
    }

    @Test
    void theEndOfTheListIsTheLookThatNoLongerMoves() throws Exception {
        BufferedImage frame = image(resource("/events/bearhunt/war-joined-and-open.png"));
        BufferedImage ticked = scrolled(frame, 0);
        ticked.getGraphics().fillRect(578, 205, 110, 28);

        assertFalse(BearTrapJoinScan.listMoved(frame, ticked));
        assertTrue(BearTrapJoinScan.listMoved(frame, scrolled(frame, 610)));
        assertTrue(BearTrapJoinScan.listMoved(frame, scrolled(frame, 150)));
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

    private static byte[] resource(String name) throws IOException {
        try (InputStream stream = BearTrapJoinScanTest.class.getResourceAsStream(name)) {
            return stream.readAllBytes();
        }
    }

    private static BufferedImage image(byte[] png) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    private static BufferedImage scrolled(BufferedImage frame, int up) {
        BufferedImage copy = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_RGB);
        copy.getGraphics().drawImage(frame, 0, -up, null);
        return copy;
    }

    private static boolean find(byte[] frame, TemplatesEnum template, AreaData area, int threshold) {
        return OpenCvPatternLocator.locatePattern(frame, template.getTemplate(),
                area.topLeft(), area.bottomRight(), threshold).isFound();
    }

    private static List<ImageSearchResultData> pluses(byte[] frame) {
        return OpenCvPatternLocator.locateAllPatterns(frame, TemplatesEnum.BEAR_JOIN_PLUS_ICON.getTemplate(),
                new PointData(0, 0), new PointData(720, 1280), 90, 8);
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-28T02:40:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final class FakeWar implements BearTrapJoinScan.WarScreen<String> {
        private final List<String> rallies;
        private final Set<String> full;
        private final Set<String> refusedOnDeploy;
        private final List<String> tried = new ArrayList<>();
        private final List<String> refused = new ArrayList<>();
        private String current;
        private int backOuts;
        private int busyFormations;

        private FakeWar(List<String> rallies, Set<String> full, Set<String> refusedOnDeploy) {
            this.rallies = rallies;
            this.full = full;
            this.refusedOnDeploy = refusedOnDeploy;
        }

        @Override
        public String nextOpen() {
            return rallies.stream().filter(rally -> !refused.contains(rally)).findFirst().orElse(null);
        }

        @Override
        public boolean openFormation(String rally) {
            current = rally;
            tried.add(current);
            return !full.contains(current);
        }

        @Override
        public BearTrapJoinScan.Sent send() {
            if (busyFormations > 0) {
                busyFormations--;
                return BearTrapJoinScan.Sent.FORMATION_UNAVAILABLE;
            }
            return refusedOnDeploy.contains(current) ? BearTrapJoinScan.Sent.REFUSED : BearTrapJoinScan.Sent.LEFT;
        }

        @Override
        public void refused(String rally) {
            refused.add(rally);
        }

        @Override
        public void backOut() {
            backOuts++;
        }
    }
}
