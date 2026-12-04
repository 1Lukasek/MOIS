package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.BestType;
import cz.fitplanner.training.dto.TrainingDtos.ExercisePoint;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseStat;
import cz.fitplanner.training.dto.TrainingDtos.RecordEvent;
import cz.fitplanner.training.dto.TrainingDtos.TrainingStatistics;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutStat;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TrainingStatisticsServiceTest {

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final TrainingStatisticsService statistics = new TrainingStatisticsService(sessions, exercises);

    private final LocalDate monday = LocalDate.of(2026, 11, 9);

    @Test
    void recordsBeatTheEarlierDaysAndTheFirstLogIsTheBaseline() {
        WorkoutSession first = workout(monday);
        WorkoutSession second = workout(monday.plusDays(7));
        WorkoutSession third = workout(monday.plusDays(14));
        logSet(exercise(first, 73, true), 8, "60");
        logSet(exercise(second, 73, true), 8, "62.5");
        logSet(exercise(third, 73, true), 12, "60");
        history(first, second, third);

        TrainingStatistics result = statistics.of(5L);

        assertEquals(List.of(
                new RecordEvent(second.getDoneOn(), 73, BestType.WEIGHT, 62.5, 60.0),
                new RecordEvent(second.getDoneOn(), 73, BestType.ONE_REP_MAX, 79.2, 76.0),
                new RecordEvent(third.getDoneOn(), 73, BestType.ONE_REP_MAX, 84.0, 79.2)), result.records());
        assertEquals(new ExercisePoint(third.getDoneOn(), 60.0, 84.0, 0, 720.0),
                result.exercises().getFirst().days().get(2));
    }

    @Test
    void bodyWeightCountsRepsAndTheFirstWeightedSetHasNothingToBeat() {
        WorkoutSession first = workout(monday);
        WorkoutSession second = workout(monday.plusDays(2));
        WorkoutSession third = workout(monday.plusDays(4));
        logSet(exercise(first, 20, true), 10, null);
        logSet(exercise(second, 20, true), 12, null);
        logSet(exercise(third, 20, true), 5, "10");
        history(first, second, third);

        TrainingStatistics result = statistics.of(5L);

        assertEquals(List.of(new RecordEvent(second.getDoneOn(), 20, BestType.REPS, 12.0, 10.0)), result.records());
        assertEquals(new ExercisePoint(monday, 0, 0, 10, 0), result.exercises().getFirst().days().getFirst());
    }

    @Test
    void everyRecordIsAWorkoutAndOnlyLoggedExercisesAreListed() {
        WorkoutSession ticked = workout(monday);
        exercise(ticked, 73, true);
        exercise(ticked, 74, false);
        WorkoutSession logged = workout(monday.plusDays(1));
        logSet(exercise(logged, 73, true), 8, "50");
        logSet(exercise(logged, 99, true), 10, "20");
        history(ticked, logged);
        when(exercises.summaries(any())).thenReturn(Map.of(73,
                new ExerciseSummary(73, "Bench press", null, List.of(), List.of(), List.of())));

        TrainingStatistics result = statistics.of(5L);

        assertEquals(List.of(new WorkoutStat(monday, false, 0), new WorkoutStat(monday.plusDays(1), true, 600)),
                result.workouts());
        assertEquals(List.of("Bench press", "Cvik už není v katalogu"),
                result.exercises().stream().map(ExerciseStat::name).toList());
    }

    private void history(WorkoutSession... records) {
        when(sessions.findAllByUserIdOrderByDoneOn(5L)).thenReturn(List.of(records));
    }

    private static WorkoutSession workout(LocalDate date) {
        WorkoutSession session = new WorkoutSession();
        session.setUserId(5L);
        session.setDoneOn(date);
        session.setTitle("Trénink");
        return session;
    }

    private static SessionExercise exercise(WorkoutSession session, int exerciseId, boolean done) {
        SessionExercise item = new SessionExercise();
        item.setSession(session);
        item.setExerciseId(exerciseId);
        item.setDoneAt(done ? Instant.now() : null);
        session.getExercises().add(item);
        return item;
    }

    private static void logSet(SessionExercise exercise, int reps, String weightKg) {
        SessionSet set = new SessionSet();
        set.setExercise(exercise);
        set.setSetNumber(exercise.getLoggedSets().size() + 1);
        set.setReps(reps);
        set.setWeightKg(weightKg == null ? null : new BigDecimal(weightKg));
        exercise.getLoggedSets().add(set);
    }
}
