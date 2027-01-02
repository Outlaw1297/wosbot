package dev.frostguard.engine.emulator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.*;

import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.api.configs.*;
import dev.frostguard.engine.emulator.instance.*;
import dev.frostguard.api.domain.*;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.schedule.BearTrapOutsideHours;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.EmulatorSlotQueue;
import dev.frostguard.engine.schedule.QueuedEmulatorTask;
import dev.frostguard.engine.schedule.SlotUrgency;
import dev.frostguard.engine.calibration.AdaptiveCalibrationEngine;
import dev.frostguard.engine.calibration.FrameEpochGuard;
import dev.frostguard.engine.helper.SettledFrameScope;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.vision.ocr.OcrException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * Central coordinator between the task scheduler and ADB-backed emulators.
 * Limits concurrent device usage via a slot pool; excess work is priority-queued.
 */
public class EmulatorController {

    private static final Logger LOG = LoggerFactory.getLogger(EmulatorController.class);
    private static final PointData ORIGIN = new PointData(0, 0);
    private static final PointData FULL   = new PointData(720, 1280);

    public static GameVersionEnum GAME = GameVersionEnum.GLOBAL;
    private static EmulatorController inst;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition     cond = lock.newCondition();
    // Serializes emulator boots across profile threads. Multiple InitializeRoutine/SkipTutorialRoutine
    // threads can reach launchEmulator() at the same time; booting 3+ instances concurrently spikes
    // host CPU/RAM/IO and causes random freezes. This lock guarantees one boot at a time, followed by
    // a configurable settle delay before the next launch is permitted. Bear Trap accounts in their
    // participation window skip it so the shared slots can fill together.
    private final ReentrantLock emulatorLaunchLock = new ReentrantLock();
    private final EmulatorSlotQueue  queue        = new EmulatorSlotQueue();
    private final Map<Thread, AccountDescriptor> slots = new HashMap<>();
    private final Map<String,Thread> dev2thread   = new HashMap<>();
    private final Map<Thread,String> thread2dev   = new HashMap<>();
    private final Map<String,String> dev2profile  = new ConcurrentHashMap<>();
    private final Map<String,Long>   cooldowns    = new HashMap<>();
    private final Map<Long, Long>    slotTurn     = new ConcurrentHashMap<>();
    /** Devices currently booting or loading into the game (skip background monitor polling). */
    private final Set<String>        startingDevices = ConcurrentHashMap.newKeySet();
    /**
     * Device indexes reserved for an in-flight same-emulator peer handoff.
     * A reservation keeps counting against {@link #maxSlots} after the donor
     * releases so unrelated profiles cannot launch extra emulators while the
     * peer is still waiting for the lease.
     */
    private final Map<String, Long>  handoffReservations = new HashMap<>();
    private final Map<String, Long>  handoffReservedAtMs = new HashMap<>();
    /** Drop a reservation if the peer never claims; prevents permanent 0/max deadlock. */
    /** Peer should claim quickly; 45s avoids long phantom capacity after a missed handoff. */
    private static final long HANDOFF_RESERVATION_TTL_MS = 45_000L;
    private final AtomicLong         nextSlotTurn = new AtomicLong(1);
    private EmulatorInstance backend;
    private int maxSlots = 3;

    private EmulatorController() {}
    public static EmulatorController getInstance() {
        if (inst == null) inst = new EmulatorController();
        return inst;
    }

    // --- init ---

    public void initialize() {
        resetSlots();
        Map<String,String> cfg = ConfigService.obtain().loadGlobalSettings();
        if (cfg == null || cfg.isEmpty())
            throw new IllegalStateException("Config missing — run initial setup");

        // game region
        String regionStr = cfg.getOrDefault(ConfigurationKeyEnum.GAME_VERSION_STRING.name(), "GLOBAL");
        try { GAME = GameVersionEnum.valueOf(regionStr); }
        catch (IllegalArgumentException e) { GAME = GameVersionEnum.GLOBAL; LOG.warn("Bad region '{}', using GLOBAL", regionStr); }

        // emulator backend
        String emuStr = cfg.get(ConfigurationKeyEnum.CURRENT_EMULATOR_STRING.name());
        if (emuStr == null || emuStr.isBlank()) throw new IllegalStateException("No emulator selected");
        EmulatorType kind = EmulatorType.valueOf(emuStr);
        String dir = cfg.get(kind.getConfigKey());
        if (dir == null || dir.isBlank()) throw new IllegalStateException("No path for " + kind.getDisplayName());
        backend = switch (kind) {
            case MUMU     -> new MuMuEmulatorInstance(dir);
            case MEMU     -> new MEmuEmulatorInstance(dir);
            case LDPLAYER -> new LDPlayerEmulatorInstance(dir);
        };
        LOG.info("Backend: {}", kind.getDisplayName());

        // slot capacity
        maxSlots = Optional.ofNullable(cfg.get(ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT.name()))
                .map(Integer::parseInt)
                .orElse(Integer.parseInt(ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT.getDefaultValue()));
    }

    private void requireBackend() {
        if (backend == null) throw new IllegalStateException("Backend not initialised");
    }

