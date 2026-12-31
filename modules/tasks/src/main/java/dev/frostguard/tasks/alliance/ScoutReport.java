package dev.frostguard.tasks.alliance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One scout report. The game cuts counts off, so "1.4M" means 1,400,000 to 1,499,999, while counts below a
 * million are exact. The troop type percentages, cut off to 0.01, tie the counts together and narrow the open
 * ones down.
 *
 * @param total the owner's troops, without reinforcements
 * @param hundredthsOfPercent the share of each troop type. It covers owner and reinforcements together, so it is
 *     left empty for a reinforced city
 */
public record ScoutReport(ScoutTarget target, String power, Count total, boolean reinforced,
                   Map<TroopType, Integer> hundredthsOfPercent, List<Troops> troops, Map<String, Double> statBonuses) {

    private static final Pattern EXACT = Pattern.compile("\\d{1,3}(?:,\\d{3})*");
    private static final Pattern CUT_OFF = Pattern.compile("(\\d{1,3})\\.(\\d)([KM])");
    private static final double WHOLE = 10_000;
    private static final int NARROWING_ROUNDS = 60;

    public enum TroopType {
        INFANTRY,
        LANCER,
        MARKSMAN
    }

    /** The first word of a troop name, in order of the troop level it stands for. */
    public enum Tier {
        ROOKIE, TRAINED, SENIOR, VETERAN, HARDY, HEROIC, BRAVE, ELITE, SUPREME, APEX, HELIOS, EXALTED;

        public int level() {
            return ordinal() + 1;
        }
    }

    /** The lowest and highest number a shown count can stand for. */
    public record Count(long lowest, long highest) {

        static Optional<Count> parse(String shown) {
            String text = shown.strip();
            if (EXACT.matcher(text).matches()) {
                long value = Long.parseLong(text.replace(",", ""));
                return Optional.of(new Count(value, value));
            }
            Matcher cutOff = CUT_OFF.matcher(text);
            if (!cutOff.matches()) {
                return Optional.empty();
            }
            long unit = cutOff.group(3).equals("M") ? 100_000 : 100;
            long lowest = Long.parseLong(cutOff.group(1) + cutOff.group(2)) * unit;
            return Optional.of(new Count(lowest, lowest + unit - 1));
        }

        public long middle() {
            return (lowest + highest) / 2;
        }

        /** How far the real number can be from {@link #middle()}. */
        public long margin() {
            return highest - middle();
        }
    }

    public record Troops(Tier tier, TroopType type, Count count) {
    }

    /**
     * Narrows every count with the others and the percentages. Empty when they cannot all be true, which means
     * that something was misread or a troop line is missing.
     */
    Optional<ScoutReport> reconciled() {
        double[] whole = {total.lowest(), total.highest()};
        List<double[]> ranges = new ArrayList<>();
        troops.forEach(line -> ranges.add(new double[] {line.count().lowest(), line.count().highest()}));
        for (int round = 0; round < NARROWING_ROUNDS; round++) {
            narrow(whole, sum(ranges, null, 0), sum(ranges, null, 1));
            for (TroopType type : hundredthsOfPercent.keySet()) {
                double share = hundredthsOfPercent.get(type) / WHOLE;
                double nextShare = share + 1 / WHOLE;
                double[] group = {sum(ranges, type, 0), sum(ranges, type, 1)};
                narrow(whole, group[0] / nextShare, share == 0 ? whole[1] : group[1] / share);
                narrow(group, share * whole[0], nextShare * whole[1]);
                narrowLines(ranges, type, group);
            }
        }
        if (isImpossible(whole) || ranges.stream().anyMatch(ScoutReport::isImpossible)
                || !hasPossibleShares(ranges, whole)) {
            return Optional.empty();
        }
        List<Troops> narrowed = new ArrayList<>();
        for (int i = 0; i < troops.size(); i++) {
            narrowed.add(new Troops(troops.get(i).tier(), troops.get(i).type(), count(ranges.get(i))));
        }
        return Optional.of(new ScoutReport(target, power, count(whole), reinforced, hundredthsOfPercent,
                List.copyOf(narrowed), statBonuses));
    }

    public Map<TroopType, Long> countsByType() {
        Map<TroopType, Long> counts = new LinkedHashMap<>();
        for (TroopType type : TroopType.values()) {
            counts.put(type, troops.stream().filter(line -> line.type() == type)
                    .mapToLong(line -> line.count().middle()).sum());
        }
        return counts;
    }

    private boolean hasPossibleShares(List<double[]> ranges, double[] whole) {
        for (TroopType type : hundredthsOfPercent.keySet()) {
            double share = hundredthsOfPercent.get(type) / WHOLE;
            if (sum(ranges, type, 1) < share * whole[0] - 1
                    || sum(ranges, type, 0) > (share + 1 / WHOLE) * whole[1] + 1) {
                return false;
            }
        }
        return true;
    }

    private void narrowLines(List<double[]> ranges, TroopType type, double[] group) {
        for (int i = 0; i < ranges.size(); i++) {
            if (troops.get(i).type() == type) {
                double[] line = ranges.get(i);
                double othersLowest = sum(ranges, type, 0) - line[0];
                double othersHighest = sum(ranges, type, 1) - line[1];
                narrow(line, group[0] - othersHighest, group[1] - othersLowest);
            }
        }
    }

    private double sum(List<double[]> ranges, TroopType type, int end) {
        double sum = 0;
        for (int i = 0; i < ranges.size(); i++) {
            if (type == null || troops.get(i).type() == type) {
                sum += ranges.get(i)[end];
            }
        }
        return sum;
    }

    private static void narrow(double[] range, double lowest, double highest) {
        range[0] = Math.max(range[0], lowest);
        range[1] = Math.min(range[1], highest);
    }

    /** One troop of slack covers the rounding of the divisions. */
    private static boolean isImpossible(double[] range) {
        return range[0] > range[1] + 1;
    }

    private static Count count(double[] range) {
        long lowest = Math.round(Math.min(range[0], range[1]));
        return new Count(lowest, Math.max(lowest, Math.round(range[1])));
    }
}
