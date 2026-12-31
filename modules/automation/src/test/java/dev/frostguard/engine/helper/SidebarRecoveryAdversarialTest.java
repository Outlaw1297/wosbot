package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.emulator.EmulatorInstance;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.nav.SidebarSection;
import dev.frostguard.engine.nav.SidebarTestFrames;

class SidebarRecoveryAdversarialTest {

    private static void put(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static RawImageData frame(boolean daily) {
        byte[] pixels = new byte[720 * 1280 * 4];
        if (daily) {
            SidebarTestFrames.paintOpenSidebar(pixels, 720, SidebarSection.DAILY);
        }
        return RawImageData.capture(pixels, 720, 1280, 4);
    }

    private static RawImageData sectionFrame(SidebarSection section) {
        byte[] pixels = new byte[720 * 1280 * 4];
        SidebarTestFrames.paintOpenSidebar(pixels, 720, section);
        return RawImageData.capture(pixels, 720, 1280, 4);
    }

    private static RawImageData dailyFrame(boolean checked) {
        byte[] pixels = new byte[720 * 1280 * 4];
        SidebarTestFrames.paintOpenSidebar(pixels, 720, SidebarSection.DAILY);
        if (checked) {
            paintRgb(pixels, 396, 896, 417, 911, 115, 236, 89);
        } else {
            paintRgb(pixels, 387, 885, 422, 920, 44, 47, 75);
        }
        return RawImageData.capture(pixels, 720, 1280, 4);
    }

    private static void paintRgb(byte[] pixels, int x0, int y0, int x1, int y1,
                                 int red, int green, int blue) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int offset = (y * 720 + x) * 4;
                pixels[offset] = (byte) red;
                pixels[offset + 1] = (byte) green;
                pixels[offset + 2] = (byte) blue;
            }
        }
    }

    private static class Backend extends EmulatorInstance {
        private RawImageData current = frame(false);
        private boolean interruptOnSwipe;
        private boolean preserveSectionOnSwipe;
        private boolean loseSectionAfterFirstCapture;
        private int captures;
        private int swipeCount;
        private Queue<RawImageData> captureFrames;

        private Backend() {
            super("unused-review-backend");
        }

        @Override
        protected String getDeviceSerial(String index) {
            throw new AssertionError("No live device");
        }

        @Override
        public void launchEmulator(String index) {
            throw new AssertionError("No live device");
        }

        @Override
        public void closeEmulator(String index) {
            throw new AssertionError("No live device");
        }

        @Override
        public boolean isRunning(String index) {
            return false;
        }

        @Override
        public RawImageData captureScreenshot(String index) {
            RawImageData captured = captureFrames.isEmpty() ? current : captureFrames.remove();
            if (loseSectionAfterFirstCapture && captures++ == 0) {
                current = frame(false);
            }
            return captured;
        }

        @Override
        public void swipe(String index, PointData from, PointData to, int duration) {
            swipeCount++;
            if (!preserveSectionOnSwipe) {
                current = frame(false);
            }
            if (interruptOnSwipe) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static class Rig {
        private final Backend backend;
        private final EmulatorController emu;
        private final AccountDescriptor account =
                new AccountDescriptor(999L, "Synthetic Review", "review", true, 0L, 0L);
        private final SidebarNavigator nav;
        private final AtomicInteger taps = new AtomicInteger();

        private Rig() throws Exception {
            dev.frostguard.vision.match.OpenCvPatternLocator.loadNativeLibrary();
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            backend = (Backend) ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(Backend.class);
            backend.current = frame(false);
            backend.captureFrames = new ArrayDeque<>();
            Constructor<EmulatorController> constructor = EmulatorController.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            emu = constructor.newInstance();
            put(emu, "backend", backend);
            nav = new SidebarNavigator(emu, "review", account);
            put(nav, "taps", new TapInteractionService(point -> taps.incrementAndGet(), null, millis -> {}));
            put(nav, "transitionWaiter", (SidebarNavigator.Waiter) millis -> true);
        }
    }

    @Test
    void sectionThatAppearsDuringFreshRootCheckMustNotReceiveSecondTrigger() throws Exception {
        Rig rig = new Rig();
        AtomicInteger reads = new AtomicInteger();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () -> {
            if (reads.incrementAndGet() == 2) {
                rig.backend.current = frame(true);
                return new SidebarNavigator.ScreenState(
                        java.util.Optional.of(SidebarSection.DAILY), false);
            }
            return new SidebarNavigator.ScreenState(java.util.Optional.empty(), true);
        });

        assertTrue(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(1, rig.taps.get(), "Already visible Daily panel must suppress retry");
    }

    @Test
    void lostSectionDuringScanMustNotBecomeDestinationAbsent() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = frame(true);

        assertEquals(SidebarRowLookup.Status.SIDEBAR_UNAVAILABLE,
                rig.nav.findRowWithStatus(SidebarDestination.LIGHTHOUSE_INTEL).status());
    }

    @Test
    void lostSectionBeforeFirstScanMustNotSwipe() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = frame(true);
        rig.backend.loseSectionAfterFirstCapture = true;

        assertEquals(SidebarRowLookup.Status.SIDEBAR_UNAVAILABLE,
                rig.nav.findRowWithStatus(SidebarDestination.LIGHTHOUSE_INTEL).status());
        assertEquals(0, rig.backend.swipeCount, "No swipe is safe after section evidence is lost");
    }

    @Test
    void interruptedScanMustNotBecomeDestinationAbsent() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = frame(true);
        rig.backend.interruptOnSwipe = true;
        try {
            assertEquals(SidebarRowLookup.Status.SIDEBAR_UNAVAILABLE,
                    rig.nav.findRowWithStatus(SidebarDestination.LIGHTHOUSE_INTEL).status());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void completedValidScanCanStillReportDestinationAbsent() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = frame(true);
        rig.backend.preserveSectionOnSwipe = true;

        assertEquals(SidebarRowLookup.Status.DESTINATION_ABSENT,
                rig.nav.findRowWithStatus(SidebarDestination.LIGHTHOUSE_INTEL).status());
    }

    @Test
    void lifeEssenceMissClearsTheHideCompletedBoxAndChecksItAgain() throws Exception {
        Rig rig = new Rig();
        RawImageData checked = dailyFrame(true);
        RawImageData clear = dailyFrame(false);
        rig.backend.current = checked;
        rig.backend.preserveSectionOnSwipe = true;
        AtomicInteger preferenceTaps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            int tap = preferenceTaps.incrementAndGet();
            rig.backend.current = tap == 1 ? clear : checked;
        }, null, millis -> {}));

        assertEquals(SidebarRowLookup.Status.DESTINATION_ABSENT,
                rig.nav.findRowWithStatus(SidebarDestination.LIFE_ESSENCE).status());
        assertEquals(2, preferenceTaps.get());
    }

    @Test
    void lifeEssenceMissWithoutTheFooterBoxDoesNotTap() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = frame(true);
        rig.backend.preserveSectionOnSwipe = true;

        assertEquals(SidebarRowLookup.Status.DESTINATION_ABSENT,
                rig.nav.findRowWithStatus(SidebarDestination.LIFE_ESSENCE).status());
        assertEquals(0, rig.taps.get());
    }

    @Test
    void initialUnknownNonRootStateNeverTaps() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(java.util.Optional.empty(), false));

        assertFalse(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(0, rig.taps.get());
    }

    @Test
    void retryExhaustionStopsAfterTwoVerifiedTriggers() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(java.util.Optional.empty(), true));

        assertFalse(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(SidebarNavigator.MAX_TRIGGER_TAPS, rig.taps.get());
    }

    @Test
    void retryIsRefusedWhenTheFreshFrameIsNoLongerARootScreen() throws Exception {
        Rig rig = new Rig();
        AtomicInteger reads = new AtomicInteger();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(
                        java.util.Optional.empty(), reads.getAndIncrement() == 0));

        assertFalse(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(1, rig.taps.get());
    }

    @Test
    void sectionSwitchWaitsPastThePreviousAndUnknownFrames() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(Optional.of(SidebarSection.CITY), false));
        rig.backend.captureFrames.add(sectionFrame(SidebarSection.CITY));
        rig.backend.captureFrames.add(frame(false));
        rig.backend.captureFrames.add(frame(true));

        assertTrue(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(1, rig.taps.get(), "A section switch must tap the requested tab once");
    }

    @Test
    void retriesAnUnchangedGoActionOnceWhenTheSidebarStaysOpen() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = fixture("sidebar-research-center-stayed-open-20261227");
        AtomicInteger goTaps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            if (goTaps.incrementAndGet() == 2) {
                rig.backend.current = frame(false);
            }
        }, null, millis -> {}));

        assertTrue(rig.nav.navigateTo(SidebarDestination.RESEARCH_CENTER));
        assertEquals(2, goTaps.get());
    }

    @Test
    void retriesAnUnchangedTrekSuppliesCheckOnceWhenTheSidebarStaysOpen() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = fixture("sidebar-trek-supplies-stayed-open-20261227");
        AtomicInteger checkTaps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            if (checkTaps.incrementAndGet() == 2) {
                rig.backend.current = frame(false);
            }
        }, null, millis -> {}));

        assertTrue(rig.nav.navigateTo(SidebarDestination.TUNDRA_TREK_SUPPLIES));
        assertEquals(2, checkTaps.get());
    }

    @Test
    void givesUpAfterOneGoRetry() throws Exception {
        Rig rig = new Rig();
        rig.backend.current = fixture("sidebar-research-center-stayed-open-20261227");

        assertFalse(rig.nav.navigateTo(SidebarDestination.RESEARCH_CENTER));
        assertEquals(2, rig.taps.get());
    }

    @Test
    void doesNotRetryGoWhenTheRowMoved() throws Exception {
        Rig rig = new Rig();
        BufferedImage source = fixtureImage("sidebar-research-center-stayed-open-20261227");
        BufferedImage moved = fixtureImage("sidebar-research-center-stayed-open-20261227");
        moved.getGraphics().drawImage(source.getSubimage(0, 340, 445, 540), 0, 320, null);
        RawImageData movedFrame = raw(moved);
        rig.backend.current = fixture("sidebar-research-center-stayed-open-20261227");
        AtomicInteger goTaps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            goTaps.incrementAndGet();
            rig.backend.current = movedFrame;
        }, null, millis -> {}));

        assertFalse(rig.nav.navigateTo(SidebarDestination.RESEARCH_CENTER));
        assertEquals(1, goTaps.get());
    }

    @Test
    void reopensTheSidebarOnceWhenItClosesDuringASectionChange() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(rig.nav.selectedSection(), true));
        rig.backend.current = sectionFrame(SidebarSection.DAILY);
        AtomicInteger taps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            int tap = taps.incrementAndGet();
            rig.backend.current = tap == 1 ? frame(false) : sectionFrame(SidebarSection.CITY);
        }, null, millis -> {}));

        assertTrue(rig.nav.openSection(SidebarSection.CITY));
        assertEquals(2, taps.get());
    }

    @Test
    void doesNotReopenTheSidebarTwice() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(rig.nav.selectedSection(), true));
        rig.backend.current = sectionFrame(SidebarSection.DAILY);
        AtomicInteger taps = new AtomicInteger();
        put(rig.nav, "taps", new TapInteractionService(point -> {
            int tap = taps.incrementAndGet();
            rig.backend.current = tap == 2 ? sectionFrame(SidebarSection.DAILY) : frame(false);
        }, null, millis -> {}));

        assertFalse(rig.nav.openSection(SidebarSection.CITY));
        assertEquals(3, taps.get());
    }

    private static RawImageData fixture(String name) throws IOException {
        return raw(fixtureImage(name));
    }

    private static BufferedImage fixtureImage(String name) throws IOException {
        try (InputStream stream = SidebarRecoveryAdversarialTest.class
                .getResourceAsStream("/navigation/" + name + ".png")) {
            return ImageIO.read(stream);
        }
    }

    private static RawImageData raw(BufferedImage image) {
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

    @Test
    void interruptionDuringTriggerPollMustNotRetry() throws Exception {
        Rig rig = new Rig();
        put(rig.nav, "transitionWaiter", (SidebarNavigator.Waiter) millis -> false);
        put(rig.nav, "screenStates", (SidebarNavigator.ScreenStateReader) () ->
                new SidebarNavigator.ScreenState(Optional.empty(), true));

        assertFalse(rig.nav.openSection(SidebarSection.DAILY));
        assertEquals(1, rig.taps.get(),
                "interrupted waiting must never issue a second trigger tap");
    }
}
