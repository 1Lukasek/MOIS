package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.entity.ExerciseCompletion;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.ExerciseCompletionRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class WorkoutLockTest {

    private final ExerciseCompletionRepository completions = mock(ExerciseCompletionRepository.class);
    private final WorkoutLock lock = new WorkoutLock(completions);

    @Test
    void asksForTheTicksOfThisWeekFromMondayToSunday() {
        lock.tickedThisWeek(5L);

        ArgumentCaptor<LocalDate> from = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> to = ArgumentCaptor.forClass(LocalDate.class);
        verify(completions).findAllByUserIdAndDoneOnBetween(eq(5L), from.capture(), to.capture());
        assertEquals(DayOfWeek.MONDAY, from.getValue().getDayOfWeek());
        assertEquals(from.getValue().plusDays(6), to.getValue());
        LocalDate today = LocalDate.now();
        assertFalse(today.isBefore(from.getValue()));
        assertFalse(today.isAfter(to.getValue()));
    }

    @Test
    void aWorkoutIsLockedByATickedExerciseItStillHas() {
        PlanDay day = day(1L, item(10L), item(11L));

        assertFalse(WorkoutLock.isLocked(day, Set.of()));
        assertFalse(WorkoutLock.isLocked(day, Set.of(99L)));
        assertTrue(WorkoutLock.isLocked(day, Set.of(11L)));
    }

    @Test
    void aRemovedExerciseDoesNotLock() {
        PlanExercise removed = item(11L);
        removed.setDeletedAt(Instant.now());

        assertFalse(WorkoutLock.isLocked(day(1L, item(10L), removed), Set.of(11L)));
    }

    @Test
    void aLockedWorkoutIsRefusedWithConflict() {
        PlanDay day = day(1L, item(10L));
        ticked(10L);

        ApiException ex = assertThrows(ApiException.class, () -> lock.requireDayUnlocked(5L, day));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(WorkoutLock.DAY_LOCKED, ex.getMessage());
    }

    @Test
    void nothingTickedMeansNothingIsLocked() {
        PlanDay day = day(1L, item(10L));

        assertDoesNotThrow(() -> lock.requireDayUnlocked(5L, day));
        assertDoesNotThrow(() -> lock.requirePlanUnlocked(5L, List.of(plan(day))));
    }

    @Test
    void oneLockedWorkoutLocksThePlan() {
        TrainingPlan plan = plan(day(1L, item(10L)), day(2L, item(20L)));
        ticked(20L);

        ApiException ex = assertThrows(ApiException.class, () -> lock.requirePlanUnlocked(5L, List.of(plan)));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(WorkoutLock.PLAN_LOCKED, ex.getMessage());
    }

    @Test
    void aDeletedWorkoutDoesNotLockThePlan() {
        PlanDay deleted = day(2L, item(20L));
        deleted.setDeletedAt(Instant.now());
        TrainingPlan plan = plan(day(1L, item(10L)), deleted);
        ticked(20L);

        assertDoesNotThrow(() -> lock.requirePlanUnlocked(5L, List.of(plan)));
    }

    private void ticked(long... itemIds) {
        List<ExerciseCompletion> ticks = Arrays.stream(itemIds).mapToObj(id -> {
            ExerciseCompletion tick = new ExerciseCompletion();
            tick.setUserId(5L);
            tick.setPlanExerciseId(id);
            tick.setDoneOn(LocalDate.now());
            return tick;
        }).toList();
        when(completions.findAllByUserIdAndDoneOnBetween(eq(5L), any(), any())).thenReturn(ticks);
    }

    private static PlanExercise item(long id) {
        PlanExercise item = new PlanExercise();
        item.setId(id);
        return item;
    }

    private static PlanDay day(long id, PlanExercise... items) {
        PlanDay day = new PlanDay();
        day.setId(id);
        for (PlanExercise item : items) {
            item.setDay(day);
            day.getExercises().add(item);
        }
        return day;
    }

    private static TrainingPlan plan(PlanDay... days) {
        TrainingPlan plan = new TrainingPlan();
        plan.setUserId(5L);
        for (PlanDay day : days) {
            day.setPlan(plan);
            plan.getDays().add(day);
        }
        return plan;
    }
}
