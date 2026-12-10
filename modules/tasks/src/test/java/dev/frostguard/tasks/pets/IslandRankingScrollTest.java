package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.pets.PetAdventureLaunch.Host;
import dev.frostguard.tasks.pets.PetAdventureLaunch.Outcome;

class IslandRankingScrollTest {

    @Test
    void keepsTheRankingStrokeAboveThePinnedSelfRow() {
        assertTrue(IslandRankingScroll.START.getY() < 980);
        assertTrue(IslandRankingScroll.START.getY() > IslandRankingScroll.END.getY() + 250);
        assertTrue(IslandRankingScroll.RETRY_START.getY() < IslandRankingScroll.START.getY());
        assertTrue(IslandRankingScroll.RETRY_START.getY() > IslandRankingScroll.RETRY_END.getY() + 200);
        assertEquals(700, IslandRankingScroll.DURATION_MS);
    }

    @Test
    void treatsAnUnchangedChiefBandAsNotScrolled() {
        BufferedImage frame = rankingFrame(0);
        assertFalse(IslandRankingScroll.moved(frame, rankingFrame(0)));
        assertTrue(IslandRankingScroll.moved(frame, rankingFrame(80)));
    }

    @Test
    void reportsAMissingSelectControlWithoutStarting() {
        PetAdventureLaunch.Result result = PetAdventureLaunch.startIdleChest(new IdleChest(), TemplatesEnum.PETS_CHEST_RED);

        assertEquals(Outcome.UNKNOWN, result.outcome());
        assertEquals("select-control", result.snapshotType());
        assertFalse(result.unverified());
    }

    private static BufferedImage rankingFrame(int shift) {
        BufferedImage image = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(30, 70, 120));
        graphics.fillRect(0, 0, 720, 1280);
        graphics.setColor(new Color(220, 230, 240));
        graphics.fillRect(180, 620 + shift, 340, 40);
        graphics.dispose();
        return image;
    }

    private static final class IdleChest implements Host {
        @Override
        public List<ImageSearchResultData> locateAll(TemplatesEnum template, SearchConfig config) {
            if (template == TemplatesEnum.PETS_CHEST_RED) {
                return List.of(ImageSearchResultData.hit(400, 700, 95));
            }
            return List.of();
        }

        @Override
        public ImageSearchResultData locate(TemplatesEnum template) {
            return ImageSearchResultData.miss();
        }

        @Override
        public void tap(ImageSearchResultData hit) {
        }

        @Override
        public void tapControl(PointData point) {
        }

        @Override
        public void sleep(long millis) {
        }

        @Override
        public void subtractStamina(int amount) {
        }

        @Override
        public void info(String message) {
        }

        @Override
        public String readPetPowerHint() {
            return "";
        }
    }
}
