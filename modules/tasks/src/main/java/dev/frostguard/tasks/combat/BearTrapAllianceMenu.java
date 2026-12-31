package dev.frostguard.tasks.combat;

import java.util.Locale;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;

/** Finds an entry of the Alliance menu, which an Alliance Notice can cover. */
final class BearTrapAllianceMenu {

    static final SearchConfig ENTRY_SEARCH = SearchConfig.builder()
            .withThreshold(90)
            .withMaxAttempts(5)
            .build();
    static final int TRIES = 2;
    private static final int NOTICE_CLOSES = 2;

    interface Screen {
        void openAlliance();

        ImageSearchResultData findEntry();

        /** Text read where the notice shows its title, or null. */
        String noticeTitle();

        void closeNotice();

        void backToMap();

        /** Called on the screen where the entry was missing. */
        void missing(int attempt);
    }

    private BearTrapAllianceMenu() {
    }

    static boolean isNotice(String title) {
        return title != null && title.toLowerCase(Locale.ROOT).contains("alliance notice");
    }

    /** The entry, or a result that is not found after the menu was left again. */
    static ImageSearchResultData find(Screen screen) {
        ImageSearchResultData entry = null;
        for (int attempt = 1; attempt <= TRIES; attempt++) {
            screen.openAlliance();
            entry = screen.findEntry();
            // Reading the title costs time, and a visible entry shows that no notice covers the menu.
            for (int closes = 0; !entry.isFound() && closes < NOTICE_CLOSES && isNotice(screen.noticeTitle());
                    closes++) {
                screen.closeNotice();
                entry = screen.findEntry();
            }
            if (entry.isFound()) {
                return entry;
            }
            screen.missing(attempt);
            screen.backToMap();
        }
        return entry;
    }
}
