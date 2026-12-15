package dev.frostguard.vision.ocr;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides text recognition from pre-processed images using Tesseract.
 *
 * <p>The tessdata directory is located once and then cached for the lifetime
 * of the JVM.
 */
public final class TesseractOcrProvider implements OcrProvider {

    private static final Logger log = LoggerFactory.getLogger(TesseractOcrProvider.class);

    /** Lazily resolved, then reused for every subsequent call. */
    private static volatile String resolvedTessdataDir;

    /**
     * Bounded pool of retained native Tesseract handles per language so LSTM weights
     * stay loaded across calls while allowing concurrent emulator threads to run OCR
     * in parallel without global lock contention.
     */
    private static final int MAX_POOLED_ENGINES_PER_LANG =
            Math.max(4, Math.min(8, Runtime.getRuntime().availableProcessors()));
    private static final Map<String, ArrayBlockingQueue<PooledEngine>> ENGINE_POOLS =
            new ConcurrentHashMap<>();
    private static final AtomicInteger ACTIVE_ENGINES = new AtomicInteger(0);
    private static final LongAdder TOTAL_CALLS = new LongAdder();
    private static final LongAdder POOL_HITS = new LongAdder();
    private static final LongAdder POOL_MISSES = new LongAdder();
    private static final LongAdder TOTAL_ELAPSED_MS = new LongAdder();

    public record PoolStats(
            int maxPoolPerLang,
            int activeEngines,
            long totalCalls,
            long poolHits,
            long poolMisses,
            long avgElapsedMs) {
    }

