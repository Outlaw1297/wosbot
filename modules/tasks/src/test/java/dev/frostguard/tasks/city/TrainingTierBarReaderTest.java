package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;

import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T10;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T11;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T7;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T8;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T9;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainingTierBarReaderTest {

    private static final String MARKSMAN_FRAME = "/training/marksman-t6-promotable-20260727.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // The app and other tests may already have loaded the native library in this JVM.
        }
    }

    @Test
    void identifiesLockedGreyCardsThatFailTheStrictSingleProbe() throws IOException {
        byte[] frame = resource(MARKSMAN_FRAME);

        TrainingTierBarReader.Reading reading = TrainingTierBarReader.read(
                marksmanTemplates(), template -> locate(frame, template));

        // T9 and T10 are greyscale (locked) in this frame and score below the strict 95 probe threshold.
        // The old probe missed them and swiped to the lower-tier end.
        assertTrue(locate(frame, TemplatesEnum.TRAINING_MARKSMAN_T10).getMatchScore() < 95);
        assertEquals(List.of(10, 9, 8, 7, 6), tiers(reading), reading.describe());
        assertEquals(0, reading.unidentifiedHigherSlots(), reading.describe());
    }

    @Test
    void rejectsNeighbourTemplateThatMatchesAnUnlockedCard() throws IOException {
        byte[] frame = resource(MARKSMAN_FRAME);

        // The T5 template scores above the identity threshold on the T6 card at the left edge.
        ImageSearchResultData t5 = locate(frame, TemplatesEnum.TRAINING_MARKSMAN_T5);
        assertTrue(t5.getMatchScore() >= TrainingTierBarReader.IDENTITY_SCORE, "T5 on T6 card: " + t5);

        TrainingTierBarReader.Reading reading = TrainingTierBarReader.read(
                marksmanTemplates(), template -> locate(frame, template));

        assertEquals(6, reading.lowestTier(), reading.describe());
        assertTrue(reading.rejectedMatches() >= 1, reading.describe());
    }

    @Test
    void selectsT8OnSavedFrameWhenGreyHigherTiersAreLocked() throws IOException {
        byte[] frame = resource(MARKSMAN_FRAME);
        List<Integer> probed = new ArrayList<>();
        int[] steps = {0};

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(
                new TrainingTierSelector.TierBar() {
                    @Override
                    public TrainingTierBarReader.Reading read() {
                        return TrainingTierBarReader.read(marksmanTemplates(), template -> locate(frame, template));
                    }

                    @Override
                    public TrainingTierSelector.TierState probe(TrainingTierBarReader.Card card) {
                        probed.add(card.tier());
                        return card.tier() >= 9
                                ? TrainingTierSelector.TierState.LOCKED
                                : TrainingTierSelector.TierState.UNLOCKED;
                    }

                    @Override
                    public void stepTowardLowerTiers() {
                        steps[0]++;
                    }
                });

        assertEquals(TrainingTierSelector.Outcome.SELECTED, selection.outcome());
        assertEquals(OptionalInt.of(8), selection.tier());
        assertEquals(List.of(10, 9, 8), probed);
        assertEquals(0, steps[0], "Selection on the first page must not move the bar");
    }

    @Test
    void reportsUnidentifiedCardRightOfHighestIdentifiedTier() {
        // Higher-tier end with T11 one slot left of the right edge: the last slot holds a tier without a
        // template, such as T12.
        Map<TemplatesEnum, ImageSearchResultData> matches = new EnumMap<>(TemplatesEnum.class);
        matches.put(TRAINING_INFANTRY_T7, match(75, 99));
        matches.put(TRAINING_INFANTRY_T8, match(210, 99));
        matches.put(TRAINING_INFANTRY_T9, match(345, 99));
        matches.put(TRAINING_INFANTRY_T10, match(480, 90));
        matches.put(TRAINING_INFANTRY_T11, match(150, 40));

        TrainingTierBarReader.Reading reading = TrainingTierBarReader.read(
                List.copyOf(matches.keySet()), matches::get);

        assertEquals(List.of(10, 9, 8, 7), tiers(reading), reading.describe());
        assertEquals(1, reading.unidentifiedHigherSlots(), reading.describe());
    }

    @Test
    void returnsEmptyReadingWithoutAStrongAnchor() {
        Map<TemplatesEnum, ImageSearchResultData> matches = new EnumMap<>(TemplatesEnum.class);
        matches.put(TRAINING_INFANTRY_T10, match(480, 91));
        matches.put(TRAINING_INFANTRY_T11, match(615, 90));

        TrainingTierBarReader.Reading reading = TrainingTierBarReader.read(
                List.copyOf(matches.keySet()), matches::get);

        assertTrue(reading.isEmpty());
    }

    @Test
    void parsesTierFromTemplateNameIncludingTwoDigitTiers() {
        assertEquals(11, TrainingTierBarReader.tierOf(TRAINING_INFANTRY_T11));
        assertEquals(7, TrainingTierBarReader.tierOf(TRAINING_INFANTRY_T7));
        assertThrows(IllegalArgumentException.class,
                () -> TrainingTierBarReader.tierOf(TemplatesEnum.TRAINING_TROOP_LOCKED));
    }

    private static ImageSearchResultData match(int x, double score) {
        return new ImageSearchResultData(score >= 90, new PointData(x, 690), score);
    }

    private static List<Integer> tiers(TrainingTierBarReader.Reading reading) {
        return reading.cardsDescending().stream().map(TrainingTierBarReader.Card::tier).toList();
    }

    private static List<TemplatesEnum> marksmanTemplates() {
        List<TemplatesEnum> templates = new ArrayList<>();
        for (TemplatesEnum template : TemplatesEnum.values()) {
            if (template.name().matches("TRAINING_MARKSMAN_T\\d+")) {
                templates.add(template);
            }
        }
        return templates;
    }

    private static ImageSearchResultData locate(byte[] frame, TemplatesEnum template) {
        return OpenCvPatternLocator.locatePattern(
                frame,
                template,
                TrainingTierBarReader.BAR_TOP_LEFT,
                TrainingTierBarReader.BAR_BOTTOM_RIGHT,
                0);
    }

    private static byte[] resource(String path) throws IOException {
        try (var stream = TrainingTierBarReaderTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
        }
    }
}
