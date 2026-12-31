package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.tasks.combat.squads.SquadScreen.HeroCard;
import dev.frostguard.tasks.combat.squads.SquadScreen.Page;
import dev.frostguard.tasks.combat.squads.SquadScreen.Size;
import dev.frostguard.tasks.combat.squads.SquadScreen.VisibleRow;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;

class SquadScreenFrameTest {

    @BeforeAll
    static void loadOpenCv() throws Exception {
        SquadFrames.loadOpenCv();
    }

    @Test
    void recognizesEveryPage() {
        assertEquals(Page.SQUADS, SquadFrames.screen("squad-full").page());
        assertEquals(Page.HEROES, SquadFrames.screen("heroes-nobody-assigned").page());
        assertEquals(Page.SAVE, SquadFrames.screen("save-nothing-chosen").page());
        assertEquals(Page.SAVE, SquadFrames.screen("save-small-window").page());
        assertEquals(Page.OTHER, SquadFrames.screen(new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB)).page());
    }

    @Test
    void readsTheSquadSizeAndWhetherItCanBeSaved() {
        assertEquals(Optional.of(new Size(158_410, 158_410)), SquadFrames.screen("squad-full").size());
        assertEquals(Optional.of(new Size(12_219, 17_235)), SquadFrames.screen("squad-few-troops").size());
        assertEquals(Optional.of(new Size(0, 158_410)), SquadFrames.screen("squad-empty").size());
        assertTrue(SquadFrames.screen("squad-full").canSave());
        assertFalse(SquadFrames.screen("squad-empty").canSave());
    }

    @Test
    void readsSquadSizesThatLostACommaBefore() {
        assertEquals(Optional.of(new Size(116_545, 116_545)), SquadFrames.screen("size-116545-20261230").size());
        assertEquals(Optional.of(new Size(101_190, 101_190)), SquadFrames.screen("size-101190-20261230").size());
        assertEquals(Optional.of(new Size(120_000, 145_005)), SquadFrames.screen("squad-other-heroes").size());
    }

    @Test
    void acceptsMissingCommasButNoCutOrImpossibleNumbers() {
        assertEquals(Optional.of(new Size(116_545, 116_545)), SquadScreen.parseSize(",116545/116,545"));
        assertEquals(Optional.of(new Size(101_190, 101_190)), SquadScreen.parseSize(",101,190/101190"));
        assertEquals(Optional.of(new Size(0, 1_234_567)), SquadScreen.parseSize("0/1234,567"));
        for (String bad : List.of("", "116,54/116,545", "11,65,45/116,545", "1120,000/145,005", "12/500",
                "116,,545/116,545", "1/2/3000")) {
            assertEquals(Optional.empty(), SquadScreen.parseSize(bad), bad);
        }
        assertEquals(Optional.of(165_462), SquadScreen.parseAvailable("/165462"));
        assertEquals(Optional.of(300), SquadScreen.parseAvailable("/300"));
        assertEquals(Optional.empty(), SquadScreen.parseAvailable("/16,54"));
    }

    @Test
    void readsTheTroopRowsOnEveryPartOfTheList() {
        assertEquals(List.of(new Row("Helios Marksman", TroopClass.MARKSMAN, 751_713),
                new Row("Apex Infantry", TroopClass.INFANTRY, 539_427),
                new Row("Apex Lancer", TroopClass.LANCER, 469_764)), rows("squad-full"));
        assertEquals(List.of(new Row("Heroic Lancer", TroopClass.LANCER, 1_351),
                new Row("Hardy Infantry", TroopClass.INFANTRY, 13_164),
                new Row("Hardy Lancer", TroopClass.LANCER, 23_982)), rows("troops-middle"));
        assertEquals(List.of(new Row("Rookie Infantry", TroopClass.INFANTRY, 300),
                new Row("Rookie Lancer", TroopClass.LANCER, 300),
                new Row("Rookie Marksman", TroopClass.MARKSMAN, 300)), rows("troops-end"));
        assertEquals(List.of(new Row("Trained Marksman", TroopClass.MARKSMAN, 2_995),
                new Row("Rookie Infantry", TroopClass.INFANTRY, 3_974),
                new Row("Rookie Lancer", TroopClass.LANCER, 3_930)), rows("squad-few-troops"));
    }

    private static List<Row> rows(String frame) {
        return SquadFrames.screen(frame).troopRows().stream().map(VisibleRow::row).toList();
    }

    @Test
    void tapsTheCountOfTheFirstRow() {
        AreaData field = SquadFrames.screen("squad-full").troopRows().get(0).countField();

        assertTrue(field.topLeft().getY() > 588 && field.bottomRight().getY() < 616, field.toString());
    }

    @Test
    void noticesTheBoxForTypingANumber() {
        assertTrue(SquadFrames.screen("squad-number-box").isNumberBoxOpen());
        assertFalse(SquadFrames.screen("squad-full").isNumberBoxOpen());
        assertFalse(SquadFrames.screen("squad-empty").isNumberBoxOpen());
    }

    @Test
    void tellsWhetherTwoFramesShowTheSameHeroes() {
        SquadScreen squad = SquadFrames.screen("squad-full");

        assertTrue(squad.hasSameHeroes(SquadFrames.screen("squad-full-later")));
        assertFalse(squad.hasSameHeroes(SquadFrames.screen("squad-other-heroes")));
    }

    @Test
    void findsTheNamedHeroesWithTheirStars() {
        assertEquals(Map.of(BearHero.RUFUS, 24, BearHero.BRADLEY, 30, BearHero.MAGNUS, 23, BearHero.BLANCHETTE, 19,
                BearHero.SONYA, 19), heroes("heroes-nobody-assigned"));
        assertEquals(Map.of(BearHero.JESSIE, 30, BearHero.SEO_YOON, 29), heroes("heroes-more-stars"));
        assertEquals(Map.of(BearHero.JASSER, 11), heroes("heroes-one-assigned"));
        assertEquals(Map.of(), heroes("heroes-end"));
    }

    private static Map<BearHero, Integer> heroes(String frame) {
        SquadScreen screen = SquadFrames.screen(frame);
        Map<BearHero, Integer> stars = new EnumMap<>(BearHero.class);
        for (BearHero hero : BearHero.values()) {
            screen.heroCard(hero).ifPresent(card -> stars.put(hero, card.stars()));
        }
        return stars;
    }

    @Test
    void readsOnlyCompleteCards() {
        assertEquals(List.of(24, 26, 23, 30, 19, 23, 19, 19), SquadFrames.screen("heroes-nobody-assigned").heroCards()
                .stream().map(HeroCard::stars).toList());
        assertEquals(7, SquadFrames.screen("heroes-end").heroCards().size());
        assertEquals(5, SquadFrames.screen("heroes-one-assigned").heroCards().size());
    }

    @Test
    void findsTheChosenCard() {
        SquadScreen screen = SquadFrames.screen("heroes-nobody-assigned");

        assertEquals(List.of(true, false, false, false, false, false, false, false),
                screen.heroCards().stream().map(screen::isChosen).toList());
    }

    @Test
    void theBlinkingChosenCardDoesNotLookLikeAMovedList() {
        SquadScreen before = SquadFrames.screen("heroes-short-list");
        SquadScreen after = SquadFrames.screen("heroes-short-list-later");

        assertTrue(after.hasSameCards(before));
        assertTrue(before.isChosen(before.heroCards().get(0)) && after.isChosen(after.heroCards().get(0)));
        assertFalse(SquadFrames.screen("heroes-more-stars").hasSameCards(
                SquadFrames.screen("heroes-nobody-assigned")));
    }

    @Test
    void noticesWhenTheTroopListMoved() {
        assertTrue(SquadFrames.screen("troops-end").hasSameTroopList(SquadFrames.screen("troops-end")));
        assertFalse(SquadFrames.screen("troops-end").hasSameTroopList(SquadFrames.screen("troops-middle")));
    }

    @Test
    void recognizesTheSameHeroOnAnotherAccount() {
        List<HeroCard> cards = SquadFrames.screen("heroes-nobody-assigned").heroCards();
        List<HeroCard> others = SquadFrames.screen("heroes-all-assigned").heroCards();
        Portrait magnus = SquadFrames.screen("heroes-all-assigned").heroCard(BearHero.MAGNUS).orElseThrow().portrait();

        assertEquals(1, cards.stream().filter(card -> card.portrait().isSameHero(magnus)).count());
        for (int index = 0; index < cards.size(); index++) {
            for (int other = 0; other < index; other++) {
                assertFalse(cards.get(index).portrait().isSameHero(cards.get(other).portrait()));
            }
        }
        assertEquals(8, others.size());
    }

    @Test
    void seesWhichPlacesAreFilledAndWhatTheButtonDoes() {
        SquadScreen empty = SquadFrames.screen("heroes-nobody-assigned");
        SquadScreen one = SquadFrames.screen("heroes-one-assigned");
        SquadScreen full = SquadFrames.screen("heroes-all-assigned");

        assertEquals(List.of(false, false, false), IntStream.range(0, 3).mapToObj(empty::hasHero).toList());
        assertEquals(List.of(true, false, false), IntStream.range(0, 3).mapToObj(one::hasHero).toList());
        assertEquals(List.of(true, true, true), IntStream.range(0, 3).mapToObj(full::hasHero).toList());
        assertTrue(empty.canAssign() && !empty.canRemove());
        assertTrue(full.canRemove() && !full.canAssign());
    }

    @Test
    void confirmsOnlyAfterTheFormationIsChosen() {
        SquadScreen before = SquadFrames.screen("save-nothing-chosen");
        SquadScreen after = SquadFrames.screen("save-chosen");
        SquadScreen small = SquadFrames.screen("save-small-window");

        assertEquals(List.of(), chosen(before));
        assertEquals(Optional.empty(), before.confirmButton());
        assertEquals(List.of(5), chosen(after));
        assertEquals(953, middle(after.confirmButton().orElseThrow()), 4);
        assertEquals(List.of(1), chosen(SquadFrames.screen("save-chosen-with-name")));
        assertEquals(List.of(2), chosen(small));
        assertEquals(848, middle(small.confirmButton().orElseThrow()), 4);
    }

    private static List<Integer> chosen(SquadScreen screen) {
        return IntStream.rangeClosed(1, 7).filter(screen::isFormationChosen).boxed().toList();
    }

    private static int middle(AreaData area) {
        return (area.topLeft().getY() + area.bottomRight().getY()) / 2;
    }

    /** No account had the ratio ticked, so the test moves the tick of a real frame to the ratio's box. */
    @Test
    void switchesFromTroopRatioToTroopNumbers() {
        BufferedImage frame = SquadFrames.image("save-chosen");
        assertEquals(Optional.empty(), SquadFrames.screen(frame).quantityBoxToTick());

        int[] ticked = frame.getRGB(80, 713, 42, 44, null, 0, 42);
        int[] open = frame.getRGB(80, 774, 42, 44, null, 0, 42);
        frame.setRGB(80, 774, 42, 44, ticked, 0, 42);
        frame.setRGB(80, 713, 42, 44, open, 0, 42);

        assertEquals(735, middle(SquadFrames.screen(frame).quantityBoxToTick().orElseThrow()), 6);
    }
}
