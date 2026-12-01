package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.entity.ExerciseCompletion;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.ExerciseCompletionRepository;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TrainingProgressServiceTest {

    /** Monday of a past week, so no date used here is in the future. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ExerciseCompletionRepository completions = mock(ExerciseCompletionRepository.class);
    private final TrainingProgressService service = new TrainingProgressService(plans, completions);
    private final List<ExerciseCompletion> stored = new ArrayList<>();
    private final TrainingPlan plan = new TrainingPlan();

    TrainingProgressServiceTest() {
        plan.setId(1L);
        plan.setUserId(5L);
        plan.setStatus(PlanStatus.ACTIVE);
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenReturn(Optional.of(plan));
        when(completions.findAllByUserIdAndDoneOnBetween(anyLong(), any(), any())).thenAnswer(inv -> {
            LocalDate from = inv.getArgument(1);
            LocalDate to = inv.getArgument(2);
            return stored.stream().filter(c -> c.getUserId().equals(inv.getArgument(0))
                    && !c.getDoneOn().isBefore(from) && !c.getDoneOn().isAfter(to)).toList();
        });
        when(completions.findByPlanExerciseIdAndDoneOn(anyLong(), any())).thenAnswer(inv -> stored.stream()
                .filter(c -> c.getPlanExerciseId().equals(inv.getArgument(0)) && c.getDoneOn().equals(inv.getArgument(1)))
                .findFirst());
        when(completions.save(any())).thenAnswer(inv -> {
            stored.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        org.mockito.Mockito.doAnswer(inv -> stored.remove((ExerciseCompletion) inv.getArgument(0)))
                .when(completions).delete(any());
    }

    @Test
    void tickingAndUntickingAnExerciseIsIdempotent() {
        workout(10L, 1, 100L, 101L);
        LocalDate monday = MONDAY;

        assertEquals(List.of(100L), service.mark(5L, monday, 100L, true).doneItemIds());
        assertEquals(List.of(100L), service.mark(5L, monday, 100L, true).doneItemIds());
        assertEquals(1, stored.size());
        assertEquals(List.of(100L, 101L), service.mark(5L, monday, 101L, true).doneItemIds());
        assertEquals(List.of(101L), service.mark(5L, monday, 100L, false).doneItemIds());
        assertEquals(List.of(101L), service.mark(5L, monday, 100L, false).doneItemIds());
        assertEquals(5L, stored.getFirst().getUserId());
        assertEquals(monday, stored.getFirst().getDoneOn());
    }

    @Test
    void weekCountsWorkoutsThatAreFullyTickedOnTheirOwnDay() {
        workout(10L, 1, 100L, 101L);
        workout(11L, 3, 102L);
        workout(12L, 5, 103L, 104L);
        workout(13L, 6);

        service.mark(5L, MONDAY, 100L, true);
        service.mark(5L, MONDAY, 101L, true);
        service.mark(5L, MONDAY.plusDays(4), 103L, true);

        ProgressResponse wednesday = service.progress(5L, MONDAY.plusDays(2));
        assertEquals(3, wednesday.weekPlanned(), "a workout without exercises is not planned");
        assertEquals(1, wednesday.weekCompleted());
        assertTrue(wednesday.doneItemIds().isEmpty());

        ProgressResponse friday = service.progress(5L, MONDAY.plusDays(4));
        assertEquals(List.of(103L), friday.doneItemIds());
        assertEquals(1, friday.weekCompleted());

        service.mark(5L, MONDAY.plusDays(2), 102L, true);
        service.mark(5L, MONDAY.plusDays(4), 104L, true);
        ProgressResponse sunday = service.progress(5L, MONDAY.plusDays(6));
        assertEquals(3, sunday.weekCompleted());
        assertEquals(MONDAY.plusDays(6), sunday.date());
    }

    @Test
    void anotherWeeksTicksDoNotCount() {
        workout(10L, 1, 100L);
        service.mark(5L, MONDAY, 100L, true);

        ProgressResponse nextWeek = service.progress(5L, MONDAY.plusDays(7));

        assertEquals(1, nextWeek.weekPlanned());
        assertEquals(0, nextWeek.weekCompleted());
        assertTrue(nextWeek.doneItemIds().isEmpty());
    }

    @Test
    void deletedWorkoutsAndExercisesAreIgnored() {
        workout(10L, 1, 100L, 101L);
        plan.getDays().getFirst().getExercises().get(1).setDeletedAt(Instant.now());
        PlanDay deleted = workout(11L, 2, 102L);
        deleted.setDeletedAt(Instant.now());

        service.mark(5L, MONDAY, 100L, true);

        ProgressResponse progress = service.progress(5L, MONDAY);
        assertEquals(1, progress.weekPlanned());
        assertEquals(1, progress.weekCompleted(), "the removed exercise is not required");
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.mark(5L, MONDAY, 101L, true)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class,
                () -> service.mark(5L, MONDAY.plusDays(1), 102L, true)).getStatus());
    }

    @Test
    void exerciseOnlyCountsOnItsOwnWeekday() {
        workout(10L, 1, 100L);

        ApiException ex = assertThrows(ApiException.class, () -> service.mark(5L, MONDAY.plusDays(1), 100L, true));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Tento cvik patří do jiného dne.", ex.getMessage());
        assertTrue(stored.isEmpty());
    }

    @Test
    void futureDaysCannotBeTicked() {
        LocalDate farAway = LocalDate.now().plusDays(10);
        workout(10L, farAway.getDayOfWeek().getValue(), 100L);

        ApiException ex = assertThrows(ApiException.class, () -> service.mark(5L, farAway, 100L, true));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(stored.isEmpty());
    }

    @Test
    void withoutAPlanProgressIsEmptyAndTickingIsNotFound() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(6L, PlanStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ProgressResponse progress = service.progress(6L, MONDAY);

        assertEquals(0, progress.weekPlanned());
        assertEquals(0, progress.weekCompleted());
        assertTrue(progress.doneItemIds().isEmpty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.mark(6L, MONDAY, 100L, true)).getStatus());
    }

    private PlanDay workout(long id, int weekday, long... exerciseIds) {
        PlanDay day = new PlanDay();
        day.setId(id);
        day.setPlan(plan);
        day.setDayIndex((int) id);
        day.setWeekday(weekday);
        int order = 0;
        for (long exerciseId : exerciseIds) {
            PlanExercise item = new PlanExercise();
            item.setId(exerciseId);
            item.setDay(day);
            item.setSortOrder(order++);
            day.getExercises().add(item);
        }
        plan.getDays().add(day);
        return day;
    }
}
