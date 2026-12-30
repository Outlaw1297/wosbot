package dev.frostguard.tasks.combat.squads;

import java.util.List;

import dev.frostguard.api.configs.TemplatesEnum;

/** Heroes with a fixed place in the Bear Trap squads. The lists follow the operator's choice of 2026-12-29. */
enum BearHero {

    HECTOR("Hector", TroopClass.INFANTRY, TemplatesEnum.SQUAD_HERO_HECTOR),
    JERONIMO("Jeronimo", TroopClass.INFANTRY, TemplatesEnum.SQUAD_HERO_JERONIMO),
    MIA("Mia", TroopClass.LANCER, TemplatesEnum.SQUAD_HERO_MIA),
    RUFUS("Rufus", TroopClass.MARKSMAN, TemplatesEnum.SQUAD_HERO_RUFUS),
    BLANCHETTE("Blanchette", TroopClass.MARKSMAN, TemplatesEnum.SQUAD_HERO_BLANCHETTE),
    JESSIE("Jessie", TroopClass.LANCER, TemplatesEnum.SQUAD_HERO_JESSIE),
    JASSER("Jasser", TroopClass.MARKSMAN, TemplatesEnum.SQUAD_HERO_JASSER),
    SEO_YOON("Seo-yoon", TroopClass.MARKSMAN, TemplatesEnum.SQUAD_HERO_SEO_YOON),
    MAGNUS("Magnus", TroopClass.INFANTRY, TemplatesEnum.SQUAD_HERO_MAGNUS),
    REINA("Reina", TroopClass.LANCER, TemplatesEnum.SQUAD_HERO_REINA),
    BRADLEY("Bradley", TroopClass.MARKSMAN, TemplatesEnum.SQUAD_HERO_BRADLEY),
    SONYA("Sonya", TroopClass.LANCER, TemplatesEnum.SQUAD_HERO_SONYA);

    /**
     * One hero from each list calls the rally. With equal stars the first wins, so Rufus stands before Blanchette
     * and Hector before Jeronimo: the second of each can lead a joining squad instead.
     */
    static final List<List<BearHero>> RALLY = List.of(List.of(HECTOR, JERONIMO), List.of(MIA),
            List.of(RUFUS, BLANCHETTE));

    /** Only the first hero of a joining march helps the rally, and more stars help more. */
    static final List<BearHero> JOIN_LEADS = List.of(JESSIE, JASSER, SEO_YOON, MAGNUS, JERONIMO, REINA, BRADLEY,
            BLANCHETTE, SONYA);

    private final String shownName;
    private final TroopClass troopClass;
    private final TemplatesEnum portrait;

    BearHero(String shownName, TroopClass troopClass, TemplatesEnum portrait) {
        this.shownName = shownName;
        this.troopClass = troopClass;
        this.portrait = portrait;
    }

    TroopClass troopClass() {
        return troopClass;
    }

    TemplatesEnum portrait() {
        return portrait;
    }

    @Override
    public String toString() {
        return shownName;
    }
}
