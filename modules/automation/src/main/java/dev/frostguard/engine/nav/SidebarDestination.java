package dev.frostguard.engine.nav;

import dev.frostguard.api.configs.TemplatesEnum;

/** Destinations whose sidebar rows have stable visual identity. */
public enum SidebarDestination {
    RESEARCH_CENTER(SidebarSection.CITY, TemplatesEnum.GAME_HOME_SHORTCUTS_RESEARCH_CENTER,
            SidebarRowAction.GO),
    // Troop rows identify the barracks. Their right-side control is a green check,
    // not the blue Go arrow, so navigation falls back to that row's action slot.
    INFANTRY_CAMP(SidebarSection.CITY, TemplatesEnum.GAME_HOME_SHORTCUTS_INFANTRY,
            SidebarRowAction.GO),
    LANCER_CAMP(SidebarSection.CITY, TemplatesEnum.GAME_HOME_SHORTCUTS_LANCER,
            SidebarRowAction.GO),
    MARKSMAN_CAMP(SidebarSection.CITY, TemplatesEnum.GAME_HOME_SHORTCUTS_MARKSMAN,
            SidebarRowAction.GO),
    // The book icon only identifies the Learn Skills row under the Expert header.
    // The arrow on that row opens the building. The icon itself does not.
    EXPERT_TRAINING(SidebarSection.CITY, TemplatesEnum.LEFT_MENU_EXPERT_TRAINING_BUTTON,
            SidebarRowAction.GO),
    // The Arena icon changed twice by December 2026; rowIcons() lists every known design.
    ARENA(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_ARENA_CANNON, SidebarRowAction.GO),
    PET_ADVENTURE(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_PET_ADVENTURE,
            SidebarRowAction.GO),
    LAND_OF_HEROES(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_LAND_OF_HEROES,
            SidebarRowAction.CLAIM, SidebarRowAction.GO),
    LIFE_ESSENCE(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_LIFE_ESSENCE,
            SidebarRowAction.CLAIM, SidebarRowAction.GO),
    CRYSTAL_LABORATORY(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_CRYSTAL_LABORATORY,
            SidebarRowAction.GO),
    LIGHTHOUSE_INTEL(SidebarSection.DAILY, TemplatesEnum.SIDEBAR_DAILY_LIGHTHOUSE_INTEL,
            OpeningPolicy.WILDERNESS_INTEL, SidebarRowAction.GO),
    // A finished Daily row shows a check instead of Go. The trek routine taps this icon.
    TUNDRA_TREK(SidebarSection.DAILY, TemplatesEnum.LEFT_MENU_TUNDRA_TREK_BUTTON,
            SidebarRowAction.GO),
    TUNDRA_TREK_SUPPLIES(SidebarSection.DAILY, TemplatesEnum.TUNDRA_TREK_SUPPLIES,
            SidebarRowAction.CLAIM, SidebarRowAction.GO);

    private final SidebarSection section;
    private final TemplatesEnum rowIcon;
    private final OpeningPolicy openingPolicy;
    private final SidebarRowAction[] actions;

    SidebarDestination(SidebarSection section, TemplatesEnum rowIcon, SidebarRowAction... actions) {
        this(section, rowIcon, OpeningPolicy.SIDEBAR_ACTION, actions);
    }

    SidebarDestination(SidebarSection section, TemplatesEnum rowIcon,
                       OpeningPolicy openingPolicy, SidebarRowAction... actions) {
        this.section = section;
        this.rowIcon = rowIcon;
        this.openingPolicy = openingPolicy;
        this.actions = actions.clone();
    }

    public SidebarSection section() {
        return section;
    }

    public TemplatesEnum rowIcon() {
        return rowIcon;
    }

    /** Every known design of this row's icon, newest first. */
    public TemplatesEnum[] rowIcons() {
        if (this == ARENA) {
            return new TemplatesEnum[] {
                    TemplatesEnum.SIDEBAR_DAILY_ARENA_CANNON,
                    TemplatesEnum.SIDEBAR_DAILY_ARENA_SWORD,
                    TemplatesEnum.SIDEBAR_DAILY_ARENA };
        }
        return new TemplatesEnum[] { rowIcon };
    }

    /** Describes how the destination is opened after its sidebar row is validated. */
    public OpeningPolicy openingPolicy() {
        return openingPolicy;
    }

    public SidebarRowAction[] actions() {
        return actions.clone();
    }

    public enum OpeningPolicy {
        SIDEBAR_ACTION,
        WILDERNESS_INTEL
    }
}