    // --- screen capture ---

    public RawImageData captureScreen(String idx) {
        requireBackend();
        long epoch = FrameEpochGuard.currentEpoch(idx);
        long startNs = System.nanoTime();
        RawImageData frame = backend.captureScreenshot(idx);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        FrameEpochGuard.recordCapture(idx, epoch);
        AdaptiveCalibrationEngine.obtain().recordScreencapLatency(idx, elapsedMs);
        return frame;
    }

    public RawImageData peekLastFrame(String idx) {
        requireBackend();
        return backend.peekLastFrame(idx);
    }

    public long lastFrameAgeMs(String idx) {
        requireBackend();
        return backend.lastFrameAgeMs(idx);
    }

    /** Prefer a fresh last frame when younger than {@code maxAgeMs} and from the current input epoch; otherwise capture. */
    public RawImageData captureScreenOrReuse(String idx, long maxAgeMs) {
        requireBackend();
        RawImageData cached = backend.peekLastFrame(idx);
        if (cached != null && backend.lastFrameAgeMs(idx) <= Math.max(0L, maxAgeMs)) {
            if (FrameEpochGuard.isLastCaptureCurrent(idx)) {
                return cached;
            }
            AdaptiveCalibrationEngine.obtain().recordStaleObservation(idx);
        }
        return captureScreen(idx);
    }

    // --- input dispatch ---

    public TapInteractionService tapInteractions(String idx) {
        return tapInteractions(idx, null);
    }

    public TapInteractionService tapInteractions(String idx, TapInteractionService.PreTapCheck preTapCheck) {
        return new TapInteractionService(target -> dispatchTap(idx, target), preTapCheck, null);
    }

    private void dispatchTap(String idx, PointData pt) {
        requireBackend();
        FrameEpochGuard.onInputDispatched(idx);
        LOG.info("{} tap ({},{}) dev {}", label(idx), pt.getX(), pt.getY(), idx);
        backend.touchArea(idx, pt, pt);
    }

    public void swipeScreen(String idx, PointData from, PointData to) {
        requireBackend();
        FrameEpochGuard.onInputDispatched(idx);
        LOG.info("{} swipe dev {}", label(idx), idx);
        backend.swipe(idx, from, to);
    }

    public void swipeScreen(String idx, PointData from, PointData to, int durationMs) {
        requireBackend();
        FrameEpochGuard.onInputDispatched(idx);
        LOG.info("{} swipe duration={}ms dev {}", label(idx), durationMs, idx);
        backend.swipe(idx, from, to, durationMs);
    }

    public void pressBack(String idx) {
        requireBackend();
        FrameEpochGuard.onInputDispatched(idx);
        LOG.info("{} back dev {}", label(idx), idx);
        backend.pressBackButton(idx);
    }
    public void writeText(String idx, String t) { requireBackend(); FrameEpochGuard.onInputDispatched(idx); LOG.info("{} text dev {}", label(idx), idx); backend.writeText(idx, t); }
    public void clearText(String idx, int n)    { requireBackend(); FrameEpochGuard.onInputDispatched(idx); LOG.info("{} erase {} dev {}", label(idx), n, idx); backend.clearText(idx, n); }

    // --- app management (direct delegates) ---

    public boolean isGameInstalled(String i)              { requireBackend(); return backend.isAppInstalled(i, GAME.getPackageName()); }

    /**
     * Launches an emulator instance, serializing concurrent boots.
     *
     * <p>Only one emulator may boot at a time across all profile threads. When staggered
     * startup is disabled, a settle delay
     * ({@link ConfigurationKeyEnum#EMULATOR_LAUNCH_DELAY_MS_INT}, default 30s) is applied
     * before the next launch. When staggered startup is enabled and this call is nested
     * under {@link #runStaggeredStartup(String, Runnable)}, the settle delay is skipped —
     * the outer call waits until ADB reports the game package running instead.
     */
    private static final long WARM_LAUNCH_SETTLE_CAP_MS = 2_000L;
    private static final long STAGGER_POLL_MS = 1_000L;
    private static final long STAGGER_MIN_GAME_WAIT_MS = 60_000L;

    /** Device indexes currently inside emulator/game startup (excluded from GlobalMonitor polling). */
    public Set<String> startingDeviceIndexes() {
        return Set.copyOf(startingDevices);
    }

    /**
     * Runs emulator/game bring-up exclusively when staggered startup is enabled so the
     * next profile cannot cold-start another instance until ADB sees the game package.
     */
    public void runStaggeredStartup(String deviceIndex, Runnable startup) {
        Objects.requireNonNull(startup, "startup");
        runStaggeredStartup(deviceIndex, () -> {
            startup.run();
            long waitMs = Math.max(readLaunchDelayMs(), STAGGER_MIN_GAME_WAIT_MS);
            boolean ready = waitUntilGamePackageRunning(deviceIndex, waitMs);
            if (ready) {
                LOG.info("{} staggered startup: game package running on ADB (dev {})",
                        label(deviceIndex), deviceIndex);
            } else {
                LOG.warn("{} staggered startup: timed out waiting for game package on ADB after {} ms (dev {}); "
                                + "releasing launch lock so other profiles can continue",
                        label(deviceIndex), waitMs, deviceIndex);
            }
            return ready;
        });
    }

