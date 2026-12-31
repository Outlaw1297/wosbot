package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.pets.PetAdventureLaunch.Outcome;
import dev.frostguard.tasks.pets.PetAdventureLaunch.Result;

class PetAdventurePowerFallbackTest {

    private static final TemplatesEnum RED = TemplatesEnum.PETS_CHEST_RED;
    private static final TemplatesEnum PURPLE = TemplatesEnum.PETS_CHEST_PURPLE;
    private static final TemplatesEnum BLUE = TemplatesEnum.PETS_CHEST_BLUE;

    @Test
    void startsALowerChestWhenTheRedChestNeedsMorePower() {
        FakeMap map = new FakeMap(EnumSet.of(RED, PURPLE), EnumSet.of(RED));
        Set<TemplatesEnum> blocked = EnumSet.noneOf(TemplatesEnum.class);

        Result result = PetAdventureLaunch.startFirstIdle(map, blocked);

        assertEquals(Outcome.STARTED, result.outcome());
        assertEquals(List.of(RED, PURPLE), map.opened);
        assertEquals(Set.of(RED), blocked);
        assertEquals(2, map.backs);
    }

    @Test
    void skipsAChestTierRefusedEarlierInTheVisit() {
        FakeMap map = new FakeMap(EnumSet.of(RED, BLUE), EnumSet.of(RED));

        Result result = PetAdventureLaunch.startFirstIdle(map, EnumSet.of(RED));

        assertEquals(Outcome.STARTED, result.outcome());
        assertEquals(List.of(BLUE), map.opened);
    }

    @Test
    void reportsThePowerGateOnTheMapWhenNoLowerChestIsLeft() {
        FakeMap map = new FakeMap(EnumSet.of(RED), EnumSet.of(RED));

        Result result = PetAdventureLaunch.startFirstIdle(map, EnumSet.noneOf(TemplatesEnum.class));

        assertEquals(Outcome.INSUFFICIENT_POWER, result.outcome());
        assertTrue(result.onMap());
        assertEquals(0, map.stamina);
    }

    @Test
    void leavesTheLowestRefusedChestOpenForTheCaller() {
        FakeMap map = new FakeMap(EnumSet.of(RED, BLUE), EnumSet.of(RED, BLUE));

        Result result = PetAdventureLaunch.startFirstIdle(map, EnumSet.noneOf(TemplatesEnum.class));

        assertEquals(Outcome.INSUFFICIENT_POWER, result.outcome());
        assertFalse(result.onMap());
        assertEquals(List.of(RED, BLUE), map.opened);
    }

    @Test
    void stopsWhenBackDoesNotCloseSelectPet() {
        FakeMap map = new FakeMap(EnumSet.of(RED, PURPLE), EnumSet.of(RED));
        map.ignoreBack = true;

        Result result = PetAdventureLaunch.startFirstIdle(map, EnumSet.noneOf(TemplatesEnum.class));

        assertEquals(Outcome.UNKNOWN, result.outcome());
        assertEquals("power-gate-return", result.snapshotType());
        assertEquals(1, map.backs);
        assertEquals(0, map.stamina);
    }

    @Test
    void stopsWithoutSpendingWhenEveryPetIsAdventuring() {
        FakeMap map = new FakeMap(EnumSet.of(RED, PURPLE), EnumSet.of(RED, PURPLE));
        map.hint = "This pet is adventuring elsewhere.";
        Set<TemplatesEnum> blocked = EnumSet.noneOf(TemplatesEnum.class);

        Result result = PetAdventureLaunch.startFirstIdle(map, blocked);

        assertEquals(Outcome.NO_FREE_PET, result.outcome());
        assertFalse(result.unverified());
        assertEquals(List.of(RED), map.opened);
        assertEquals(Set.of(), blocked);
        assertEquals(0, map.stamina);
        assertEquals(0, map.backs);
    }

    @Test
    void keepsAnUnrecognizedHintUnknown() {
        FakeMap map = new FakeMap(EnumSet.of(RED), EnumSet.of(RED));
        map.hint = "";

        Result result = PetAdventureLaunch.startFirstIdle(map, EnumSet.noneOf(TemplatesEnum.class));

        assertEquals(Outcome.UNKNOWN, result.outcome());
        assertEquals("start-status", result.snapshotType());
        assertEquals(0, map.stamina);
    }

    private enum Screen { MAP, SPOT, SELECT, RUNNING }

    private static final class FakeMap implements PetAdventureLaunch.Host {
        private final Set<TemplatesEnum> chests;
        private final Set<TemplatesEnum> gated;
        private final List<TemplatesEnum> opened = new ArrayList<>();
        private Screen screen = Screen.MAP;
        private TemplatesEnum current;
        private boolean ignoreBack;
        private String hint = "10,000 Pet Power required! Current: 7,200";
        private int backs;
        private int stamina;

        private FakeMap(Set<TemplatesEnum> chests, Set<TemplatesEnum> gated) {
            this.chests = chests;
            this.gated = gated;
        }

        @Override
        public List<ImageSearchResultData> locateAll(TemplatesEnum template, SearchConfig config) {
            ImageSearchResultData hit = locate(template);
            return hit.isFound() ? List.of(hit) : List.of();
        }

        @Override
        public ImageSearchResultData locate(TemplatesEnum template) {
            boolean visible = switch (screen) {
                case MAP -> chests.contains(template);
                case SPOT -> template == TemplatesEnum.PETS_CHEST_SELECT;
                case SELECT -> template == TemplatesEnum.PETS_CHEST_START && !gated.contains(current);
                case RUNNING -> template == TemplatesEnum.PETS_CHEST_IN_ADVENTURE;
            };
            return visible ? ImageSearchResultData.hit(x(template), 600, 95) : ImageSearchResultData.miss();
        }

        @Override
        public void tap(ImageSearchResultData hit) {
            screen = screen == Screen.SPOT ? Screen.SELECT : Screen.RUNNING;
        }

        @Override
        public void tapControl(PointData point) {
            current = chests.stream().filter(chest -> x(chest) == point.getX()).findFirst().orElseThrow();
            opened.add(current);
            screen = Screen.SPOT;
        }

        @Override
        public void back() {
            backs++;
            if (!ignoreBack) {
                screen = screen == Screen.SELECT ? Screen.SPOT : Screen.MAP;
            }
        }

        @Override
        public void sleep(long millis) {
        }

        @Override
        public void subtractStamina(int amount) {
            stamina += amount;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public String readPetPowerHint() {
            return screen == Screen.SELECT && gated.contains(current) ? hint : "";
        }

        private static int x(TemplatesEnum template) {
            return template == RED ? 100 : template == PURPLE ? 300 : template == BLUE ? 500 : 360;
        }
    }
}
