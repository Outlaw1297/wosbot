package dev.frostguard.vision.labyrinth;

import java.util.Locale;

/**
 * Normalizes and matches OCR label strings against the six Labyrinth building
 * classes (and their known in-game aliases).
 *
 * <p>Handles variable capitalization, whitespace, punctuation, and minor OCR
 * spelling errors while enforcing a minimum similarity and margin over the
 * runner-up class so similar-looking or unrelated names return {@link LabyrinthBuildingClass#UNKNOWN}.
 */
public final class LabyrinthLabelMatcher {

    public record LabelMatch(
            LabyrinthBuildingClass buildingClass,
            double similarity,
            String normalizedInput,
            boolean matched) {

        public static LabelMatch unmatched(String normalizedInput, double bestScore) {
            return new LabelMatch(LabyrinthBuildingClass.UNKNOWN, bestScore, normalizedInput, false);
        }
    }

    private final LabyrinthRecognitionConfig config;

    public LabyrinthLabelMatcher(LabyrinthRecognitionConfig config) {
        this.config = config == null ? LabyrinthRecognitionConfig.defaults() : config;
    }

    public LabelMatch match(String rawOcrText) {
        String normalized = normalize(rawOcrText);
        if (normalized.length() < 4) {
            return LabelMatch.unmatched(normalized, 0.0);
        }

        LabyrinthBuildingClass bestClass = LabyrinthBuildingClass.UNKNOWN;
        double bestScore = 0.0;
        double secondBestScore = 0.0;

        for (LabyrinthBuildingClass candidate : LabyrinthBuildingClass.recognizableClasses()) {
            double classBest = 0.0;
            for (String alias : candidate.labelAliases()) {
                double score = scoreAgainstAlias(normalized, normalize(alias));
                if (score > classBest) {
                    classBest = score;
                }
            }
            if (classBest > bestScore) {
                secondBestScore = bestScore;
                bestScore = classBest;
                bestClass = candidate;
            } else if (classBest > secondBestScore) {
                secondBestScore = classBest;
            }
        }

        if (bestScore < config.ocrMinSimilarity()) {
            return LabelMatch.unmatched(normalized, bestScore);
        }
        if ((bestScore - secondBestScore) < config.ocrMinMarginOverSecond() && bestScore < 0.96) {
            return LabelMatch.unmatched(normalized, bestScore);
        }
        return new LabelMatch(bestClass, bestScore, normalized, true);
    }

    static String normalize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String cleaned = text.toLowerCase(Locale.ROOT)
                .replace('0', 'o')
                .replace('1', 'l')
                .replace('|', 'l')
                .replaceAll("[^a-z\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        // Strip common timer/status suffixes that can bleed into OCR crops ("opens in 1d 03:38:31").
        int opensIdx = cleaned.indexOf("opens in");
        if (opensIdx > 0) {
            cleaned = cleaned.substring(0, opensIdx).trim();
        }
        return cleaned;
    }

    private static double scoreAgainstAlias(String input, String alias) {
        if (input.isEmpty() || alias.isEmpty()) {
            return 0.0;
        }
        if (input.equals(alias)) {
            return 1.0;
        }
        double fullSim = levenshteinSimilarity(input, alias);
        // Handle partially obscured or padded OCR lines by checking best sliding window
        // when the input is longer than the alias (e.g. stray UI text around the banner).
        if (input.length() > alias.length() + 2) {
            double bestWindow = fullSim;
            int winLen = alias.length();
            for (int i = 0; i <= input.length() - winLen; i++) {
                String slice = input.substring(i, i + winLen);
                double sim = levenshteinSimilarity(slice, alias);
                if (sim > bestWindow) {
                    bestWindow = sim;
                }
            }
            // Slight discount when extracted from noisy surrounding text.
            return Math.max(fullSim, bestWindow * 0.96);
        }
        return fullSim;
    }

    static double levenshteinSimilarity(String a, String b) {
        int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) {
            return 1.0;
        }
        int dist = levenshteinDistance(a, b);
        return Math.max(0.0, 1.0 - ((double) dist / maxLen));
    }

    private static int levenshteinDistance(String a, String b) {
        int m = a.length();
        int n = b.length();
        int[] prev = new int[n + 1];
        int[] curr = new int[n + 1];
        for (int j = 0; j <= n; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= m; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= n; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[n];
    }
}