    /**
     * Runs caller-verified startup bring-up (such as boot + game launch + home screen
     * verification) exclusively when staggered startup is enabled, returning the
     * supplier's result. The next emulator cannot begin booting until this startup
     * reaches in-game readiness or exits on a bounded blocker.
     */
    public boolean runStaggeredStartup(String deviceIndex, java.util.function.BooleanSupplier startup) {
        Objects.requireNonNull(startup, "startup");
        boolean addedStarting = deviceIndex != null && !deviceIndex.isBlank()
                && startingDevices.add(deviceIndex);
        if (addedStarting && backend != null) {
            backend.setStartupInProgress(deviceIndex, true);
        }
        if (!isStaggeredStartupEnabled() || trapStartupMayOverlap(deviceIndex)) {
            if (isStaggeredStartupEnabled() && trapStartupMayOverlap(deviceIndex)) {
                LOG.info("{} Bear Trap startup skips staggered startup (dev {})",
                        label(deviceIndex), deviceIndex);
            }
            try {
                return startup.getAsBoolean();
            } finally {
                if (addedStarting) {
                    finishStartup(deviceIndex);
                }
            }
        }
        requireBackend();
        emulatorLaunchLock.lock();
        try {
            LOG.info("{} staggered startup begin (dev {})", label(deviceIndex), deviceIndex);
            boolean ready = startup.getAsBoolean();
            LOG.info("{} staggered startup completed (ready={}, dev {})",
                    label(deviceIndex), ready, deviceIndex);
            return ready;
        } finally {
            if (addedStarting) {
                finishStartup(deviceIndex);
            }
            emulatorLaunchLock.unlock();
            LOG.info("{} staggered startup end (dev {})", label(deviceIndex), deviceIndex);
        }
    }

    private void finishStartup(String deviceIndex) {
        startingDevices.remove(deviceIndex);
        if (backend != null) {
            backend.setStartupInProgress(deviceIndex, false);
        }
    }

    public void launchEmulator(String i) {
        requireBackend();
        if (trapStartupMayOverlap(i)) {
            LOG.info("{} Bear Trap launch does not wait for other emulator boots (dev {})",
                    label(i), i);
            launchEmulatorNow(i, false);
            return;
        }
        emulatorLaunchLock.lock();
        try {
            LOG.info("{} acquired emulator launch lock (dev {})", label(i), i);
            launchEmulatorNow(i, emulatorLaunchLock.getHoldCount() > 1);
        } finally {
            emulatorLaunchLock.unlock();
            LOG.info("{} released emulator launch lock (dev {})", label(i), i);
        }
    }

    private void launchEmulatorNow(String i, boolean nestedUnderStagger) {
        boolean addedStarting = i != null && !i.isBlank() && startingDevices.add(i);
        try {
            boolean alreadyRunning = backend.isRunning(i);
            if (!alreadyRunning) {
                backend.launchEmulator(i);
                backend.invalidateRunningStatusCache(i);
            } else {
                LOG.info("{} emulator {} already running; skipping cold launch", label(i), i);
            }

            if (nestedUnderStagger && isStaggeredStartupEnabled()) {
                LOG.info("{} nested under staggered startup; settle delay deferred to game-ready wait",
                        label(i));
                return;
            }

            long configuredDelayMs = readLaunchDelayMs();
            long delayMs = alreadyRunning
                    ? Math.min(configuredDelayMs, WARM_LAUNCH_SETTLE_CAP_MS)
                    : configuredDelayMs;
            if (delayMs > 0) {
                LOG.info("Waiting {} ms before allowing another emulator launch{}...",
                        delayMs, alreadyRunning ? " (warm)" : "");
                Thread.sleep(delayMs);
            }
        } catch (InterruptedException e) {
            // Preserve interrupt status so cooperative task cancellation still works.
            Thread.currentThread().interrupt();
            LOG.warn("Emulator launch wait interrupted for dev {}", i);
        } finally {
            if (addedStarting) {
                startingDevices.remove(i);
            }
        }
    }

    /** True when this device's slotted account is arriving for or playing a Bear Trap. */
    private boolean trapStartupMayOverlap(String deviceIndex) {
        return BearTrapParticipationSchedule.inParticipationWindow(slottedProfile(deviceIndex));
    }

    private AccountDescriptor slottedProfile(String deviceIndex) {
        lock.lock();
        try {
            AccountDescriptor current = slots.get(Thread.currentThread());
            if (current != null && (deviceIndex == null || deviceIndex.isBlank()
                    || deviceIndex.equals(current.getEmulatorNumber()))) {
                return current;
            }
            Thread owner = deviceIndex == null ? null : dev2thread.get(deviceIndex);
            return owner == null ? null : slots.get(owner);
        } finally {
            lock.unlock();
        }
    }

