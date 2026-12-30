package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Uses the sizes of the hero list: at some positions it shows only one complete row. */
class ListPagesTest {

    private static final int ROWS = 11;
    private static final int ROW_PITCH = 143;
    private static final int ROW_HEIGHT = 110;
    private static final int WINDOW = 334;
    private static final int END = ROWS * ROW_PITCH - WINDOW;

    private int position;

    private record Page(int position, List<Integer> rows) {
    }

    @ParameterizedTest
    @ValueSource(ints = {110, 120, 127, 143, 157, 200})
    void showsEveryRowHoweverFarTheListSlides(int slide) {
        ListPages<Page> pages = pages(slide, slide / 3);
        TreeSet<Integer> seen = new TreeSet<>();

        Optional<Page> page = Optional.of(show(0));
        for (int count = 0; page.isPresent(); count++) {
            assertEquals(true, count < 40, "the list has no end");
            seen.addAll(page.get().rows());
            page = pages.after(page.get());
        }

        assertEquals(IntStream.range(0, ROWS).boxed().toList(), List.copyOf(seen));
        assertEquals(END, position);
    }

    @Test
    void stopsWhenTheListCannotBeBroughtBack() {
        ListPages<Page> pages = pages(600, 1);
        Page top = show(0);

        assertThrows(BearSquadVisit.UnexpectedScreenException.class, () -> pages.after(top));
    }

    private ListPages<Page> pages(int forward, int back) {
        return new ListPages<>(() -> show(position + forward), () -> show(position - back),
                (before, after) -> before.position() == after.position(),
                (before, after) -> after.rows().stream().anyMatch(before.rows()::contains));
    }

    private Page show(int wanted) {
        position = Math.max(0, Math.min(END, wanted));
        return new Page(position, IntStream.range(0, ROWS).filter(row -> row * ROW_PITCH >= position
                && row * ROW_PITCH + ROW_HEIGHT <= position + WINDOW).boxed().toList());
    }
}
