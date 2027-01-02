package dev.frostguard.engine.schedule.priority;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.CityShieldSchedule;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.GatherSvsProtection;

import java.util.Map;

/**
 * Standard priority provider that assigns fixed scores to well-known
 * task types and honours user-specified overrides for custom tasks.
 */
public class DefaultTaskPriorityProvider implements TaskPriorityProvider {

    // Startup tasks outrank everything. A due building upgrade is next: other
    // work moves the city, and the furnace check cannot run after that.
    // City shield urgency is dynamic (near-expiry) via CityShieldSchedule.
    private static final Map<TpDailyTaskEnum, Integer> BUILTIN_SCORES = Map.of(
            TpDailyTaskEnum.INITIALIZE,                     1000,
            TpDailyTaskEnum.SKIP_TUTORIAL,                   950,
            TpDailyTaskEnum.CITY_UPGRADE_FURNACE,            940,
            TpDailyTaskEnum.CITY_UPGRADE_PRIORITISE_FURNACE, 940,
            TpDailyTaskEnum.BEAR_TRAP,                       900,
            TpDailyTaskEnum.ARENA,                           800
    );

    @Override
    public int getPriority(DelayedTask task) {
        TpDailyTaskEnum kind = task.getTpTask();

        if (kind == TpDailyTaskEnum.CITY_SHIELD_MAINTAIN
                || kind == TpDailyTaskEnum.CITY_SHIELD_EVENT) {
            return CityShieldSchedule.taskPriority(
                    task.getProfile(),
                    kind == TpDailyTaskEnum.CITY_SHIELD_EVENT);
        }

        if (kind == TpDailyTaskEnum.BEAR_TRAP) {
            return BearTrapParticipationSchedule.taskPriority(task.getProfile());
        }

        if (kind == TpDailyTaskEnum.GATHER_RESOURCES) {
            int holdPriority = GatherSvsProtection.taskPriority(task.getProfile());
            if (holdPriority > 0) {
                return holdPriority;
            }
        }

        // Check the static lookup first
        Integer builtinScore = BUILTIN_SCORES.get(kind);
        if (builtinScore != null) return builtinScore;

        // Dummy-task priority comes from the profile config
        if (kind == TpDailyTaskEnum.DUMMY_TASK) {
            Integer cfgPriority = task.getProfile().getConfig(
                    ConfigurationKeyEnum.DUMMY_TASK_PRIORITY_INT, Integer.class);
            return cfgPriority != null ? cfgPriority : 100;
        }

        // User-specified custom-task priority
        Integer custom = task.getCustomPriority();
        return custom != null ? custom : 0;
    }
}
