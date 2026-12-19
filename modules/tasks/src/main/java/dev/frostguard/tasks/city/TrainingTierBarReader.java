package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads every visible troop-tier card from one frame of the training screen.
 *
 * <p>Locked cards are greyscale and score about 90 against their colour template (saved frame
 * {@code marksman-t6-promotable-20260727}), below the 95 used for a single strict probe. A neighbouring
 * template can also score above 90 on an unlocked card. The reader therefore accepts a lower identity score
 * only when the card sits where the tier order predicts: cards are a fixed pitch apart and the tier rises by
 * one per card from left to right. A strong match anchors that geometry.</p>
 */
final class TrainingTierBarReader {

    static final PointData BAR_TOP_LEFT = new PointData(0, 600);
    static final PointData BAR_BOTTOM_RIGHT = new PointData(720, 820);

    /** Centre-to-centre distance of adjacent tier cards (saved frame: 75, 212, 345, 480, 615). */
    static final int CARD_PITCH_PX = 135;
    /** A strong match that fixes the tier geometry for the frame. */
    static final double ANCHOR_SCORE = 95.0;
    /** Lowest score accepted for a card whose position agrees with the anchor; locked cards score about 90. */
    static final double IDENTITY_SCORE = 88.0;
    /** Cards centred outside this range are clipped by the screen edge and are not tapped. */
    static final int MIN_TAPPABLE_X = 40;
    static final int MAX_TAPPABLE_X = 680;

    private static final int POSITION_TOLERANCE_PX = CARD_PITCH_PX / 4;
    private static final Pattern TIER_TEMPLATE_NAME =
            Pattern.compile("TRAINING_(?:INFANTRY|LANCER|MARKSMAN)_T(\\d+)");

    record Card(int tier, TemplatesEnum template, ImageSearchResultData match) {
        int x() {
            return match.getPoint().getX();
        }
    }

    /**
     * @param cardsDescending identified cards, highest tier first
     * @param unidentifiedHigherSlots card positions right of the highest identified card that are still on
     *                                screen; at the higher-tier end these hold a tier without a template
     * @param rejectedMatches matches above the identity score that disagree with the anchored tier order
     */
    record Reading(List<Card> cardsDescending, int unidentifiedHigherSlots, int rejectedMatches) {
        static final Reading EMPTY = new Reading(List.of(), 0, 0);

        boolean isEmpty() {
            return cardsDescending.isEmpty();
        }

        int highestTier() {
            return cardsDescending.getFirst().tier();
        }

        int lowestTier() {
            return cardsDescending.getLast().tier();
        }

        String describe() {
            if (isEmpty()) {
                return "no tier card identified";
            }
            StringBuilder text = new StringBuilder();
            for (Card card : cardsDescending) {
                if (!text.isEmpty()) {
                    text.append(", ");
                }
                text.append('T').append(card.tier())
                        .append('@').append(card.x())
                        .append(String.format("(%.1f)", card.match().getMatchScore()));
            }
            if (unidentifiedHigherSlots > 0) {
                text.append("; unidentified higher slots=").append(unidentifiedHigherSlots);
            }
            if (rejectedMatches > 0) {
                text.append("; rejected out-of-order matches=").append(rejectedMatches);
            }
            return text.toString();
        }
    }

    private record Candidate(int tier, TemplatesEnum template, ImageSearchResultData match) {
    }

    private TrainingTierBarReader() {
    }

    /**
     * @param tierTemplates tier templates of one troop type, any order
     * @param bestMatchOnFrame best match of a template on the frame being read, with its score
     */
    static Reading read(List<TemplatesEnum> tierTemplates,
                        Function<TemplatesEnum, ImageSearchResultData> bestMatchOnFrame) {
        List<Candidate> candidates = new ArrayList<>();
        for (TemplatesEnum template : tierTemplates) {
            ImageSearchResultData match = bestMatchOnFrame.apply(template);
            if (match != null && match.getPoint() != null && match.getMatchScore() >= IDENTITY_SCORE) {
                candidates.add(new Candidate(tierOf(template), template, match));
            }
        }

        Candidate anchor = candidates.stream()
                .max(Comparator.comparingDouble(candidate -> candidate.match().getMatchScore()))
                .orElse(null);
        if (anchor == null || anchor.match().getMatchScore() < ANCHOR_SCORE) {
            return Reading.EMPTY;
        }

        List<Card> cards = new ArrayList<>();
        int rejected = 0;
        for (Candidate candidate : candidates) {
            int dx = candidate.match().getPoint().getX() - anchor.match().getPoint().getX();
            int slotOffset = Math.round((float) dx / CARD_PITCH_PX);
            boolean onSlot = Math.abs(dx - slotOffset * CARD_PITCH_PX) <= POSITION_TOLERANCE_PX;
            if (onSlot && candidate.tier() == anchor.tier() + slotOffset) {
                cards.add(new Card(candidate.tier(), candidate.template(), candidate.match()));
            } else {
                rejected++;
            }
        }
        cards.sort(Comparator.comparingInt(Card::tier).reversed());

        int highestX = cards.getFirst().x();
        int unidentifiedHigher = Math.max(0, (MAX_TAPPABLE_X - highestX) / CARD_PITCH_PX);
        List<Card> tappable = cards.stream()
                .filter(card -> card.x() >= MIN_TAPPABLE_X && card.x() <= MAX_TAPPABLE_X)
                .toList();
        if (tappable.isEmpty()) {
            return Reading.EMPTY;
        }
        return new Reading(tappable, unidentifiedHigher, rejected);
    }

    static int tierOf(TemplatesEnum template) {
        Matcher matcher = TIER_TEMPLATE_NAME.matcher(template.name());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a troop tier template: " + template.name());
        }
        return Integer.parseInt(matcher.group(1));
    }
}
