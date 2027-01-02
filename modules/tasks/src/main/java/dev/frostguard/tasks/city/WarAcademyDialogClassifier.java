package dev.frostguard.tasks.city;

import java.util.Locale;

final class WarAcademyDialogClassifier {

    enum State { STARTABLE, MAXED, PREREQUISITE_BLOCKED, INSUFFICIENT, UNKNOWN }

    private WarAcademyDialogClassifier() {
    }

    static State classify(boolean researchButtonFound, boolean obtainMore, String dialogText) {
        String normalized = dialogText == null
                ? ""
                : dialogText.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        if (obtainMore || normalized.contains("obtain more")) {
            return State.INSUFFICIENT;
        }
        if (normalized.contains("tech level maxed") || normalized.contains("level maxed")) {
            return State.MAXED;
        }
        // Prerequisite dialogs still show "Research Cost", so startable requires
        // the Research action itself rather than the word research in the body.
        if (researchButtonFound) {
            return State.STARTABLE;
        }
        if (normalized.contains("go") || normalized.contains("lv")) {
            return State.PREREQUISITE_BLOCKED;
        }
        return State.UNKNOWN;
    }
}
