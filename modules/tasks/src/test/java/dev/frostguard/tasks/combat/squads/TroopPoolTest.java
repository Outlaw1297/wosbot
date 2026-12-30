package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.combat.squads.TroopPool.Mix;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;

class TroopPoolTest {

    private static final Mix ONE_INFANTRY = new Mix(1, 9_999);
    private static final Row INFANTRY = new Row("Apex Infantry", TroopClass.INFANTRY, 500_000);
    private static final Row LANCERS = new Row("Apex Lancer", TroopClass.LANCER, 400_000);

    @Test
    void marksmenFillTheRestOfAFullSquad() {
        Row marksmen = new Row("Helios Marksman", TroopClass.MARKSMAN, 900_000);
        TroopPool pool = new TroopPool(List.of(marksmen, INFANTRY, LANCERS));

        assertEquals(Map.of(INFANTRY, 1, LANCERS, 9_999, marksmen, 148_410), pool.take(158_410, 1, ONE_INFANTRY));
    }

    @Test
    void joiningSquadsShareWhatTheRallyLeaves() {
        Row marksmen = new Row("Helios Marksman", TroopClass.MARKSMAN, 390_000);
        Row lancers = new Row("Apex Lancer", TroopClass.LANCER, 39_999);
        TroopPool pool = new TroopPool(List.of(marksmen, INFANTRY, lancers));

        assertEquals(Map.of(INFANTRY, 1, lancers, 9_999, marksmen, 90_000), pool.take(100_000, 1, ONE_INFANTRY));
        for (int squadsLeft = 6; squadsLeft > 0; squadsLeft--) {
            Map<Row, Integer> troops = pool.take(100_000, squadsLeft, ONE_INFANTRY);
            assertEquals(50_000, troops.get(marksmen));
            assertEquals(5_000, troops.get(lancers));
            assertEquals(45_000, troops.get(INFANTRY));
        }
    }

    @Test
    void theHighestTierIsUsedFirst() {
        Row high = new Row("Hardy Marksman", TroopClass.MARKSMAN, 1_000);
        Row low = new Row("Rookie Marksman", TroopClass.MARKSMAN, 4_000);
        TroopPool pool = new TroopPool(List.of(high, low));

        assertEquals(Map.of(high, 1_000, low, 500), pool.take(1_500, 1, ONE_INFANTRY));
        assertEquals(Map.of(low, 1_500), pool.take(1_500, 1, ONE_INFANTRY));
    }

    @Test
    void anEmptyPoolGivesNothing() {
        TroopPool pool = new TroopPool(List.of(new Row("Rookie Marksman", TroopClass.MARKSMAN, 100)));
        pool.take(1_000, 1, ONE_INFANTRY);

        assertTrue(pool.take(1_000, 1, ONE_INFANTRY).isEmpty());
    }
}
