package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.MuscleGroup;
import cz.fitplanner.training.service.PlanGenerator.Day;
import cz.fitplanner.training.service.PlanGenerator.Item;
import cz.fitplanner.training.service.PlanGenerator.Plan;
import cz.fitplanner.training.service.PlanGenerator.Prescription;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlanGeneratorTest {

    private static final Set<MuscleGroup> KEY_GROUPS = EnumSet.of(MuscleGroup.CHEST, MuscleGroup.BACK,
            MuscleGroup.SHOULDERS, MuscleGroup.BICEPS, MuscleGroup.TRICEPS, MuscleGroup.QUADS,
            MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CORE);

    private final TemplateCatalog catalog = new TemplateCatalog();
    private final PlanGenerator generator = new PlanGenerator(catalog);

    @Test
    void prescriptionFollowsLevelAndGoal() {
        Prescription beginner = Prescription.of(ExperienceLevel.BEGINNER, Goal.MUSCLE_GAIN);
        assertEquals(3, beginner.mainSets());
        assertEquals(2, beginner.accessorySets());
        assertEquals(10, beginner.mainReps().min());
        assertEquals(12, beginner.mainReps().max());
        assertEquals(90, beginner.mainRest());

        Prescription intermediate = Prescription.of(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN);
        assertEquals(4, intermediate.mainSets());
        assertEquals(6, intermediate.mainReps().min());
        assertEquals(10, intermediate.mainReps().max());
        assertEquals(120, intermediate.mainRest());
        assertEquals(75, intermediate.accessoryRest());

        Prescription advanced = Prescription.of(ExperienceLevel.ADVANCED, Goal.MUSCLE_GAIN);
        assertEquals(5, advanced.mainSets());
        assertEquals(5, advanced.mainReps().min());
        assertEquals(8, advanced.mainReps().max());
        assertEquals(150, advanced.mainRest());
        assertEquals(8, advanced.accessoryReps().min());
        assertEquals(12, advanced.accessoryReps().max());

        Prescription loss = Prescription.of(ExperienceLevel.INTERMEDIATE, Goal.WEIGHT_LOSS);
        assertEquals(8, loss.mainReps().min());
        assertEquals(12, loss.mainReps().max());
        assertEquals(105, loss.mainRest());
        assertEquals(60, loss.accessoryRest());

        Prescription fitness = Prescription.of(ExperienceLevel.ADVANCED, Goal.FITNESS);
        assertEquals(10, fitness.mainReps().min());
        assertEquals(15, fitness.mainReps().max());

        Prescription maintenance = Prescription.of(ExperienceLevel.BEGINNER, Goal.MAINTENANCE);
        assertEquals(2, maintenance.mainSets());
        assertEquals(2, maintenance.accessorySets());
        assertEquals(3, Prescription.of(ExperienceLevel.INTERMEDIATE, Goal.MAINTENANCE).mainSets());
    }

    @Test
    void setupFollowsEquipment() {
        assertEquals("GYM", generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, true, Set.of()).setup().key());
        assertEquals("DUMBBELLS",
                generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, false, Set.of(3, 8)).setup().key());
        assertEquals("BARBELL_CABLE",
                generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, false, Set.of(1, 3, 12)).setup().key());
        assertEquals("BARBELL",
                generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, false, Set.of(1, 3)).setup().key());
        assertEquals("CABLE",
                generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, false, Set.of(3, 12)).setup().key());
        assertEquals("BODYWEIGHT",
                generate(ExperienceLevel.BEGINNER, Goal.FITNESS, 3, 60, false, Set.of(7)).setup().key());
    }

    @Test
    void weekFollowsSplitTable() {
        Plan four = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 60, true, Set.of());
        assertEquals(List.of(DayType.CHEST_TRICEPS, DayType.BACK_BICEPS, DayType.LEGS_CORE, DayType.SHOULDERS_ARMS),
                four.days().stream().map(Day::type).toList());
        assertEquals(List.of(1, 2, 4, 5), four.days().stream().map(Day::weekday).toList());
        assertEquals(List.of(1, 2, 3, 4), four.days().stream().map(Day::index).toList());

        Plan fiveGain = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 5, 60, true, Set.of());
        assertEquals(DayType.UPPER, fiveGain.days().getLast().type());
        Plan fiveLoss = generate(ExperienceLevel.INTERMEDIATE, Goal.WEIGHT_LOSS, 5, 60, true, Set.of());
        assertEquals(1, fiveLoss.days().stream().filter(d -> d.type() == DayType.CARDIO).count());
    }

    @Test
    void mainLiftsGetSetsRepsAndRestOfTheLevel() {
        Plan plan = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 50, true, Set.of());
        Item bench = plan.days().getFirst().items().getFirst();
        assertEquals(73, bench.exerciseId());
        assertEquals(ExerciseRole.MAIN, bench.role());
        assertEquals(4, bench.sets());
        assertEquals(6, bench.repsMin());
        assertEquals(10, bench.repsMax());
        assertEquals(120, bench.restSeconds());
        assertNull(bench.durationSeconds());
    }

    @Test
    void spareTimeAddsOneSetToMainLifts() {
        Plan plan = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 120, true, Set.of());
        List<Item> items = plan.days().getFirst().items();
        assertEquals(5, items.get(0).sets());
        assertEquals(5, items.get(1).sets());
        assertEquals(3, items.get(2).sets());
    }

    @Test
    void shortSessionKeepsMainLiftsAndTrimsSetsFirst() {
        Plan plan = generate(ExperienceLevel.ADVANCED, Goal.MUSCLE_GAIN, 4, 30, true, Set.of());
        List<Item> items = plan.days().getFirst().items();
        List<Item> mains = items.stream().filter(i -> i.role() == ExerciseRole.MAIN).toList();
        assertEquals(2, mains.size());
        assertTrue(mains.getFirst().sets() < 5, "sets are trimmed to fit");
        assertTrue(plan.days().getFirst().estimatedMinutes() <= 30);
    }

    @Test
    void timedExercisesHaveDurationInsteadOfReps() {
        Plan plan = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 90, true, Set.of());
        Item plank = plan.days().get(2).items().stream().filter(i -> i.exerciseId() == 458).findFirst().orElseThrow();
        assertEquals(ExerciseRole.TIMED, plank.role());
        assertEquals(45, plank.durationSeconds());
        assertNull(plank.repsMin());
        assertNull(plank.repsMax());
    }

    @Test
    void rowsAboveTheUsersLevelAreSkipped() {
        Plan beginner = generate(ExperienceLevel.BEGINNER, Goal.MUSCLE_GAIN, 4, 90, true, Set.of());
        Plan intermediate = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 90, true, Set.of());
        List<Integer> backBeginner = ids(beginner.days().get(1));
        List<Integer> backIntermediate = ids(intermediate.days().get(1));
        assertFalse(backBeginner.contains(184), "deadlift");
        assertFalse(backBeginner.contains(475), "pull-ups");
        assertTrue(backIntermediate.contains(184));
        assertTrue(backIntermediate.contains(475));
    }

    @Test
    void unavailableExercisesAreSkipped() {
        Plan plan = generator.generate(request(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 90, true, Set.of()),
                id -> id != 73);
        assertFalse(ids(plan.days().getFirst()).contains(73));
        assertEquals(537, plan.days().getFirst().items().getFirst().exerciseId());
    }

    @Test
    void cardioGoalsEndStrengthDaysWithTenMinuteCardio() {
        for (Goal goal : List.of(Goal.WEIGHT_LOSS, Goal.FITNESS)) {
            Plan plan = generate(ExperienceLevel.INTERMEDIATE, goal, 4, 60, true, Set.of());
            for (Day day : plan.days()) {
                Item last = day.items().getLast();
                assertEquals(ExerciseRole.CARDIO, last.role(), goal + " " + day.type());
                assertEquals(600, last.durationSeconds());
                assertEquals(1, day.items().stream().filter(i -> i.role() == ExerciseRole.CARDIO).count());
            }
        }
        Plan gain = generate(ExperienceLevel.INTERMEDIATE, Goal.MUSCLE_GAIN, 4, 60, true, Set.of());
        gain.days().forEach(d -> assertTrue(d.items().stream().noneMatch(i -> i.role() == ExerciseRole.CARDIO)));
        Plan shortLoss = generate(ExperienceLevel.INTERMEDIATE, Goal.WEIGHT_LOSS, 4, 30, true, Set.of());
        shortLoss.days().forEach(d -> assertTrue(d.items().stream().noneMatch(i -> i.role() == ExerciseRole.CARDIO)));
    }

    @Test
    void cardioDayFillsTheSessionWithUpToThreeBlocks() {
        Plan plan = generate(ExperienceLevel.INTERMEDIATE, Goal.WEIGHT_LOSS, 5, 60, true, Set.of());
        Day cardio = plan.days().stream().filter(d -> d.type() == DayType.CARDIO).findFirst().orElseThrow();
        assertEquals(3, cardio.items().size());
        assertEquals(55 * 60, cardio.items().stream().mapToInt(Item::durationSeconds).sum());
        assertEquals(60, cardio.estimatedMinutes());
        assertTrue(cardio.items().stream().allMatch(i -> i.role() == ExerciseRole.CARDIO && i.sets() == 1));

        Plan shortPlan = generate(ExperienceLevel.INTERMEDIATE, Goal.WEIGHT_LOSS, 5, 15, true, Set.of());
        Day shortCardio = shortPlan.days().stream().filter(d -> d.type() == DayType.CARDIO).findFirst().orElseThrow();
        assertEquals(1, shortCardio.items().size());
        assertEquals(600, shortCardio.items().getFirst().durationSeconds());
    }

    @Test
    void sessionsNeverExceedTheChosenDuration() {
        for (ExperienceLevel level : ExperienceLevel.values()) {
            for (Goal goal : Goal.values()) {
                for (int minutes : List.of(15, 30, 45, 60, 75, 90, 120, 240)) {
                    for (int days = 1; days <= 7; days++) {
                        for (Day day : generate(level, goal, days, minutes, true, Set.of()).days()) {
                            assertTrue(day.estimatedMinutes() <= minutes,
                                    level + " " + goal + " " + days + "d " + minutes + "min day " + day.index()
                                            + " " + day.type() + " takes " + day.estimatedMinutes());
                            assertFalse(day.items().isEmpty());
                        }
                    }
                }
            }
        }
    }

    @Test
    void everyKeyMuscleGroupIsTrainedWhenThereIsEnoughTrainingTime() {
        List<String> failures = new ArrayList<>();
        for (ExperienceLevel level : ExperienceLevel.values()) {
            for (Goal goal : Goal.values()) {
                for (int minutes : List.of(45, 60, 75, 90, 120)) {
                    for (int days = 1; days <= 7; days++) {
                        if (days * minutes < 180) {
                            continue;
                        }
                        for (Gear gear : setups()) {
                            Plan plan = generator.generate(request(level, goal, days, minutes, gear.gym(), gear.equipment()),
                                    id -> true);
                            Set<MuscleGroup> missing = EnumSet.copyOf(KEY_GROUPS);
                            missing.removeAll(groups(plan));
                            if (!missing.isEmpty()) {
                                failures.add(level + " " + goal + " " + days + "d x " + minutes + "min "
                                        + plan.setup().key() + " misses " + missing);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " plans miss muscle groups:\n" + String.join("\n", failures));
    }

    @Test
    void sameSettingsGiveTheSamePlan() {
        assertEquals(generate(ExperienceLevel.ADVANCED, Goal.FITNESS, 6, 75, false, Set.of(3)),
                generate(ExperienceLevel.ADVANCED, Goal.FITNESS, 6, 75, false, Set.of(3)));
        assertNotNull(generate(ExperienceLevel.ADVANCED, Goal.FITNESS, 6, 75, false, Set.of(3)).setup());
    }

    private record Gear(boolean gym, Set<Integer> equipment) {
    }

    private static List<Gear> setups() {
        return List.of(new Gear(true, Set.of()), new Gear(false, Set.of(1, 3, 12)), new Gear(false, Set.of(1, 3)),
                new Gear(false, Set.of(3, 12)), new Gear(false, Set.of(3)), new Gear(false, Set.of(7)));
    }

    private Plan generate(ExperienceLevel level, Goal goal, int days, int minutes, boolean gym, Set<Integer> equipment) {
        return generator.generate(request(level, goal, days, minutes, gym, equipment), id -> true);
    }

    private static PlanGenerator.Request request(ExperienceLevel level, Goal goal, int days, int minutes,
                                                 boolean gym, Set<Integer> equipment) {
        return new PlanGenerator.Request(level, goal, days, minutes, gym, equipment);
    }

    private static List<Integer> ids(Day day) {
        return day.items().stream().map(Item::exerciseId).toList();
    }

    private Set<MuscleGroup> groups(Plan plan) {
        Set<MuscleGroup> result = EnumSet.noneOf(MuscleGroup.class);
        for (Day day : plan.days()) {
            Map<Integer, Set<MuscleGroup>> byExercise = new HashMap<>();
            catalog.slots(day.type(), plan.setup()).forEach(s -> byExercise.put(s.exerciseId(), s.groups()));
            for (Item item : day.items()) {
                result.addAll(byExercise.getOrDefault(item.exerciseId(), Set.of()));
            }
        }
        return result;
    }
}
