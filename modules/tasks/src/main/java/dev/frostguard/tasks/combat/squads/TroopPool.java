package dev.frostguard.tasks.combat.squads;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The account's troops, shared out so that all squads can march at the same time. The squad that calls the rally is
 * filled first. The joining squads then get equal shares of what is left.
 */
final class TroopPool {

    /** One row of the troop list, which shows the highest tier first. */
    record Row(String name, TroopClass troopClass, int available) {

        @Override
        public String toString() {
            return name;
        }
    }

    /** Infantry and lancers per squad. Marksmen fill the rest. */
    record Mix(int infantry, int lancers) {
    }

    private final Map<Row, Integer> left = new LinkedHashMap<>();

    TroopPool(List<Row> rows) {
        rows.forEach(row -> left.put(row, row.available()));
    }

    TroopPool(TroopPool other) {
        left.putAll(other.left);
    }

    /**
     * Takes the troops of one squad out of the pool.
     *
     * @param squadsLeft how many squads still need troops, this one included; 1 lets it take everything
     */
    Map<Row, Integer> take(int capacity, int squadsLeft, Mix mix) {
        Map<TroopClass, Integer> share = new EnumMap<>(TroopClass.class);
        for (TroopClass troopClass : TroopClass.values()) {
            share.put(troopClass, left(troopClass) / squadsLeft);
        }
        int size = Math.min(capacity, share.values().stream().mapToInt(Integer::intValue).sum());
        int infantry = Math.min(size, Math.min(mix.infantry(), share.get(TroopClass.INFANTRY)));
        int lancers = Math.min(size - infantry, Math.min(mix.lancers(), share.get(TroopClass.LANCER)));
        int marksmen = Math.min(size - infantry - lancers, share.get(TroopClass.MARKSMAN));
        // Too few marksmen: more lancers, then more infantry complete the march.
        lancers += Math.min(size - infantry - lancers - marksmen, share.get(TroopClass.LANCER) - lancers);
        infantry = size - lancers - marksmen;

        Map<Row, Integer> taken = new LinkedHashMap<>();
        take(TroopClass.INFANTRY, infantry, taken);
        take(TroopClass.LANCER, lancers, taken);
        take(TroopClass.MARKSMAN, marksmen, taken);
        return taken;
    }

    private void take(TroopClass troopClass, int wanted, Map<Row, Integer> taken) {
        int missing = wanted;
        for (Map.Entry<Row, Integer> entry : left.entrySet()) {
            int amount = entry.getKey().troopClass() == troopClass ? Math.min(missing, entry.getValue()) : 0;
            if (amount > 0) {
                taken.put(entry.getKey(), amount);
                entry.setValue(entry.getValue() - amount);
                missing -= amount;
            }
        }
    }

    private int left(TroopClass troopClass) {
        return left.entrySet().stream().filter(entry -> entry.getKey().troopClass() == troopClass)
                .mapToInt(Map.Entry::getValue).sum();
    }
}
