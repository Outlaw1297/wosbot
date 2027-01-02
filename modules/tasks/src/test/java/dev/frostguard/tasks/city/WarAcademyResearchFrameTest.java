package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.FlameTechStatEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;

class WarAcademyResearchFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void readsIdleWarAcademyResearchFromTheFinishedResearchSidebar() throws Exception {
        WarAcademyResearchQueue.Reading reading = WarAcademyResearchQueue.read(
                frame("war-academy-research-idle-20270101.png"));
        assertEquals(WarAcademyResearchQueue.State.IDLE, reading.state(), reading.text());
    }

    @Test
    void recognizesFireCrystalTechTreeTitle() throws Exception {
        String title = ocr(frame("fire-crystal-lancer-20270101.png"), FireCrystalTechScreen.TITLE);
        assertTrue(FireCrystalTechScreen.isOpen(title), title);
    }

    @Test
    void findsIncompleteFireCrystalTrainingBadges() throws Exception {
        assertIncompleteBadge(frame("fire-crystal-lancer-20270101.png"), "7/10");
        assertIncompleteBadge(frame("fire-crystal-infantry-20270101.png"), "7/10");
        assertIncompleteBadge(frame("fire-crystal-marksman-20270101.png"), "7/10");
    }

    @Test
    void recognizesFlameTechTabs() throws Exception {
        String tabs = ocr(frame("flame-tech-infantry-20270101.png"), FlameTechScreen.TREE_TITLE);
        assertTrue(FlameTechScreen.isOpen(tabs), tabs);
    }

    @Test
    void readsIncompleteFlameTechBadgesOnEachTab() throws Exception {
        assertFlameIncomplete(frame("flame-tech-infantry-top-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-lancer-top-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-marksman-top-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-infantry-mid-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-infantry-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-lancer-20270101.png"));
        assertFlameIncomplete(frame("flame-tech-marksman-20270101.png"));
    }

    @Test
    void classifiesStartableMaxedPrerequisiteAndObtainMoreDialogs() throws Exception {
        assertEquals(WarAcademyDialogClassifier.State.STARTABLE,
                classify("fire-crystal-startable-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.MAXED,
                classify("fire-crystal-maxed-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.STARTABLE,
                classify("flame-tech-startable-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.PREREQUISITE_BLOCKED,
                classify("flame-tech-prereq-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.PREREQUISITE_BLOCKED,
                classify("flame-tech-locked-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.INSUFFICIENT,
                classify("fire-crystal-obtain-more-20270101.png"));
        assertEquals(WarAcademyDialogClassifier.State.INSUFFICIENT,
                classify("flame-tech-obtain-rfc-20270101.png"));
    }

    @Test
    void classifiesFlameAndFireCrystalSpecialDialogs() throws Exception {
        WarAcademyNodeClassifier.Node healing = node("flame-infantry-healing-dialog-20270101.png");
        assertEquals(WarAcademySpecialSkillEnum.HEALING_RESOURCE_COST, healing.special(), healing.title());
        assertEquals(WarAcademyTroopFocusEnum.INFANTRY, healing.troop(), healing.title());

        WarAcademyNodeClassifier.Node firstAid = node("flame-infantry-firstaid-dialog-20270101.png");
        assertEquals(WarAcademySpecialSkillEnum.HEALING_TIME, firstAid.special(), firstAid.title());
        assertEquals(WarAcademyTroopFocusEnum.INFANTRY, firstAid.troop(), firstAid.title());

        WarAcademyNodeClassifier.Node marksmanHealing = node("flame-marksman-healing-dialog-20270101.png");
        assertEquals(WarAcademySpecialSkillEnum.HEALING_RESOURCE_COST, marksmanHealing.special(),
                marksmanHealing.title());
        assertEquals(WarAcademyTroopFocusEnum.MARKSMAN, marksmanHealing.troop(), marksmanHealing.title());

        WarAcademyNodeClassifier.Node attack = node("flame-infantry-attack-dialog-20270101.png");
        assertEquals(FlameTechStatEnum.ATTACK, attack.stat(), attack.title());
        assertEquals(WarAcademyTroopFocusEnum.INFANTRY, attack.troop(), attack.title());

        WarAcademyNodeClassifier.Node training = node("fire-crystal-marksman-training-dialog-20270101.png");
        assertEquals(WarAcademySpecialSkillEnum.TRAINING_COST, training.special(), training.title());
        assertEquals(WarAcademyTroopFocusEnum.MARKSMAN, training.troop(), training.title());
    }

    @Test
    void matchesTheResearchButtonOnStartableWarAcademyDialogs() throws Exception {
        assertTrue(researchTemplateFound(frame("fire-crystal-startable-20270101.png")));
        assertTrue(researchTemplateFound(frame("flame-tech-startable-20270101.png")));
        assertFalse(researchTemplateFound(frame("flame-tech-prereq-20270101.png")));
        assertFalse(researchTemplateFound(frame("fire-crystal-maxed-20270101.png")));
    }

    private static void assertIncompleteBadge(RawImageData frame, String expected) {
        List<FireCrystalTechScreen.Candidate> candidates = FireCrystalTechScreen.incompleteCandidates(frame);
        assertFalse(candidates.isEmpty(), "expected incomplete Fire Crystal badges");
        assertTrue(candidates.stream().anyMatch(candidate -> WarAcademyBadgeParser.parse(candidate.badgeText())
                        .filter(badge -> badge.current() == 7 && badge.maximum() == 10)
                        .isPresent()),
                expected + " " + candidates);
    }

    private static void assertFlameIncomplete(RawImageData frame) {
        List<FlameTechScreen.Candidate> candidates = FlameTechScreen.incompleteCandidates(frame);
        assertFalse(candidates.isEmpty(), "expected incomplete Flame Tech badges");
        assertTrue(candidates.stream().anyMatch(candidate -> WarAcademyBadgeParser.parse(candidate.badgeText())
                .filter(WarAcademyBadgeParser.Badge::incomplete)
                .isPresent()), candidates.toString());
    }

    private static WarAcademyNodeClassifier.Node node(String name) throws Exception {
        RawImageData frame = frame(name);
        String dialog = OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.DIALOG_BODY.topLeft(),
                WarAcademyResearchRoutine.DIALOG_BODY.bottomRight(),
                OcrSettingsData.forTextBlock())
                + " " + OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.MAXED_LABEL.topLeft(),
                WarAcademyResearchRoutine.MAXED_LABEL.bottomRight(),
                OcrSettingsData.forTextBlock());
        return WarAcademyNodeClassifier.classify(dialog);
    }

    private static WarAcademyDialogClassifier.State classify(String name) throws Exception {
        RawImageData frame = frame(name);
        String dialog = OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.DIALOG_BODY.topLeft(),
                WarAcademyResearchRoutine.DIALOG_BODY.bottomRight(),
                OcrSettingsData.forTextBlock())
                + " " + OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.MAXED_LABEL.topLeft(),
                WarAcademyResearchRoutine.MAXED_LABEL.bottomRight(),
                OcrSettingsData.forTextBlock());
        String title = OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.OBTAIN_MORE_TITLE.topLeft(),
                WarAcademyResearchRoutine.OBTAIN_MORE_TITLE.bottomRight(),
                OcrSettingsData.forTextBlock());
        boolean obtainMore = title != null && title.toLowerCase().contains("obtain");
        String researchLabel = OcrEngine.recognizeText(
                frame,
                WarAcademyResearchRoutine.RESEARCH_LABEL.topLeft(),
                WarAcademyResearchRoutine.RESEARCH_LABEL.bottomRight(),
                OcrSettingsData.assembler().textLayout(OcrSettingsData.TextLayout.SINGLE_LINE).build());
        boolean research = researchTemplateFound(frame)
                || (researchLabel != null && researchLabel.toLowerCase().contains("research"));
        return WarAcademyDialogClassifier.classify(research, obtainMore, dialog + " " + title);
    }

    private static boolean researchTemplateFound(RawImageData frame) {
        ImageSearchResultData research = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.RESEARCH_TEXT.getTemplate(),
                new PointData(0, 0),
                new PointData(720, 1280),
                80.0);
        return research != null && research.isFound();
    }

    private static String ocr(RawImageData frame, dev.frostguard.api.domain.AreaData area) throws Exception {
        String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(),
                OcrSettingsData.forTextBlock());
        return text == null ? "" : text.trim();
    }

    private static RawImageData frame(String name) throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(
                WarAcademyResearchFrameTest.class.getResourceAsStream("/war-academy/" + name), name));
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
