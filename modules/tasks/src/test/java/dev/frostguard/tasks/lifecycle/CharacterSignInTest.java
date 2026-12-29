package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.lifecycle.CharacterSignIn.Check;
import dev.frostguard.tasks.lifecycle.CharacterSignIn.Outcome;
import dev.frostguard.tasks.lifecycle.CharacterSignIn.Switch;

class CharacterSignInTest {

    private static final int MAX = StartupRecoveryPolicy.MAX_CHARACTER_SWITCHES;

    @Test
    void aSwitchThatLandsOnANamesakeIsFollowedByAnother() {
        Script script = new Script(List.of(Check.MISMATCH, Check.MISMATCH, Check.MATCH),
                List.of(Switch.NEEDS_CHECK, Switch.NEEDS_CHECK));

        assertEquals(Outcome.CONFIRMED, CharacterSignIn.run(script, MAX));
        assertEquals(2, script.switches);
    }

    @Test
    void neverConfirmsAnotherCharacterWhenEverySwitchLandsOnTheWrongOne() {
        Script script = new Script(List.of(Check.MISMATCH, Check.MISMATCH, Check.MISMATCH, Check.MISMATCH),
                List.of(Switch.NEEDS_CHECK, Switch.NEEDS_CHECK, Switch.NEEDS_CHECK));

        assertEquals(Outcome.NOT_FOUND, CharacterSignIn.run(script, MAX));
        assertEquals(MAX, script.switches);
    }

    @Test
    void anUnreadableProfileAfterASwitchIsNotASuccess() {
        Script script = new Script(List.of(Check.MISMATCH, Check.UNREADABLE), List.of(Switch.NEEDS_CHECK));

        assertEquals(Outcome.UNREADABLE, CharacterSignIn.run(script, MAX));
    }

    @Test
    void theRightCharacterNeedsNoSwitch() {
        Script script = new Script(List.of(Check.MATCH), List.of());

        assertEquals(Outcome.CONFIRMED, CharacterSignIn.run(script, MAX));
        assertEquals(0, script.switches);
    }

    @Test
    void aMissingCharacterAndAMissingHomeScreenEndTheSignIn() {
        assertEquals(Outcome.NOT_FOUND, CharacterSignIn.run(
                new Script(List.of(Check.MISMATCH), List.of(Switch.NOT_FOUND)), MAX));
        assertEquals(Outcome.HOME_NOT_READY, CharacterSignIn.run(
                new Script(List.of(Check.MISMATCH), List.of(Switch.HOME_NOT_READY)), MAX));
        assertEquals(Outcome.HOME_NOT_READY, CharacterSignIn.run(
                new Script(List.of(Check.HOME_NOT_READY), List.of()), MAX));
    }

    /** Plays back checks and switches; asking for more than planned fails the test. */
    private static final class Script implements CharacterSignIn.Steps {
        private final Deque<Check> checks;
        private final Deque<Switch> planned;
        private int switches;

        private Script(List<Check> checks, List<Switch> planned) {
            this.checks = new ArrayDeque<>(checks);
            this.planned = new ArrayDeque<>(planned);
        }

        @Override
        public Check check() {
            return checks.removeFirst();
        }

        @Override
        public Switch switchCharacter() {
            switches++;
            return planned.removeFirst();
        }
    }
}
