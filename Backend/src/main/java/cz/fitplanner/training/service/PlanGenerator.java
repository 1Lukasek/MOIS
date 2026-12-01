package cz.fitplanner.training.service;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.service.TemplateCatalog.Setup;
import cz.fitplanner.training.service.TemplateCatalog.Slot;
import cz.fitplanner.training.service.TemplateCatalog.Week;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Builds a week from the curated templates. Deterministic: same settings, same plan.
 * <ul>
 *   <li>Equipment setup: richest one the user's equipment allows; the split comes from days per week and goal.</li>
 *   <li>Level and goal set sets, reps and rest. Rows with a higher min_level are skipped.</li>
 *   <li>Time: main lifts first and never dropped (sets are trimmed to 2 first), timed holds (core) keep their
 *       time reserved while main lifts are trimmed, accessories while they fit, spare time gives main lifts one
 *       more set. Goals with cardio reserve a 10 minute finisher.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class PlanGenerator {

    static final int WARMUP_SECONDS = 300;
    /** Time under load of one set. */
    static final int WORK_SECONDS = 40;
    /** Moving to an exercise and preparing it. */
    static final int SETUP_SECONDS = 60;
    static final int TIMED_REST_SECONDS = 45;
    static final int FINISHER_SECONDS = 600;
    static final int FINISHER_MIN_WORKOUT_MINUTES = 40;
    static final int CARDIO_DAY_MAX_MINUTES = 60;
    static final int CARDIO_BLOCK_MIN_MINUTES = 10;
    static final int CARDIO_BLOCKS_MAX = 3;
    static final int MIN_SETS = 2;
    static final int MAX_SETS = 5;

    private final TemplateCatalog catalog;

    public record Request(ExperienceLevel level, Goal goal, int daysPerWeek, int workoutMinutes,
                          boolean gymAccess, Set<Integer> equipmentIds) {
    }

    /** reps are null for TIMED and CARDIO; durationSeconds is per set (TIMED) or in total (CARDIO). */
    public record Item(int exerciseId, ExerciseRole role, int sets, Integer repsMin, Integer repsMax,
                       int restSeconds, Integer durationSeconds) {

        int seconds() {
            return switch (role) {
                case CARDIO -> durationSeconds;
                case TIMED -> sets * (durationSeconds + restSeconds) + SETUP_SECONDS;
                case MAIN, ACCESSORY -> sets * (WORK_SECONDS + restSeconds) + SETUP_SECONDS;
            };
        }
    }

    public record Day(int index, int weekday, DayType type, int estimatedMinutes, List<Item> items) {
    }

    public record Plan(Setup setup, List<Day> days) {
    }

    record Reps(int min, int max) {
    }

    record Prescription(int mainSets, int accessorySets, Reps mainReps, Reps accessoryReps,
                        int mainRest, int accessoryRest, int holdSeconds) {

        static Prescription of(ExperienceLevel level, Goal goal) {
            Prescription base = switch (level) {
                case BEGINNER -> new Prescription(3, 2, new Reps(10, 12), new Reps(12, 15), 90, 60, 30);
                case INTERMEDIATE -> new Prescription(4, 3, new Reps(6, 10), new Reps(10, 12), 120, 75, 45);
                case ADVANCED -> new Prescription(5, 3, new Reps(5, 8), new Reps(8, 12), 150, 90, 60);
            };
            return switch (goal) {
                case MUSCLE_GAIN -> base;
                case WEIGHT_LOSS -> new Prescription(base.mainSets, base.accessorySets,
                        plus(base.mainReps, 2), plus(base.accessoryReps, 2),
                        base.mainRest - 15, base.accessoryRest - 15, base.holdSeconds);
                case FITNESS -> new Prescription(base.mainSets, base.accessorySets,
                        moderate(base.mainReps), moderate(base.accessoryReps),
                        base.mainRest, base.accessoryRest, base.holdSeconds);
                case MAINTENANCE -> new Prescription(Math.max(MIN_SETS, base.mainSets - 1),
                        Math.max(MIN_SETS, base.accessorySets - 1), base.mainReps, base.accessoryReps,
                        base.mainRest, base.accessoryRest, base.holdSeconds);
            };
        }

        private static Reps plus(Reps reps, int n) {
            return new Reps(reps.min + n, reps.max + n);
        }

        private static Reps moderate(Reps reps) {
            return new Reps(Math.max(reps.min, 10), Math.max(reps.max, 15));
        }
    }

    /** available tells which exercises exist in the catalog now; other rows are skipped. */
    public Plan generate(Request request, IntPredicate available) {
        Setup setup = catalog.chooseSetup(request.gymAccess(), request.equipmentIds());
        Week week = catalog.week(request.daysPerWeek(), request.goal());
        Prescription prescription = Prescription.of(request.level(), request.goal());
        boolean cardioGoal = request.goal() == Goal.WEIGHT_LOSS || request.goal() == Goal.FITNESS;
        List<Slot> finishers = cardioGoal && request.workoutMinutes() >= FINISHER_MIN_WORKOUT_MINUTES
                ? usable(catalog.slots(DayType.CARDIO, setup), request.level(), available) : List.of();

        List<Day> days = new ArrayList<>();
        int cardioDays = 0;
        for (int i = 0; i < week.days().size(); i++) {
            DayType type = week.days().get(i);
            List<Slot> rows = usable(catalog.slots(type, setup), request.level(), available);
            int weekday = week.weekdays().get(i);
            if (type == DayType.CARDIO) {
                days.add(cardioDay(i + 1, weekday, rows, cardioDays++, request.workoutMinutes()));
            } else {
                Slot finisher = finishers.isEmpty() ? null : finishers.get(i % finishers.size());
                days.add(strengthDay(i + 1, weekday, type, rows, prescription, request.workoutMinutes(), finisher));
            }
        }
        return new Plan(setup, days);
    }

    private Day strengthDay(int index, int weekday, DayType type, List<Slot> rows, Prescription p,
                            int workoutMinutes, Slot finisher) {
        int budget = workoutMinutes * 60 - WARMUP_SECONDS - (finisher == null ? 0 : FINISHER_SECONDS);

        List<Slot> mains = new ArrayList<>(rows.stream().filter(s -> s.role() == ExerciseRole.MAIN).toList());
        List<Slot> timed = new ArrayList<>(rows.stream().filter(s -> s.role() == ExerciseRole.TIMED).toList());
        int mainSets = p.mainSets();
        while (!mains.isEmpty() && seconds(mains, mainSets, p) + seconds(timed, p.accessorySets(), p) > budget) {
            if (mainSets > MIN_SETS) {
                mainSets--;
            } else if (mains.size() > 1) {
                mains.removeLast();
            } else {
                break;
            }
        }
        while (!timed.isEmpty() && seconds(mains, mainSets, p) + seconds(timed, p.accessorySets(), p) > budget) {
            timed.removeLast();
        }
        int remaining = Math.max(0, budget - seconds(mains, mainSets, p) - seconds(timed, p.accessorySets(), p));

        List<Slot> accessories = new ArrayList<>();
        for (Slot row : rows) {
            if (row.role() != ExerciseRole.ACCESSORY) {
                continue;
            }
            int cost = item(row, p, p.accessorySets()).seconds();
            if (cost > remaining) {
                break;
            }
            accessories.add(row);
            remaining -= cost;
        }

        int extraSetCost = WORK_SECONDS + p.mainRest();
        List<Item> items = new ArrayList<>();
        for (Slot row : rows) {
            if (mains.contains(row)) {
                int sets = mainSets;
                if (mainSets == p.mainSets() && sets < MAX_SETS && extraSetCost <= remaining) {
                    sets++;
                    remaining -= extraSetCost;
                }
                items.add(item(row, p, sets));
            } else if (timed.contains(row) || accessories.contains(row)) {
                items.add(item(row, p, p.accessorySets()));
            }
        }
        if (finisher != null) {
            items.add(cardio(finisher, FINISHER_SECONDS));
        }
        return new Day(index, weekday, type, minutes(items), items);
    }

    private Day cardioDay(int index, int weekday, List<Slot> rows, int ordinal, int workoutMinutes) {
        int total = Math.min(workoutMinutes - WARMUP_SECONDS / 60, CARDIO_DAY_MAX_MINUTES);
        List<Item> items = new ArrayList<>();
        if (!rows.isEmpty()) {
            int blocks = Math.max(1, Math.min(Math.min(CARDIO_BLOCKS_MAX, rows.size()), total / CARDIO_BLOCK_MIN_MINUTES));
            for (int i = 0; i < blocks; i++) {
                int blockMinutes = total / blocks + (i < total % blocks ? 1 : 0);
                items.add(cardio(rows.get((ordinal + i) % rows.size()), blockMinutes * 60));
            }
        }
        return new Day(index, weekday, DayType.CARDIO, minutes(items), items);
    }

    private static List<Slot> usable(List<Slot> slots, ExperienceLevel level, IntPredicate available) {
        return slots.stream()
                .filter(s -> s.minLevel() == null || s.minLevel().compareTo(level) <= 0)
                .filter(s -> available.test(s.exerciseId()))
                .toList();
    }

    private static int seconds(List<Slot> slots, int sets, Prescription p) {
        return slots.stream().mapToInt(s -> item(s, p, sets).seconds()).sum();
    }

    /** Warm-up plus the time of all items, rounded up. */
    static int minutes(List<Item> items) {
        int seconds = WARMUP_SECONDS + items.stream().mapToInt(Item::seconds).sum();
        return (seconds + 59) / 60;
    }

    private static Item item(Slot slot, Prescription p, int sets) {
        return switch (slot.role()) {
            case MAIN -> new Item(slot.exerciseId(), ExerciseRole.MAIN, sets,
                    p.mainReps().min(), p.mainReps().max(), p.mainRest(), null);
            case ACCESSORY -> new Item(slot.exerciseId(), ExerciseRole.ACCESSORY, sets,
                    p.accessoryReps().min(), p.accessoryReps().max(), p.accessoryRest(), null);
            case TIMED -> new Item(slot.exerciseId(), ExerciseRole.TIMED, sets,
                    null, null, TIMED_REST_SECONDS, p.holdSeconds());
            case CARDIO -> throw new IllegalArgumentException("Cardio rows are built with cardio()");
        };
    }

    private static Item cardio(Slot slot, int seconds) {
        return new Item(slot.exerciseId(), ExerciseRole.CARDIO, 1, null, null, 0, seconds);
    }
}