    public static PoolStats poolStats() {
        long calls = TOTAL_CALLS.sum();
        return new PoolStats(
                MAX_POOLED_ENGINES_PER_LANG,
                ACTIVE_ENGINES.get(),
                calls,
                POOL_HITS.sum(),
                POOL_MISSES.sum(),
                calls == 0L ? 0L : TOTAL_ELAPSED_MS.sum() / calls);
    }

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(TesseractOcrProvider::closePooledEngines,
                "tesseract-pool-shutdown"));
    }

    // =====================================================================
    //  Public entry points
    // =====================================================================

    @Override
    public String recognizeText(BufferedImage preparedImage, String lang) throws OcrException {
        long t0 = System.currentTimeMillis();
        log.debug("=== Recognition Started ===");

        requireValidCapture(preparedImage);

        String effectiveLang = (lang == null || lang.isBlank()) ? "eng" : lang;
        String recognised = recognizeWithPool(effectiveLang, preparedImage, 7, "");

        log.debug("=== Recognition Finished === elapsed={} ms, text='{}'",
                System.currentTimeMillis() - t0, recognised);
        return recognised;
    }

    @Override
    public String recognizeText(BufferedImage preparedImage, OcrSettingsData cfg) throws OcrException {
        long t0 = System.currentTimeMillis();
        log.debug("=== Recognition Started ===");

        requireValidCapture(preparedImage);

        int psm = cfg.hasTextLayout() ? mapTextLayout(cfg.textLayout()) : 3;
        String whitelist = cfg.hasAllowedChars() ? cfg.getAllowedChars() : "";
        String recognised = recognizeWithPool("eng", preparedImage, psm, whitelist);

        log.debug("=== Recognition Finished === elapsed={} ms, text='{}'",
                System.currentTimeMillis() - t0, recognised);
        return recognised;
    }

    private static String recognizeWithPool(String lang, BufferedImage img, int psm, String whitelist)
            throws OcrException {
        ArrayBlockingQueue<PooledEngine> pool = ENGINE_POOLS.computeIfAbsent(
                lang, ignored -> new ArrayBlockingQueue<>(MAX_POOLED_ENGINES_PER_LANG));
        PooledEngine engine = pool.poll();
        if (engine == null) {
            POOL_MISSES.increment();
            engine = new PooledEngine(lang);
        } else {
            POOL_HITS.increment();
        }
        long startNs = System.nanoTime();
        ACTIVE_ENGINES.incrementAndGet();
        TOTAL_CALLS.increment();
        boolean healthy = true;
        try {
            return engine.read(img, psm, whitelist).replace("\n", "").replace("\r", "").trim();
        } catch (TesseractException e) {
            healthy = false;
            throw new OcrException("Tesseract OCR failed", e);
        } catch (RuntimeException e) {
            healthy = false;
            throw e;
        } finally {
            ACTIVE_ENGINES.decrementAndGet();
            TOTAL_ELAPSED_MS.add((System.nanoTime() - startNs) / 1_000_000L);
            if (!healthy || !pool.offer(engine)) {
                engine.close();
            }
        }
    }

    private static void closePooledEngines() {
        for (ArrayBlockingQueue<PooledEngine> pool : ENGINE_POOLS.values()) {
            PooledEngine engine;
            while ((engine = pool.poll()) != null) {
                engine.close();
            }
        }
    }

    private static final class PooledEngine extends Tesseract {
        private boolean initialized;
        private boolean released;

        PooledEngine(String lang) {
            setDatapath(locateTessdata());
            setLanguage(lang);
            configureQuietOutput(this);
            setOcrEngineMode(1); // LSTM_ONLY
            setPageSegMode(7);
        }

        @Override
        protected void init() {
            if (released) {
                throw new IllegalStateException("Native OCR engine released");
            }
            if (!initialized) {
                super.init();
                initialized = true;
            }
        }

        @Override
        protected void dispose() {
            // Keep LSTM models loaded; only clear per-image state after doOCR.
            if (getAPI() != null && getHandle() != null) {
                getAPI().TessBaseAPIClear(getHandle());
            }
        }

        String read(BufferedImage image, int psm, String whitelist) throws TesseractException {
            init();
            getAPI().TessBaseAPISetPageSegMode(getHandle(), psm);
            getAPI().TessBaseAPISetVariable(getHandle(), "tessedit_char_whitelist",
                    whitelist == null ? "" : whitelist);
            return doOCR(image);
        }

        void close() {
            if (!released) {
                released = true;
                super.dispose();
            }
        }
    }

    static String quietConfigName(String osName) {
        return osName != null && osName.toLowerCase(Locale.ROOT).startsWith("windows")
                ? "quiet" : "quiet-unix";
    }

    private static void configureQuietOutput(Tesseract tesseract) {
        String osName = System.getProperty("os.name", "");
        // NUL is a Windows device name; Unix systems need /dev/null.
        tesseract.setConfigs(Collections.singletonList(quietConfigName(osName)));
    }

    static int mapTextLayout(TextLayout layout) {
        return switch (layout) {
            case SINGLE_LINE -> 7; // PSM_SINGLE_LINE
            case SINGLE_WORD -> 8; // PSM_SINGLE_WORD
            case TEXT_BLOCK  -> 6; // PSM_UNIFORM_BLOCK
            case SPARSE      -> 11; // PSM_SPARSE
            case AUTO        -> 3; // PSM_AUTO
            default          -> 3;
        };
    }

    /** Runs the engine and strips whitespace / line breaks. */
    private static String executeRecognition(Tesseract engine, BufferedImage img)
            throws OcrException {
        try {
            return engine.doOCR(img).replace("\n", "").replace("\r", "").trim();
        } catch (TesseractException e) {
            throw new OcrException("Tesseract OCR failed", e);
        }
    }

    // =====================================================================
    //  Tessdata resolution
    // =====================================================================

    /**
     * Walks upward from the working directory looking for a
     * {@code lib/tesseract} or {@code tools/tesseract} folder that
     * contains at least one {@code .traineddata} file.
     */
    static String locateTessdata() {
        if (resolvedTessdataDir != null) return resolvedTessdataDir;
        synchronized (TesseractOcrProvider.class) {
            if (resolvedTessdataDir != null) return resolvedTessdataDir;
            for (Path candidate : candidatePaths()) {
                File dir = candidate.toFile();
                if (containsTrainedModels(dir)) {
                    resolvedTessdataDir = dir.getAbsolutePath();
                    log.info("Tessdata located at {}", resolvedTessdataDir);
                    return resolvedTessdataDir;
                }
            }
            throw new IllegalStateException(
                    "No tessdata directory found — expected .traineddata files under lib/tesseract.");
        }
    }

    private static List<Path> candidatePaths() {
        List<Path> paths = new ArrayList<>();
        Path cwd = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();
        for (Path ancestor = cwd; ancestor != null; ancestor = ancestor.getParent()) {
            paths.add(ancestor.resolve("lib").resolve("tesseract"));
            paths.add(ancestor.resolve("tools").resolve("tesseract"));
        }
        return paths;
    }

    private static boolean containsTrainedModels(File dir) {
        if (!dir.isDirectory()) return false;
        File[] models = dir.listFiles(f -> f.getName().endsWith(".traineddata"));
        return models != null && models.length > 0;
    }

    // =====================================================================
    //  Validation
    // =====================================================================

    private static void requireValidCapture(BufferedImage capture) {
        if (capture == null) {
            throw new IllegalArgumentException("Prepared image must not be null.");
        }
    }
}
