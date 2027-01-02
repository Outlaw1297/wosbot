package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PolarSpecialRewardsBudgetTest {

    @Test
    void retainsTheInitialReadForTheWholeVisit() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(10);

        assertTrue(budget.requiresInitialRead());
        budget.recordInitialRead(3);

        assertFalse(budget.requiresInitialRead());
        assertEquals(3, budget.remaining());
    }

    @Test
    void decrementsOnlyWhenAConfirmedRallyConsumesTheBudget() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(10);
        budget.recordInitialRead(2);

        assertEquals(1, budget.consumeConfirmedRally());
        assertEquals(1, budget.remaining());
        assertEquals(0, budget.consumeConfirmedRally());
        assertTrue(budget.isExhausted());
    }

    @Test
    void recognizesAnInitiallyExhaustedBudget() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(10);
        budget.recordInitialRead(0);

        assertTrue(budget.isExhausted());
    }

    @Test
    void stopsForTheDayOnceTheCounterShowsTheDailyLimitWasUsed() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(5);
        budget.recordInitialRead(5);

        assertTrue(budget.isExhausted());
    }

    @Test
    void allowsOnlyTheRestOfTheDailyLimitAfterEarlierRallies() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(5);
        budget.recordInitialRead(7);

        assertEquals(2, budget.remaining());
        assertEquals(1, budget.consumeConfirmedRally());
        assertEquals(0, budget.consumeConfirmedRally());
        assertTrue(budget.isExhausted());
    }

    @Test
    void staysExhaustedWhenMoreRalliesThanTheLimitWereAlreadyDone() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(5);
        budget.recordInitialRead(2);

        assertTrue(budget.isExhausted());
    }

    @Test
    void allowsTheFullLimitOnAFreshDay() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(5);
        budget.recordInitialRead(10);

        assertEquals(5, budget.remaining());
    }

    @Test
    void neverExceedsTheLimitWhenTheCounterIsHigherThanExpected() {
        PolarSpecialRewardsBudget budget = budgetWithLimit(5);
        budget.recordInitialRead(15);

        assertEquals(5, budget.remaining());
    }

    @Test
    void keepsAnOutOfRangeLimitWithinTheDailyRewards() {
        assertEquals(1, budgetWithLimit(0).dailyLimit());
        assertEquals(10, budgetWithLimit(50).dailyLimit());
    }

    private static PolarSpecialRewardsBudget budgetWithLimit(int dailyLimit) {
        return new PolarSpecialRewardsBudget(dailyLimit);
    }
}
