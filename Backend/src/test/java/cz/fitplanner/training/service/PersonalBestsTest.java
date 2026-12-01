package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.training.dto.TrainingDtos.BestType;
import cz.fitplanner.training.dto.TrainingDtos.PersonalBest;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.SessionSetRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PersonalBestsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

    private final SessionSetRepository sets = mock(SessionSetRepository.class);
    private final PersonalBests bests = new PersonalBests(sets);

    @Test
    void theFirstTimeAnExerciseIsLoggedIsOnlyTheBaseline() {
        WorkoutSession record = record(exercise(73, set(8, "60")));

        assertTrue(bests.of(record).isEmpty());
    }

    @Test
    void aHeavierSetIsARecordInWeightAndInEstimatedOneRepMax() {
        before(73, "60.00", 80.0, null);

        Map<Integer, List<PersonalBest>> found = bests.of(record(exercise(73, set(8, "65"), set(6, "50"))));

        assertEquals(List.of(new PersonalBest(BestType.WEIGHT, 65.0, 60.0),
                new PersonalBest(BestType.ONE_REP_MAX, 82.3, 80.0)), found.get(73));
    }

    @Test
    void anEqualOrLighterSetIsNotARecord() {
        before(73, "60.00", 76.0, null);

        assertTrue(bests.of(record(exercise(73, set(8, "60"), set(5, "55")))).isEmpty());
    }

    @Test
    void aSetWithMoreRepsAtTheSameWeightBeatsTheOneRepMaxButNotTheWeight() {
        before(73, "60.00", 76.0, null);

        Map<Integer, List<PersonalBest>> found = bests.of(record(exercise(73, set(10, "60"))));

        assertEquals(List.of(new PersonalBest(BestType.ONE_REP_MAX, 80.0, 76.0)), found.get(73));
    }

    @Test
    void setsWithBodyWeightOnlyCompeteInReps() {
        before(73, null, null, 10);

        Map<Integer, List<PersonalBest>> found = bests.of(record(exercise(73, set(12, null), set(9, null))));

        assertEquals(List.of(new PersonalBest(BestType.REPS, 12.0, 10.0)), found.get(73));
    }

    @Test
    void aKindOfSetThatWasNeverLoggedBeforeHasNothingToBeat() {
        before(73, null, null, 10);

        assertTrue(bests.of(record(exercise(73, set(8, "40")))).isEmpty());
    }

    @Test
    void onlyExercisesWithLoggedSetsAreLookedUp() {
        WorkoutSession record = record(exercise(73, set(8, "60")), exercise(81));

        bests.of(record);

        ArgumentCaptor<java.util.Collection<Integer>> ids = ArgumentCaptor.captor();
        verify(sets).bestsBefore(eq(5L), eq(DAY), ids.capture());
        assertEquals(Set.of(73), Set.copyOf(ids.getValue()));
    }

    @Test
    void aWorkoutWithoutLoggedSetsAsksNothing() {
        assertTrue(bests.of(record(exercise(73))).isEmpty());

        verify(sets, never()).bestsBefore(any(), any(), any());
    }

    /** What the user did in the exercise before the day: heaviest weight, best estimated one-rep max, body weight reps. */
    private void before(int exerciseId, String weight, Double oneRepMax, Integer reps) {
        List<Object[]> rows = List.<Object[]>of(new Object[] {exerciseId, weight == null ? null : new BigDecimal(weight), oneRepMax, reps});
        when(sets.bestsBefore(eq(5L), eq(DAY), any())).thenReturn(rows);
    }

    private static WorkoutSession record(SessionExercise... exercises) {
        WorkoutSession record = new WorkoutSession();
        record.setUserId(5L);
        record.setDoneOn(DAY);
        for (SessionExercise exercise : exercises) {
            exercise.setSession(record);
            record.getExercises().add(exercise);
        }
        return record;
    }

    private static SessionExercise exercise(int exerciseId, SessionSet... logged) {
        SessionExercise exercise = new SessionExercise();
        exercise.setExerciseId(exerciseId);
        for (SessionSet set : logged) {
            set.setExercise(exercise);
            set.setSetNumber(exercise.getLoggedSets().size() + 1);
            exercise.getLoggedSets().add(set);
        }
        return exercise;
    }

    private static SessionSet set(int reps, String weight) {
        SessionSet set = new SessionSet();
        set.setReps(reps);
        set.setWeightKg(weight == null ? null : new BigDecimal(weight));
        return set;
    }
}
