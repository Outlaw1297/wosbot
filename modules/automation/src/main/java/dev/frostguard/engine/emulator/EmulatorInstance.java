package dev.frostguard.engine.emulator;

import java.io.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.api.configs.GameVersionEnum;
import dev.frostguard.engine.error.ADBConnectionException;
import dev.frostguard.api.domain.*;
import com.android.ddmlib.*;
import dev.frostguard.vision.ocr.OcrException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * Abstract ADB-backed device driver.  Provides screenshot capture, input dispatch,
 * OCR, app lifecycle, and a 3-phase escalating retry (standard → emulator restart → post-restart).
 * Subclasses supply serial mapping and platform-specific commands.
 */
public abstract class EmulatorInstance {

    private static final Logger LOG = LoggerFactory.getLogger(EmulatorInstance.class);

    protected static final int RETRY_CEILING = 10, INTER_RETRY_MS = 3000;
    protected static final int BRIDGE_PROBE_LOOPS = 10, BRIDGE_PROBE_WAIT = 500;
    private static final Duration ADB_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    static final long RUNNING_STATUS_CACHE_MS = 5_000L;
    /** The 26 Dec 2026 freeze timed out eight commands in a row; one slow command is not a freeze. */
    static final int HUNG_COMMAND_TIMEOUTS = 3;

    protected String consolePath;
    protected volatile AndroidDebugBridge bridge;

    private final ConcurrentHashMap<String, IDevice>      devCache  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long>         devExpiry = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean>      runCache  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long>         runExpiry = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RawImageData> lastFrame = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastFrameCapturedAtMs = new ConcurrentHashMap<>();
    private final Set<String> startupDevices = ConcurrentHashMap.newKeySet();
    private final ReentrantLock bridgeMtx = new ReentrantLock();
    private final EmulatorRecoveryBackoff recoveryBackoff = new EmulatorRecoveryBackoff(Clock.systemUTC());

    protected abstract String  getDeviceSerial(String idx);
    public    abstract void    launchEmulator(String idx);
    public    abstract void    closeEmulator(String idx);
    public    abstract boolean isRunning(String idx);

    /**
     * Force-closes the instance's own emulator process when a normal shutdown left it
     * running. Backends that cannot identify that process safely return false.
     */
    protected boolean forceStopEmulator(String idx) { return false; }

    /**
     * Called while the instance still runs, when its ADB commands or every screencap attempt
     * ran into their timeouts. A closed or booting emulator fails faster or differently.
     */
    protected void onInstanceHung(String idx, String detail) { }

    /** The backend's own lifecycle state from its last running probe, for logs; empty when unknown. */
    public String reportedState(String idx) { return ""; }

    protected EmulatorInstance(String consolePath) {
        this.consolePath = consolePath;
        initBridge();
    }

    // --- ADB bridge lifecycle ---

    protected void initBridge() {
        if (bridge != null) return;
        teardown(); AndroidDebugBridge.init(false);
        bridge = AndroidDebugBridge.createBridge(adbPath(), true, 5000, TimeUnit.MILLISECONDS);
    }

    public void restartAdb() {
        if (!bridgeMtx.tryLock()) { LOG.debug("ADB restart in progress elsewhere"); return; }
        try {
            teardown(); AndroidDebugBridge.init(false);
            bridge = AndroidDebugBridge.createBridge(adbPath(), true, 5000, TimeUnit.MILLISECONDS);
            devCache.clear(); devExpiry.clear(); runCache.clear(); runExpiry.clear();
            LOG.info("ADB bridge restarted");
        } finally { bridgeMtx.unlock(); }
    }

    private void teardown() {
        AndroidDebugBridge.disconnectBridge(5000, TimeUnit.MILLISECONDS);
        AndroidDebugBridge.terminate();
    }

    private String adbPath() {
        String wd = System.getProperty("user.dir");
        for (String sub : new String[]{"tools", "packaging/desktop/target/input/lib"}) {
            File f = new File(wd, sub + File.separator + "adb" + File.separator + "adb.exe");
            if (f.exists()) return f.getAbsolutePath();
        }
        return consolePath + File.separator + "adb.exe";
    }

