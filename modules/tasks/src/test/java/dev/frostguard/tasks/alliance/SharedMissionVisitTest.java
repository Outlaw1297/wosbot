package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.alliance.SharedMissionVisit.Outcome;
import dev.frostguard.tasks.alliance.SharedMissionVisit.Popup;
import dev.frostguard.tasks.alliance.SharedMissionVisit.Result;

class SharedMissionVisitTest {

    private static final String GEMS = "Use 15,000 Gem(s)";
    private static final String RESEARCH = "Use 1,800m of Speedups for Research (Gem Speedups excluded)";
    private static final String BEASTS = "Defeat 20 Beasts";
    private static final Set<SharedMissionGroup> UNWANTED =
            EnumSet.of(SharedMissionGroup.GEMS, SharedMissionGroup.SPEEDUPS);

    @Test
    void refreshesOnlySelectedGroupsOnEveryPage() {
        FakeBoard board = new FakeBoard(List.of(GEMS, BEASTS), List.of(RESEARCH, BEASTS));

        Result result = SharedMissionVisit.run(board, UNWANTED);

        assertEquals(Outcome.CHECKED, result.outcome());
        assertEquals(2, result.refreshed());
        assertEquals(List.of(GEMS, RESEARCH), board.rejected);
        assertEquals(3, board.opened, "A kept icon must not be opened twice");
    }

    @Test
    void leavesAndReportsATaskItCannotName() {
        FakeBoard board = new FakeBoard(List.of("", "Do something new"));

        Result result = SharedMissionVisit.run(board, EnumSet.allOf(SharedMissionGroup.class));

        assertEquals(0, result.refreshed());
        assertEquals(List.of("", "Do something new"), board.unnamed);
        assertEquals(List.of(), board.rejected);
        assertEquals(Outcome.CHECKED, result.outcome());
    }

    @Test
    void stopsAtTheFirstTaskWithoutARefreshButton() {
        FakeBoard board = new FakeBoard(List.of(GEMS, GEMS));
        board.popup = Popup.ACCEPT_ONLY;

        Result result = SharedMissionVisit.run(board, UNWANTED);

        assertEquals(Outcome.NOT_ALLOWED, result.outcome());
        assertEquals(1, board.opened);
        assertEquals(0, board.requested);
    }

    @Test
    void neverConfirmsAnUnexpectedPrompt() {
        FakeBoard board = new FakeBoard(List.of(GEMS));
        board.promptIsFree = false;

        Result result = SharedMissionVisit.run(board, UNWANTED);

        assertEquals(Outcome.UNVERIFIED, result.outcome());
        assertEquals(0, result.refreshed());
        assertEquals(List.of(), board.rejected);
    }

    @Test
    void doesNotCountARefreshThatChangedNothing() {
        FakeBoard board = new FakeBoard(List.of(GEMS, GEMS));
        board.rejectionWorks = false;

        Result result = SharedMissionVisit.run(board, UNWANTED);

        assertEquals(Outcome.UNVERIFIED, result.outcome());
        assertEquals(0, result.refreshed());
        assertEquals(1, board.requested, "An unconfirmed refresh must stop the visit");
    }

    @Test
    void skipsATaskAMemberTookMeanwhile() {
        FakeBoard board = new FakeBoard(List.of(GEMS));
        board.popup = Popup.TAKEN;

        assertEquals(Outcome.CHECKED, SharedMissionVisit.run(board, UNWANTED).outcome());
        assertEquals(0, board.requested);
    }

    @Test
    void stopsWhenATaskDoesNotOpenAndWhenTheBoardIsEmpty() {
        FakeBoard stuck = new FakeBoard(List.of(GEMS));
        stuck.popup = Popup.CLOSED;

        assertEquals(Outcome.UNVERIFIED, SharedMissionVisit.run(stuck, UNWANTED).outcome());
        assertEquals(Outcome.NOTHING_OPEN,
                SharedMissionVisit.run(new FakeBoard(List.of()), UNWANTED).outcome());
    }

    @ParameterizedTest
    @CsvSource({
            "CHECKED, false, 2026-12-26T12:31", "CHECKED, true, 2026-12-26T12:31",
            "UNVERIFIED, false, 2026-12-26T12:05", "UNVERIFIED, true, 2026-12-26T12:31",
            "NOTHING_OPEN, false, 2026-12-26T12:31", "NOTHING_OPEN, true, 2026-12-26T17:01",
            "NOT_ALLOWED, false, 2026-12-26T17:01"
    })
    void plansTheNextVisit(Outcome outcome, boolean repeated, LocalDateTime expected) {
        assertEquals(expected, SharedMissionVisit.nextVisit(outcome, LocalDateTime.parse("2026-12-26T12:00"),
                LocalDateTime.parse("2026-12-26T17:00"), repeated));
    }

    private static final class FakeBoard implements SharedMissionVisit.Host {
        private final List<List<String>> pages = new ArrayList<>();
        private final Set<String> kept = new HashSet<>();
        private final List<String> rejected = new ArrayList<>();
        private final List<String> unnamed = new ArrayList<>();
        private Popup popup = Popup.REFRESHABLE;
        private boolean promptIsFree = true;
        private boolean rejectionWorks = true;
        private boolean gone;
        private int page;
        private int current;
        private int opened;
        private int requested;

        @SafeVarargs
        private FakeBoard(List<String>... pages) {
            this.pages.addAll(List.of(pages));
        }

        @Override
        public List<PointData> openCards() {
            List<PointData> cards = new ArrayList<>();
            for (int i = 0; i < pages.get(page).size(); i++) {
                cards.add(new PointData(i, 0));
            }
            return cards;
        }

        private String task(PointData card) {
            return pages.get(page).get(card.getX());
        }

        @Override
        public boolean isKnownToStay(PointData card) {
            return kept.contains(task(card));
        }

        @Override
        public void rememberToStay(PointData card) {
            kept.add(task(card));
        }

        @Override
        public void openCard(PointData card) {
            opened++;
            gone = false;
            current = card.getX();
        }

        @Override
        public Popup popup() {
            return popup;
        }

        @Override
        public String readDescription() {
            return pages.get(page).get(current);
        }

        @Override
        public void reportUnnamed(String description) {
            unnamed.add(description);
        }

        @Override
        public void requestRefresh() {
            requested++;
        }

        @Override
        public boolean isRejectionPrompt() {
            return promptIsFree;
        }

        @Override
        public void confirmRejection() {
            if (rejectionWorks) {
                rejected.add(readDescription());
                gone = true;
            }
        }

        @Override
        public boolean isCardGone(PointData card) {
            return gone;
        }

        @Override
        public void closePopup() {
        }

        @Override
        public boolean nextPage() {
            return ++page < pages.size();
        }

        @Override
        public void sleep(long millis) {
        }

        @Override
        public void info(String message) {
        }
    }
}