    boolean waitUntilGamePackageRunning(String deviceIndex, long timeoutMs) {
        String pkg = GAME.getPackageName();
        return waitUntil(
                () -> backend != null && backend.isPackageRunning(deviceIndex, pkg),
                Math.max(0L, timeoutMs),
                STAGGER_POLL_MS,
                () -> Thread.currentThread().isInterrupted());
    }

    /**
     * Polls {@code ready} until true, timeout, or interrupt. Package-visible for tests.
     */
    static boolean waitUntil(java.util.function.BooleanSupplier ready,
            long timeoutMs,
            long pollMs,
            java.util.function.BooleanSupplier interrupted) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(0L, timeoutMs));
        long sleepMs = Math.max(50L, pollMs);
        while (true) {
            if (interrupted.getAsBoolean()) {
                return false;
            }
            if (ready.getAsBoolean()) {
                return true;
            }
            if (System.nanoTime() >= deadline) {
                return false;
            }
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /**
     * Closes the instance and confirms it stopped. A hung instance that ignores the
     * normal shutdown is force-closed, so the next pass launches a fresh one instead
     * of reusing it.
     */
    public void closeEmulator(String i) {
        requireBackend();
        clearHandoffReservation(i);
        try {
            backend.stopEmulator(i);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            backend.invalidateAllCaches(i);
        }
    }
    public void    launchApp(String i, String pkg)        { requireBackend(); backend.launchApp(i, pkg); }
    public void    forceStopApp(String i, String pkg)     { requireBackend(); backend.forceStopApp(i, pkg); }
    public void    sendGameToBackground(String i)         { requireBackend(); backend.sendGameToBackground(i); }
    public boolean isRunning(String i)                    { requireBackend(); return backend.isRunning(i); }

    /**
     * Running state at most a few seconds old, for monitors and sweeps. A close or launch
     * through this controller clears it. Use {@link #isRunning(String)} for lifecycle decisions.
     */
    public boolean isRunningCached(String i)              { requireBackend(); return backend.isRunningCached(i); }
    public String  reportedEmulatorState(String i)        { requireBackend(); return backend.reportedState(i); }

    /**
     * Force-closes the instance's own process after a launch did not start it, for example when
     * MuMu stays in {@code stopping} and ignores {@code launch_player}. True when it is gone.
     */
    public boolean forceCloseEmulator(String i) {
        requireBackend();
        try {
            return backend.forceStopEmulator(i);
        } finally {
            backend.invalidateAllCaches(i);
        }
    }
    public boolean isPackageRunning(String i, String pkg) { requireBackend(); return backend.isPackageRunning(i, pkg); }
    public void    restartAdbServer()                     { requireBackend(); backend.restartAdb(); }
    public boolean performAdbHealthCheck(String i)        { requireBackend(); return backend.performAdbHealthCheck(i); }
    public void    invalidateAllCaches(String i)          { requireBackend(); backend.invalidateAllCaches(i); }
    public String  getAdbPath()                           { requireBackend(); return backend.getAdbPath(); }
    public String  getDeviceSerial(String i)              { requireBackend(); return backend.getPublicDeviceSerial(i); }

    // --- OCR ---

    public String readText(String idx, PointData a, PointData b) throws IOException, OcrException {
        requireBackend(); return backend.readText(idx, a, b);
    }
    public String readText(String idx, PointData a, PointData b, OcrSettingsData c)
            throws IOException, OcrException {
        requireBackend(); return backend.readText(idx, a, b, c);
    }
    public String readText(String idx, PointData a, PointData b, OcrSettingsData c, boolean reuseFrame)
            throws IOException, OcrException {
        requireBackend(); return backend.readText(idx, a, b, c, reuseFrame);
    }

    // --- template matching ---

    public ImageSearchResultData locatePattern(String idx, TemplatesEnum t,
            PointData tl, PointData br, double th) {
        return locatePattern(idx, captureScreen(idx), t, tl, br, th);
    }

    public ImageSearchResultData locatePattern(String idx, RawImageData frame,
            TemplatesEnum t, PointData tl, PointData br, double th) {
        requireBackend();
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locatePattern(frame, regionTpl(t.getTemplate()), tl, br, th);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }

    public ImageSearchResultData locatePattern(String idx, TemplatesEnum t, double th) {
        return locatePattern(idx, captureScreen(idx), t, th);
    }
    public ImageSearchResultData locatePattern(String idx, RawImageData frame, TemplatesEnum t, double th) {
        return locatePattern(idx, frame, t, ORIGIN, FULL, th);
    }

    public ImageSearchResultData locatePatternMultiScale(String idx, RawImageData frame,
            TemplatesEnum t, PointData tl, PointData br, double th) {
        requireBackend();
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locatePatternMultiScale(frame, regionTpl(t.getTemplate()), tl, br, th);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }
    public ImageSearchResultData locatePatternMultiScale(String idx, TemplatesEnum t,
            PointData tl, PointData br, double th) {
        return locatePatternMultiScale(idx, captureScreen(idx), t, tl, br, th);
    }
    public ImageSearchResultData locatePatternMultiScale(String idx, TemplatesEnum t, double th) {
        return locatePatternMultiScale(idx, captureScreen(idx), t, ORIGIN, FULL, th);
    }
    public ImageSearchResultData locatePatternMultiScale(String idx, RawImageData frame, TemplatesEnum t, double th) {
        return locatePatternMultiScale(idx, frame, t, ORIGIN, FULL, th);
    }

    public ImageSearchResultData locatePatternMono(String idx, TemplatesEnum t,
            PointData tl, PointData br, double th) {
        return locatePatternMono(idx, captureScreen(idx), t, tl, br, th);
    }
    public ImageSearchResultData locatePatternMono(String idx, RawImageData frame, TemplatesEnum t,
            PointData tl, PointData br, double th) {
        requireBackend();
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locatePatternMono(frame, regionTpl(t.getTemplate()), tl, br, th);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }
    public ImageSearchResultData locatePatternMono(String idx, TemplatesEnum t, double th) {
        return locatePatternMono(idx, t, ORIGIN, FULL, th);
    }
    public ImageSearchResultData locatePatternMono(String idx, RawImageData frame, TemplatesEnum t, double th) {
        return locatePatternMono(idx, frame, t, ORIGIN, FULL, th);
    }

    public List<ImageSearchResultData> locateAllPatternsMono(String idx, TemplatesEnum t,
            PointData tl, PointData br, double th, int max) {
        return locateAllPatternsMono(idx, captureScreen(idx), t, tl, br, th, max);
    }
    public List<ImageSearchResultData> locateAllPatternsMono(String idx, RawImageData frame, TemplatesEnum t,
            PointData tl, PointData br, double th, int max) {
        requireBackend();
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locateAllPatternsMono(frame, regionTpl(t.getTemplate()), tl, br, th, max);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }
    public List<ImageSearchResultData> locateAllPatternsMono(String idx, TemplatesEnum t, double th, int max) {
        return locateAllPatternsMono(idx, t, ORIGIN, FULL, th, max);
    }

    public List<ImageSearchResultData> locateAllPatterns(String idx, TemplatesEnum t,
            PointData tl, PointData br, double th, int max) {
        requireBackend(); RawImageData frame = captureScreen(idx);
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locateAllPatterns(frame, regionTpl(t.getTemplate()), tl, br, th, max);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }
    public List<ImageSearchResultData> locateAllPatterns(String idx, RawImageData frame,
            TemplatesEnum t, PointData tl, PointData br, double th, int max) {
        requireBackend();
        try { OpenCvPatternLocator.setContextLabel(label(idx));
              return OpenCvPatternLocator.locateAllPatterns(frame, regionTpl(t.getTemplate()), tl, br, th, max);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }
    public List<ImageSearchResultData> locateAllPatterns(String idx, TemplatesEnum t, double th, int max) {
        return locateAllPatterns(idx, t, ORIGIN, FULL, th, max);
    }

    // --- file-based template searches ---

    public ImageSearchResultData locatePatternFromFile(String idx, String file,
            PointData tl, PointData br, double th) {
        return doFileMatch(idx, file, tl, br, th, false);
    }
    public ImageSearchResultData locatePatternFromFile(String idx, String file, double th) {
        return doFileMatch(idx, file, ORIGIN, FULL, th, false);
    }
    public ImageSearchResultData locatePatternMonoFromFile(String idx, String file,
            PointData tl, PointData br, double th) {
        return doFileMatch(idx, file, tl, br, th, true);
    }
    public ImageSearchResultData locatePatternMonoFromFile(String idx, String file, double th) {
        return doFileMatch(idx, file, ORIGIN, FULL, th, true);
    }

    private ImageSearchResultData doFileMatch(String idx, String file,
            PointData tl, PointData br, double th, boolean mono) {
        requireBackend();
        try {
            byte[] tplBytes = Files.readAllBytes(Path.of(file));
            RawImageData frame = captureScreen(idx);
            if (frame == null) return new ImageSearchResultData(false, null, 0.0);
            OpenCvPatternLocator.setContextLabel(label(idx));
            return mono
                    ? OpenCvPatternLocator.matchFromRawTemplateMono(frame, tplBytes, tl, br, th)
                    : OpenCvPatternLocator.matchFromRawTemplate(frame, tplBytes, tl, br, th);
        } catch (IOException e) {
            LOG.error("Template load failed '{}': {}", file, e.getMessage());
            return new ImageSearchResultData(false, null, 0.0);
        } finally { OpenCvPatternLocator.clearContextLabel(); }
    }

    private String regionTpl(String path) {
        if (GAME != GameVersionEnum.CHINA) return path;
        int dot = path.lastIndexOf('.');
        String cn = dot >= 0 ? path.substring(0, dot) + "_CH" + path.substring(dot) : path + "_CH";
        try (var s = OpenCvPatternLocator.class.getResourceAsStream(cn)) {
            if (s != null) return cn;
        } catch (Exception ignored) {}
        return path;
    }

    // --- slot management ---

    public void adquireEmulatorSlot(AccountDescriptor profile, QueuePositionListener listener)
            throws InterruptedException {
        adquireEmulatorSlot(profile, listener, SlotUrgency.Source.NONE);
    }

    public void adquireEmulatorSlot(AccountDescriptor profile, QueuePositionListener listener,
            SlotUrgency.Source urgency) throws InterruptedException {
        Thread self = Thread.currentThread();
        String devIdx = profile.getEmulatorNumber();
        if (devIdx == null || devIdx.isBlank()) throw new IllegalArgumentException("Missing emulator number");

        lock.lock();
        try {
            // try reuse existing slot
            if (slots.containsKey(self)) {
                String mapped = thread2dev.get(self);
                if (devIdx.equals(mapped) && !devConflict(devIdx, self) && backend.isRunning(devIdx)) {
                    dev2profile.put(devIdx, profile.getName());
                    LOG.info("{} reusing slot", profile.getName()); profile.setQueuePosition(0); return;
                }
                slots.remove(self);
                if (mapped != null) {
                    dev2thread.remove(mapped);
                    dev2profile.remove(mapped);
                }
                thread2dev.remove(self);
            }
            // A free slot still belongs to whoever is already waiting. A profile that
            // just finished must not walk back in ahead of that queue. A reserved
            // handoff peer is the exception: it must claim immediately or the
            // reservation deadlocks capacity (donor re-queues ahead of the peer).
            boolean takingHandoff = isHandoffReservation(devIdx, profile.getId());
            if (canClaimDevice(devIdx, self, profile.getId(), takingHandoff)
                    && slotIsFreeForImmediateClaim(queue.size(), occupiedCapacity(), maxSlots,
                            takingHandoff || BearTrapOutsideHours.visitOpen(profile))) {
                grant(self, devIdx, profile); return;
            }
            QueuedEmulatorTask ticket = queue.join(self, profile, slotTurnFor(profile), urgency);
            LOG.info("{} queued (slots {}/{}, reserved={})",
                    profile.getName(), slots.size(), maxSlots, handoffReservations.size());
            try {
                while (true) {
                expireStaleHandoffReservations(System.currentTimeMillis());
                // Every waiter is re-evaluated, so an ordinary head cannot take a slot
                // before another waiter has noticed that it became urgent.
                if (queue.refresh(System.nanoTime())) cond.signalAll();
                boolean atHead = queue.peek() == ticket;
                boolean handoff = isHandoffReservation(devIdx, profile.getId());
                boolean skipsLimit = handoff || BearTrapOutsideHours.visitOpen(profile);
                boolean room = skipsLimit || occupiedCapacity() < maxSlots;
                boolean free = canClaimDevice(devIdx, self, profile.getId(), handoff);
                // Accounts outside the limit jump the FIFO queue; otherwise only the head may claim.
                if (free && room && (skipsLimit || atHead)) {
                    break;
                }
                if (!atHead && room && free) {
                    QueuedEmulatorTask head = queue.peek();
                    if (head != null && devConflict(head.getEmulatorNumber(), head.getThread())
                            && !urgentWaiterAhead(ticket)) break;
                }
                cond.await(1, TimeUnit.SECONDS);
                int pos = queue.rankOf(ticket); profile.setQueuePosition(pos); listener.onQueuePositionChanged(self, pos);
                }
            } catch (InterruptedException | RuntimeException ex) {
                // A ticket nobody waits on would hold the head of the queue.
                if (queue.remove(ticket)) cond.signalAll();
                throw ex;
            }
            queue.served(ticket, isHandoffReservation(devIdx, profile.getId())
                    || BearTrapOutsideHours.visitOpen(profile));
            grant(self, devIdx, profile);
        } finally { lock.unlock(); }
    }

    /** True when an urgent waiter earlier in the queue could take the free slot itself. */
    private boolean urgentWaiterAhead(QueuedEmulatorTask ticket) {
        for (QueuedEmulatorTask waiter : queue.waiters()) {
            if (waiter == ticket || !waiter.getUrgency().urgent()) return false;
            if (canClaimDevice(waiter.getEmulatorNumber(), waiter.getThread(), waiter.getProfileId(), false)) {
                return true;
            }
        }
        return false;
    }

    public void releaseEmulatorSlot(AccountDescriptor profile) {
        releaseEmulatorSlot(profile, true);
    }

    /**
     * Releases this profile's slot. When {@code applyCooldown} is false the device
     * stays immediately claimable, which is required for same-emulator handoff.
     */
    public void releaseEmulatorSlot(AccountDescriptor profile, boolean applyCooldown) {
        Thread self = Thread.currentThread();
        lock.lock();
        try {
            profile.setQueuePosition(Integer.MAX_VALUE);
            String devIdx = thread2dev.get(self);
            if (slots.remove(self) != null && devIdx != null) {
                dev2thread.remove(devIdx); thread2dev.remove(self);
                dev2profile.remove(devIdx);
                if (applyCooldown) {
                    long cd = readCooldownMs();
                    if (cd > 0) cooldowns.put(devIdx, System.currentTimeMillis() + cd);
                } else {
                    cooldowns.remove(devIdx);
                }
                placeReleasedProfileAtEnd(profile);
                LOG.info("{} released dev {} and moved to the end of the slot queue, {}/{} (reserved={})",
                        profile.getName(), devIdx, slots.size(), maxSlots, handoffReservations.size());
            }
            cond.signalAll();
        } finally { lock.unlock(); }
    }

    /**
     * Reserves {@code deviceIndex} for {@code peerProfileId} before the donor
     * releases its lease so max-running capacity is not given to an unrelated
     * profile during the handoff gap.
     */
    public void reserveHandoff(String deviceIndex, Long peerProfileId) {
        if (deviceIndex == null || deviceIndex.isBlank() || peerProfileId == null) {
            return;
        }
        lock.lock();
        try {
            handoffReservations.put(deviceIndex, peerProfileId);
            handoffReservedAtMs.put(deviceIndex, System.currentTimeMillis());
            cooldowns.remove(deviceIndex);
            LOG.info("Reserved emulator {} for handoff to profileId={}", deviceIndex, peerProfileId);
            cond.signalAll();
        } finally {
            lock.unlock();
        }
    }

    public void clearHandoffReservation(String deviceIndex) {
        if (deviceIndex == null || deviceIndex.isBlank()) {
            return;
        }
        lock.lock();
        try {
            clearHandoffReservationLocked(deviceIndex);
        } finally {
            lock.unlock();
        }
    }

    public void resetSlots() {
        lock.lock();
        try {
            queue.clear(); slots.clear(); dev2thread.clear(); thread2dev.clear();
            dev2profile.clear(); cooldowns.clear();
            handoffReservations.clear(); handoffReservedAtMs.clear();
            slotTurn.clear(); nextSlotTurn.set(1);
            cond.signalAll();
        }
        finally { lock.unlock(); }
    }

    /** The configured number, and one more for each emulator that runs only for a Bear Trap visit. */
    public int getMaxRunningEmulators() {
        lock.lock();
        try {
            return maxSlots + slots.size() - countedSlots(slots.values());
        } finally {
            lock.unlock();
        }
    }

    /**
     * The limit in use without emulators on top of it, or the configured one before the engine has
     * started. Takes no lock, because the slot queue asks for it.
     */
    public int configuredMaxRunningEmulators() {
        if (backend != null) {
            return maxSlots;
        }
        int fallback = Integer.parseInt(ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT.getDefaultValue());
        try {
            return Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                    .map(c -> c.get(ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT.name()))
                    .map(Integer::parseInt)
                    .orElse(fallback);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    public boolean startsOneEmulatorAtATime() {
        return isStaggeredStartupEnabled();
    }

    /**
     * True when at least one waiter needs a different emulator than
     * {@code deviceIndex}. Same-emulator siblings waiting for a character
     * switch do not count — they can still receive a reserved handoff. Neither does an
     * account that comes only for its Bear Trap, which does not need a slot of the limit.
     */
    public boolean hasWaitingProfilesOnOtherEmulators(String deviceIndex) {
        if (deviceIndex == null || deviceIndex.isBlank()) {
            return false;
        }
        lock.lock();
        try {
            for (QueuedEmulatorTask waiter : queue.waiters()) {
                String waiterEmu = waiter.getEmulatorNumber();
                if (waiterEmu != null && !waiterEmu.isBlank() && !deviceIndex.equals(waiterEmu)
                        && !BearTrapOutsideHours.visitOpen(waiter.getProfile())) {
                    return true;
                }
            }
            return false;
        } finally {
            lock.unlock();
        }
    }

    static boolean slotIsFreeForImmediateClaim(int waiting, int held, int maxSlots) {
        return slotIsFreeForImmediateClaim(waiting, held, maxSlots, false);
    }

    static boolean slotIsFreeForImmediateClaim(int waiting, int held, int maxSlots, boolean skipsLimit) {
        // Handoff peers skip the waiting-queue gate; holding the reservation already
        // accounts for capacity until grant().
        if (skipsLimit) {
            return true;
        }
        return waiting == 0 && held < maxSlots;
    }

    static int occupiedCapacity(int heldSlots, int reservedUnowned) {
        return heldSlots + Math.max(0, reservedUnowned);
    }

    static boolean handoffReservationExpired(long reservedAtMs, long nowMs, long ttlMs) {
        return reservedAtMs > 0 && nowMs - reservedAtMs >= ttlMs;
    }

    private long slotTurnFor(AccountDescriptor profile) {
        if (profile.getId() == null) return 0L;
        return slotTurn.getOrDefault(profile.getId(), 0L);
    }

    private void placeReleasedProfileAtEnd(AccountDescriptor profile) {
        if (profile.getId() == null) return;
        slotTurn.put(profile.getId(), nextSlotTurn.getAndIncrement());
    }

    private void grant(Thread t, String d, AccountDescriptor p) {
        slots.put(t, p); dev2thread.put(d, t); thread2dev.put(t, d); dev2profile.put(d, p.getName());
        clearHandoffReservationLocked(d);
        p.setQueuePosition(0); cond.signalAll();
        LOG.info("{} got slot dev {}, {}/{} (reserved={})",
                p.getName(), d, slots.size(), maxSlots, handoffReservations.size());
    }

    private int occupiedCapacity() {
        int reservedUnowned = 0;
        for (String device : handoffReservations.keySet()) {
            if (!dev2thread.containsKey(device)) {
                reservedUnowned++;
            }
        }
        return occupiedCapacity(countedSlots(slots.values()), reservedUnowned);
    }

    /** An emulator that runs only for a Bear Trap outside the active hours comes on top of the limit. */
    static int countedSlots(Collection<AccountDescriptor> holders) {
        return (int) holders.stream().filter(holder -> !BearTrapOutsideHours.visitOpen(holder)).count();
    }

    private boolean isHandoffReservation(String deviceIndex, Long profileId) {
        if (deviceIndex == null || profileId == null) {
            return false;
        }
        return profileId.equals(handoffReservations.get(deviceIndex));
    }

    private boolean isReservedForOther(String deviceIndex, Long profileId) {
        Long reservedFor = handoffReservations.get(deviceIndex);
        return reservedFor != null && (profileId == null || !reservedFor.equals(profileId));
    }

    private boolean canClaimDevice(String deviceIndex, Thread self, Long profileId, boolean takingHandoff) {
        if (devConflict(deviceIndex, self) || isReservedForOther(deviceIndex, profileId)) {
            return false;
        }
        return takingHandoff || !coolingDown(deviceIndex);
    }

    private void clearHandoffReservationLocked(String deviceIndex) {
        if (handoffReservations.remove(deviceIndex) != null) {
            handoffReservedAtMs.remove(deviceIndex);
            LOG.info("Cleared handoff reservation for emulator {}", deviceIndex);
            cond.signalAll();
        } else {
            handoffReservedAtMs.remove(deviceIndex);
        }
    }

    private void expireStaleHandoffReservations(long nowMs) {
        List<String> expired = new ArrayList<>();
        for (Map.Entry<String, Long> entry : handoffReservedAtMs.entrySet()) {
            if (handoffReservationExpired(entry.getValue(), nowMs, HANDOFF_RESERVATION_TTL_MS)) {
                expired.add(entry.getKey());
            }
        }
        for (String device : expired) {
            LOG.warn("Expiring stale handoff reservation for emulator {} after {} ms",
                    device, HANDOFF_RESERVATION_TTL_MS);
            clearHandoffReservationLocked(device);
        }
    }

    public java.util.Set<String> slottedDeviceIndexes() {
        lock.lock();
        try {
            return java.util.Set.copyOf(dev2thread.keySet());
        } finally {
            lock.unlock();
        }
    }

    public java.util.Set<String> reservedHandoffDeviceIndexes() {
        lock.lock();
        try {
            return java.util.Set.copyOf(handoffReservations.keySet());
        } finally {
            lock.unlock();
        }
    }

    private boolean devConflict(String d, Thread t) {
        if (d == null || d.isBlank()) return false;
        Thread owner = dev2thread.get(d);
        return owner != null && !owner.equals(t);
    }

    private boolean coolingDown(String d) {
        Long exp = cooldowns.get(d);
        return exp != null && System.currentTimeMillis() < exp;
    }

    private long readCooldownMs() {
        return Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                .map(c -> c.get(ConfigurationKeyEnum.PROFILE_SWITCH_COOLDOWN_MS_INT.name()))
                .map(Long::parseLong)
                .orElse(Long.parseLong(ConfigurationKeyEnum.PROFILE_SWITCH_COOLDOWN_MS_INT.getDefaultValue()));
    }

    private long readLaunchDelayMs() {
        try {
            return Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                    .map(c -> c.get(ConfigurationKeyEnum.EMULATOR_LAUNCH_DELAY_MS_INT.name()))
                    .map(Long::parseLong)
                    .orElse(Long.parseLong(ConfigurationKeyEnum.EMULATOR_LAUNCH_DELAY_MS_INT.getDefaultValue()));
        } catch (NumberFormatException e) {
            long fallback = Long.parseLong(ConfigurationKeyEnum.EMULATOR_LAUNCH_DELAY_MS_INT.getDefaultValue());
            LOG.warn("Invalid emulator launch delay config, using default {} ms", fallback);
            return fallback;
        }
    }

    private boolean isStaggeredStartupEnabled() {
        try {
            String raw = Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                    .map(c -> c.get(ConfigurationKeyEnum.STAGGERED_EMULATOR_STARTUP_BOOL.name()))
                    .orElse(ConfigurationKeyEnum.STAGGERED_EMULATOR_STARTUP_BOOL.getDefaultValue());
            return Boolean.parseBoolean(raw);
        } catch (RuntimeException ex) {
            return Boolean.parseBoolean(
                    ConfigurationKeyEnum.STAGGERED_EMULATOR_STARTUP_BOOL.getDefaultValue());
        }
    }

    private String label(String idx) {
        try {
            String active = dev2profile.get(idx);
            if (active != null && !active.isBlank()) {
                return active;
            }
            return ProfileRosterCache.accounts().stream()
                    .filter(p -> idx.equals(p.getEmulatorNumber()))
                    .map(AccountDescriptor::getName).findFirst().orElse("Unknown");
        } catch (Exception e) { return "Unknown"; }
    }
}