    private void killAdb() {
        try {
            Process p = new ProcessBuilder(adbPath(), "kill-server")
                    .directory(new File(adbPath()).getParentFile()).start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (Exception e) { LOG.error("kill-server failed: {}", e.getMessage()); }
    }

    public String getAdbPath()                     { return adbPath(); }
    public String getPublicDeviceSerial(String idx) { return getDeviceSerial(idx); }

    // --- device discovery ---

    private void waitForBridge() throws InterruptedException {
        for (int i = 0; i < BRIDGE_PROBE_LOOPS; i++) {
            if (bridge != null && bridge.hasInitialDeviceList()) return;
            Thread.sleep(BRIDGE_PROBE_WAIT);
        }
    }

    protected IDevice findDevice(String idx) throws InterruptedException {
        waitForBridge();
        String serial = getDeviceSerial(idx);
        IDevice d = scan(serial);
        if (d != null) return d;

        LOG.info("Device {} not in bridge, connecting", serial);
        if (!adbConnect(serial)) { LOG.info("Cannot reach {} yet (emulator may still be booting)", serial); return null; }
        for (int i = 0; i < 5; i++) {
            d = scan(serial);
            if (d != null) { LOG.info("Connected {}", serial); return d; }
            Thread.sleep(1000);
        }
        LOG.warn("Device {} still absent after connect", serial);
        return null;
    }

    private IDevice scan(String serial) {
        for (IDevice d : bridge.getDevices()) if (serial.equals(d.getSerialNumber())) return d;
        return null;
    }

    private boolean adbConnect(String serial) {
        if (Thread.currentThread().isInterrupted()) return false;
        try {
            String ep = serial.startsWith("emulator-") ? "127.0.0.1:" + serial.substring(9) : serial;
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    new ProcessBuilder(adbPath(), "connect", ep)
                            .directory(new File(adbPath()).getParentFile()),
                    ADB_CONNECT_TIMEOUT);
            if (result.timedOut()) {
                LOG.info("adb connect to {} did not respond within {} seconds; killed the subprocess (will retry)",
                        ep, ADB_CONNECT_TIMEOUT.toSeconds());
                return false;
            }
            String output = result.output();
            return result.exitCode() == 0
                    && (output.contains("connected") || output.contains("already connected"));
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
          catch (Exception e) { LOG.error("Connect error {}: {}", serial, e.getMessage()); }
        return false;
    }

    // --- caching ---

    protected IDevice getCachedDevice(String idx) throws InterruptedException {
        long now = System.currentTimeMillis();
        IDevice d = devCache.get(idx); Long ts = devExpiry.get(idx);
        if (d != null && ts != null && now - ts < 30_000 && d.isOnline()) return d;
        d = findDevice(idx);
        if (d != null) { devCache.put(idx, d); devExpiry.put(idx, now); }
        return d;
    }

    protected void invalidateDeviceCache(String idx) { devCache.remove(idx); devExpiry.remove(idx); }

    /**
     * Running state at most {@link #RUNNING_STATUS_CACHE_MS} old, for observers that only
     * need to know whether an emulator is up. Each MuMu {@code player_state} probe leaked
     * about 1.3 threads in MuMuNxMain; uncached probes before every ADB action and on
     * every monitor tick reached 3,000 an hour and 121,808 threads by 20 Dec 2026.
     * Launch, close and stop decisions probe live through {@link #isRunning(String)}.
     */
    protected boolean isRunningCached(String idx) {
        long now = System.currentTimeMillis();
        Boolean v = runCache.get(idx); Long ts = runExpiry.get(idx);
        if (v != null && ts != null && now - ts < RUNNING_STATUS_CACHE_MS) return v;
        boolean live = isRunning(idx);
        runCache.put(idx, live); runExpiry.put(idx, now);
        return live;
    }

    protected void invalidateRunningStatusCache(String idx) { runCache.remove(idx); runExpiry.remove(idx); }
    public void invalidateAllCaches(String idx) { invalidateDeviceCache(idx); invalidateRunningStatusCache(idx); }

    // --- 3-phase retry ---

    protected <T> T withRetries(String idx, Function<IDevice, T> action, String tag) {
        if (!isRunningCached(idx)) {
            if (isStoppedAndUnreachable(idx, tag)) {
                throw new ADBConnectionException("Emulator " + idx + " is stopped; " + tag
                        + " not attempted until Initialize starts it");
            }
            LOG.warn("Device {} appears offline before {} — will attempt retries", idx, tag);
        }

        // Phase 1: standard retries
        AtomicInteger timeouts = new AtomicInteger();
        T result = retryLoop(idx, action, tag, "", timeouts);
        if (result != null) { recoveryBackoff.succeeded(idx); return result; }

        // Phase 2: emulator restart, unless recent restarts kept failing
        if (Thread.currentThread().isInterrupted())
            throw new ADBConnectionException("Interrupted before recovery for " + tag);
        Optional<Instant> paused = recoveryBackoff.pausedUntil(idx);
        if (paused.isPresent())
            throw new ADBConnectionException("Emulator " + idx + " recovery is paused until "
                    + localTime(paused.get()) + " after repeated failed restarts; " + tag + " not attempted");
        if (timeouts.get() >= HUNG_COMMAND_TIMEOUTS)
            onInstanceHung(idx, timeouts.get() + " ADB commands timed out during " + tag);
        LOG.warn("Recovering emulator for {} on dev {}", tag, idx);
        try {
            EmulatorRestart.restart(idx, restartLifecycle(idx), Thread::sleep);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ADBConnectionException("Interrupted during recovery for " + tag, e);
        } catch (Exception e) {
            throw new ADBConnectionException("Recovery failed for " + tag, e);
        } finally {
            invalidateAllCaches(idx);
        }

        // Phase 3: post-restart retries
        result = retryLoop(idx, action, tag, "post-restart ", new AtomicInteger());
        if (result != null) { recoveryBackoff.succeeded(idx); return result; }

        Optional<Instant> pause = recoveryBackoff.failed(idx);
        if (pause.isPresent())
            LOG.error("Emulator {} did not answer ADB after {} restarts in a row; pausing recovery until {}",
                    idx, EmulatorRecoveryBackoff.FAILURES_BEFORE_PAUSE, localTime(pause.get()));
        throw new ADBConnectionException("Exhausted retries for " + tag + " on " + idx);
    }

    /**
     * LDPlayer's status probe sometimes reports a usable instance as stopped, so only a
     * stopped status together with an unreachable ADB device counts as stopped.
     */
    private boolean isStoppedAndUnreachable(String idx, String tag) {
        if (idx == null || startupDevices.contains(idx)) {
            return false;
        }
        try {
            if (findDevice(idx) != null) {
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ADBConnectionException("Interrupted during " + tag, e);
        } catch (RuntimeException e) {
            return false;
        }
        invalidateRunningStatusCache(idx);
        return !isRunningCached(idx);
    }

    /** Startup keeps the full ADB retry window while a freshly booted emulator settles. */
    void setStartupInProgress(String idx, boolean inProgress) {
        if (inProgress) {
            startupDevices.add(idx);
        } else {
            startupDevices.remove(idx);
        }
    }

    /**
     * Closes the instance and confirms it stopped, force-closing a hung instance that
     * ignores the normal shutdown. Blocks for at most two bounded stop waits.
     */
    final EmulatorRestart.StopEvidence stopEmulator(String idx) throws InterruptedException {
        return stopEmulator(idx, Thread::sleep);
    }

    final EmulatorRestart.StopEvidence stopEmulator(String idx, EmulatorRestart.Sleeper sleeper)
            throws InterruptedException {
        return EmulatorRestart.stop(idx, restartLifecycle(idx), sleeper);
    }

    private EmulatorRestart.Lifecycle restartLifecycle(String idx) {
        return new EmulatorRestart.Lifecycle() {
            @Override public void close() { closeEmulator(idx); }
            @Override public boolean isRunning() { return EmulatorInstance.this.isRunning(idx); }
            @Override public boolean forceStop() { return forceStopEmulator(idx); }
            @Override public void launch() { launchEmulator(idx); }
        };
    }

    private static String localTime(Instant instant) {
        return DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault()).format(instant);
    }

    private <T> T retryLoop(String idx, Function<IDevice, T> action, String tag, String prefix,
                            AtomicInteger timeouts) {
        for (int i = 1; i <= RETRY_CEILING; i++) {
            if (Thread.currentThread().isInterrupted())
                throw new ADBConnectionException("Interrupted during " + prefix + tag);
            try {
                IDevice d = findDevice(idx);
                if (d == null) { if (i == RETRY_CEILING / 2) restartAdbIfShared(idx, tag); pause(INTER_RETRY_MS / 2); continue; }
                if (!d.isOnline()) { pause(2000); continue; }
                return action.apply(d);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ADBConnectionException("Interrupted during " + prefix + tag, e);
            } catch (Exception e) {
                if (isCommandTimeout(e)) timeouts.incrementAndGet();
                LOG.warn("{}Attempt {}/{} for {}: {}", prefix, i, RETRY_CEILING, tag, e.getMessage());
                if (i >= RETRY_CEILING - 2) { try { restartAdbIfShared(idx, tag); } catch (Exception ignored) {} pause(INTER_RETRY_MS); }
                else pause(INTER_RETRY_MS / 2);
            }
        }
        return null;
    }

    /**
     * Restarting the shared bridge drops every other emulator's connection. In 20-27 Dec
     * 2026 one unreachable emulator caused 257 of 274 screencap failures this way, so a
     * failure limited to one device only reconnects that device.
     */
    void restartAdbIfShared(String idx, String tag) {
        invalidateDeviceCache(idx);
        if (otherDeviceOnline(idx)) {
            LOG.info("Keeping the shared ADB bridge after {} failed on dev {}; other emulators are online",
                    tag, idx);
            return;
        }
        restartAdb();
    }

    protected boolean otherDeviceOnline(String idx) {
        AndroidDebugBridge current = bridge;
        if (current == null || !current.isConnected()) {
            return false;
        }
        String serial = getDeviceSerial(idx);
        for (IDevice device : current.getDevices()) {
            if (!sameDevice(serial, device.getSerialNumber()) && device.isOnline()) {
                return true;
            }
        }
        return false;
    }

    /** ADB also lists a local emulator on port N as emulator-(N-1). */
    static boolean sameDevice(String serial, String other) {
        if (serial == null || other == null) {
            return Objects.equals(serial, other);
        }
        if (serial.equals(other)) {
            return true;
        }
        String local = "127.0.0.1:";
        String alias = "emulator-";
        if (serial.startsWith(local) && other.startsWith(alias)) {
            try {
                return Integer.parseInt(serial.substring(local.length())) - 1
                        == Integer.parseInt(other.substring(alias.length()));
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return other.startsWith(local) && serial.startsWith(alias) && sameDevice(other, serial);
    }

    private static boolean isCommandTimeout(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause())
            if (t instanceof com.android.ddmlib.TimeoutException
                    || t instanceof com.android.ddmlib.ShellCommandUnresponsiveException) return true;
        return false;
    }

    // --- ADB health check ---

    public boolean performAdbHealthCheck(String idx) {
        LOG.info("ADB health check for dev {}", idx);
        if (probe(idx)) return true;

        if (otherDeviceOnline(idx)) {
            LOG.warn("ADB health check failed for dev {}; other emulators are online, so only this device reconnects", idx);
            try { Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            return probe(idx);
        }

        LOG.warn("Failed — restarting bridge");
        try { restartAdb(); Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        if (probe(idx)) return true;

        LOG.warn("Still failing — kill-server + restart");
        try { killAdb(); Thread.sleep(2000); restartAdb(); Thread.sleep(3000); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        return probe(idx);
    }

    private boolean probe(String idx) {
        try {
            invalidateDeviceCache(idx);
            IDevice d = findDevice(idx);
            if (d == null || !d.isOnline()) return false;
            CollectingOutputReceiver r = new CollectingOutputReceiver();
            d.executeShellCommand("echo adb_ok", r, 5000, TimeUnit.MILLISECONDS);
            return r.getOutput().trim().contains("adb_ok");
        } catch (Exception e) { return false; }
    }

    // Multi-emu load often truncates ~3.7MB RGBA under 4s; 8s gives headroom without IPC.
    static final int SCREENCAP_COMMAND_TIMEOUT_MS = 8000;

    private static final ThreadLocal<ExposedByteArrayOutputStream> SCREENCAP_BUFFER =
            ThreadLocal.withInitial(() -> new ExposedByteArrayOutputStream(720 * 1280 * 4 + 64));

    private static final class ExposedByteArrayOutputStream extends ByteArrayOutputStream {
        ExposedByteArrayOutputStream(int size) { super(size); }
        byte[] backingArray() { return buf; }
    }

    private static final int SCREENCAP_RETRY_ATTEMPTS = 3;
    private static final long SCREENCAP_RETRY_DELAY_MS = 300L;
    private static final long BRIDGE_RESTART_WAIT_MS = 15_000L;

    public RawImageData captureScreenshot(String idx) {
        String serial = getDeviceSerial(idx);
        if (serial == null) throw new ADBConnectionException("No serial for dev " + idx);
        ExposedByteArrayOutputStream buf = SCREENCAP_BUFFER.get();
        Exception lastFailure = null;
        int lastBytes = 0;
        int hungAttempts = 0;
        for (int attempt = 1; attempt <= SCREENCAP_RETRY_ATTEMPTS; attempt++) {
            buf.reset();
            try {
                IDevice d = getCachedDevice(idx);
                if (d == null || !d.isOnline()) {
                    throw new ADBConnectionException("Device is offline");
                }
                d.executeShellCommand("screencap", new CollectingOutputReceiver() {
                    @Override public void addOutput(byte[] data, int off, int len) { buf.write(data, off, len); }
                }, SCREENCAP_COMMAND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                int totalLen = buf.size();
                if (totalLen < 12) {
                    throw new RuntimeException("screencap too small");
                }
                byte[] raw = buf.backingArray();
                int w = le32(raw, 0), h = le32(raw, 4), fmt = le32(raw, 8);
                int bitsPerPixel = (fmt == 1) ? 32 : 16;
                int bytesPerPixel = bitsPerPixel / 8;
                int headerLength = totalLen - (w * h * bytesPerPixel);
                if (headerLength < 12 || headerLength > 64) {
                    headerLength = 12;
                }
                byte[] px = Arrays.copyOfRange(raw, headerLength, totalLen);
                RawImageData frame = RawImageData.capture(px, w, h, bitsPerPixel);
                lastFrame.put(idx, frame);
                lastFrameCapturedAtMs.put(idx, System.currentTimeMillis());
                ScreencapMetrics.recordCapture();
                return frame;
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(captureFailureMessage(idx, serial, buf.size(), e), e);
                }
                lastFailure = e;
                lastBytes = buf.size();
                if (e instanceof com.android.ddmlib.TimeoutException && lastBytes == 0) hungAttempts++;
                // Overnight bursts often saw receivedBytes=0 or truncated frames under load.
                // Retry briefly before escalating to a hard task failure.
                if (attempt < SCREENCAP_RETRY_ATTEMPTS) {
                    try {
                        if (lastBytes == 0) {
                            invalidateDeviceCache(idx);
                            awaitBridgeRestart();
                        }
                        Thread.sleep(SCREENCAP_RETRY_DELAY_MS * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(captureFailureMessage(idx, serial, lastBytes, e), e);
                    }
                }
            }
        }
        if (hungAttempts == SCREENCAP_RETRY_ATTEMPTS) {
            onInstanceHung(idx, hungAttempts + " screenshots in a row timed out without data");
        }
        throw new RuntimeException(
                captureFailureMessage(idx, serial, lastBytes, lastFailure) + "; attempts="
                        + SCREENCAP_RETRY_ATTEMPTS,
                lastFailure);
    }

    private void awaitBridgeRestart() throws InterruptedException {
        if (bridgeMtx.isLocked() && bridgeMtx.tryLock(BRIDGE_RESTART_WAIT_MS, TimeUnit.MILLISECONDS)) {
            bridgeMtx.unlock();
        }
    }

    static String captureFailureMessage(String idx, String serial, int receivedBytes, Exception failure) {
        String timeout = failure instanceof com.android.ddmlib.TimeoutException
                ? "commandTimeoutMs=" + SCREENCAP_COMMAND_TIMEOUT_MS
                : "commandTimeoutMs=" + SCREENCAP_COMMAND_TIMEOUT_MS
                        + " (not reached or not identified as timeout)";
        return "ADB screencap failed; emulator=" + idx
                + "; serial=" + serial
                + "; command=screencap"
                + "; " + timeout
                + "; receivedBytes=" + receivedBytes
                + "; exitDetail=ddmlib shell capture exposes no process exit code"
                + "; cause=" + failure.getClass().getSimpleName() + ": "
                + Objects.requireNonNullElse(failure.getMessage(), "no message");
    }

    private static int le32(byte[] b, int o) {
        return (b[o]&0xFF) | ((b[o+1]&0xFF)<<8) | ((b[o+2]&0xFF)<<16) | ((b[o+3]&0xFF)<<24);
    }

    // --- input ---

    // Package-private on purpose: only EmulatorController (same package) may
    // dispatch physical taps, and it is itself restricted to the shared input
    // layer by the repository-wide TapInputArchitectureTest rules.
    boolean touchArea(String idx, PointData a, PointData b)                    { return tap(idx, a, b, 1, 0); }
    boolean touchArea(String idx, PointData a, PointData b, int n, int delMs) { return tap(idx, a, b, n, delMs); }

    private boolean tap(String idx, PointData c1, PointData c2, int reps, int delMs) {
        return withRetries(idx, dev -> {
            Random rng = new Random();
            int x0 = Math.min(c1.getX(), c2.getX()), x1 = Math.max(c1.getX(), c2.getX());
            int y0 = Math.min(c1.getY(), c2.getY()), y1 = Math.max(c1.getY(), c2.getY());
            for (int t = 0; t < reps; t++) {
                int tx = x0 + rng.nextInt(Math.max(1, x1 - x0 + 1));
                int ty = y0 + rng.nextInt(Math.max(1, y1 - y0 + 1));
                try { dev.executeShellCommand("input tap " + tx + " " + ty, new NullOutputReceiver()); Thread.sleep(delMs); }
                catch (Exception e) { throw new RuntimeException(e); }
            }
            return Boolean.TRUE;
        }, "tap");
    }

    public void swipe(String idx, PointData from, PointData to) {
        swipe(idx, from, to, null);
    }

    public void swipe(String idx, PointData from, PointData to, int durationMs) {
        if (durationMs <= 0) {
            throw new IllegalArgumentException("Swipe duration must be positive");
        }
        swipe(idx, from, to, Integer.valueOf(durationMs));
    }

    private void swipe(String idx, PointData from, PointData to, Integer durationMs) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand(swipeCommand(from, to, durationMs), new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "swipe");
    }

    static String swipeCommand(PointData from, PointData to, Integer durationMs) {
        String command = "input swipe " + from.getX() + " " + from.getY()
                + " " + to.getX() + " " + to.getY();
        return durationMs == null ? command : command + " " + durationMs;
    }

    public void pressBackButton(String idx) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input keyevent KEYCODE_BACK", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "back");
    }

    public void writeText(String idx, String text) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input text \"" + esc(text) + "\"", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "text");
    }

    public void clearText(String idx, int n) {
        withRetries(idx, dev -> {
            try { for (int c = 0; c < n; c++) { dev.executeShellCommand("input keyevent KEYCODE_DEL", new NullOutputReceiver()); Thread.sleep(50); } }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "clear");
    }

    private String esc(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.replace(" ", "%s").replace("\"", "\\\"").replace("'", "\\'")
                .replace("$", "\\$").replace("`", "\\`").replace("\\", "\\\\")
                .replace("&", "\\&").replace("|", "\\|").replace(";", "\\;")
                .replace("<", "\\<").replace(">", "\\>").replace("(", "\\(").replace(")", "\\)");
    }

    // --- app management ---

    public boolean isAppInstalled(String idx, String pkg) {
        return withRetries(idx, dev -> {
            try {
                StringBuilder out = new StringBuilder();
                dev.executeShellCommand("pm list packages | grep " + pkg, new IShellOutputReceiver() {
                    public void addOutput(byte[] d, int o, int l) { out.append(new String(d, o, l)); }
                    public void flush() {} public boolean isCancelled() { return false; }
                });
                return !out.toString().trim().isEmpty();
            } catch (Exception e) { throw new RuntimeException(e); }
        }, "installed");
    }

    public boolean isPackageRunning(String idx, String pkg) {
        return withRetries(idx, dev -> {
            try {
                for (String cmd : List.of("dumpsys window windows", "dumpsys window displays",
                        "dumpsys window", "dumpsys activity activities")) {
                    CollectingOutputReceiver r = new CollectingOutputReceiver();
                    dev.executeShellCommand(cmd, r, 5, TimeUnit.SECONDS);
                    for (String line : r.getOutput().split("\\r?\\n")) {
                        String t = line.trim();
                        boolean win = cmd.contains("window"), act = cmd.contains("activity");
                        if (win && (t.contains("mCurrentFocus") || t.contains("mFocusedApp")) && t.contains(pkg + "/")) return true;
                        if (act && t.contains("mResumedActivity") && t.contains(pkg + "/")) return true;
                    }
                }
                return false;
            } catch (Exception e) { throw new RuntimeException(e); }
        }, "running");
    }

    public void launchApp(String idx, String pkg) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1", new NullOutputReceiver()); LOG.info("Launched {} on {}", pkg, idx); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "launch");
    }

    public void forceStopApp(String idx, String pkg) {
        withRetries(idx, dev -> {
            try {
                dev.executeShellCommand("am force-stop " + pkg, new NullOutputReceiver());
                LOG.info("Force-stopped {} on {}", pkg, idx);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return Boolean.TRUE;
        }, "force-stop");
    }

    public void sendGameToBackground(String idx) {
        withRetries(idx, dev -> {
            try { dev.executeShellCommand("input keyevent KEYCODE_HOME", new NullOutputReceiver()); }
            catch (Exception e) { throw new RuntimeException(e); }
            return Boolean.TRUE;
        }, "home");
    }

    // --- OCR ---

    public String readText(String idx, PointData a, PointData b) throws IOException, OcrException {
        return readText(idx, a, b, null, false);
    }

    public String readText(String idx, PointData a, PointData b, OcrSettingsData cfg) throws IOException, OcrException {
        return readText(idx, a, b, cfg, false);
    }

    public String readText(String idx, PointData a, PointData b, OcrSettingsData cfg, boolean reuseFrame) throws IOException, OcrException {
        RawImageData scr = selectFrame(lastFrame, idx, reuseFrame, () -> captureScreenshot(idx));
        if (scr == null) throw new IOException("Capture null");
        String lang = (EmulatorController.GAME == GameVersionEnum.CHINA) ? "eng+chi_sim" : "eng";
        if (cfg == null) {
            return OcrEngine.recognizeText(scr, a, b, lang);
        }
        return OcrEngine.recognizeText(scr, a, b, cfg);
    }

    static RawImageData selectFrame(Map<String, RawImageData> frames, String idx,
            boolean reuseFrame, Supplier<RawImageData> capture) {
        RawImageData cached = reuseFrame ? frames.get(idx) : null;
        return cached != null ? cached : capture.get();
    }

    public RawImageData peekLastFrame(String idx) {
        return lastFrame.get(idx);
    }

    public long lastFrameAgeMs(String idx) {
        Long capturedAt = lastFrameCapturedAtMs.get(idx);
        if (capturedAt == null) {
            return Long.MAX_VALUE;
        }
        return Math.max(0L, System.currentTimeMillis() - capturedAt);
    }

    protected int getColorComponent(RawImage img, int base, int bit) {
        return bit == -1 ? 0 : img.data[base + (bit / 8)] & 0xFF;
    }

    protected void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
