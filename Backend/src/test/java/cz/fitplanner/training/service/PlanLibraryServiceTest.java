package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.dto.TrainingDtos.LibraryResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSummary;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class PlanLibraryServiceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final PlanMapper mapper = new PlanMapper(exercises, new TemplateCatalog(), new WorkoutLock(sessions));
    private final PlanLibraryService library = new PlanLibraryService(plans, sessions, mapper);

    @Test
    void listsSavedPlansTheLatestFollowedOnesAndPastWeeks() {
        TrainingPlan saved = savedPlan(1L);
        saved.setName("Síla");
        day(saved, 11L, 2, 3, "Středa");
        day(saved, 12L, 1, 1, "Pondělí");
        when(plans.findAllByUserIdAndSavedAtIsNotNullAndDeletedAtIsNullOrderByCreatedAtDescIdDesc(5L)).thenReturn(List.of(saved));
        List<TrainingPlan> followed = new ArrayList<>();
        for (long id = 10; id < 22; id++) {
            TrainingPlan plan = plan(id, PlanStatus.ARCHIVED);
            plan.setGoal(Goal.MUSCLE_GAIN);
            plan.setLevel(ExperienceLevel.INTERMEDIATE);
            plan.setDaysPerWeek(4);
            plan.setSetup("GYM");
            followed.add(plan);
        }
        when(plans.findUsed(5L, PlanStatus.ARCHIVED)).thenReturn(followed);
        when(sessions.countForPlan(10L)).thenReturn(3L);
        when(sessions.findAllByUserIdAndDoneOnGreaterThanEqualOrderByDoneOnDesc(eq(5L), any())).thenReturn(List.of(
                record(MONDAY.plusDays(4), "Ramena"), record(MONDAY.plusDays(1), "Záda"),
                record(MONDAY, "Hrudník"), record(MONDAY.minusDays(6), "Záda")));

        LibraryResponse response = library.library(5L);

        assertEquals(1, response.saved().size());
        PlanSummary first = response.saved().getFirst();
        assertEquals("Síla", first.name());
        assertEquals(List.of("Pondělí", "Středa"), first.workoutTitles());
        assertEquals(PlanLibraryService.LISTED, response.finished().size());
        assertEquals(10L, response.finished().getFirst().id());
        assertEquals(3, response.finished().getFirst().workoutsDone());
        assertEquals("Posilovna", response.finished().getFirst().setupTitle());
        assertEquals(Goal.MUSCLE_GAIN, response.finished().getFirst().goal());
        assertEquals(2, response.weeks().size());
        assertEquals(MONDAY, response.weeks().getFirst().weekStart(), "the latest week first");
        assertEquals(3, response.weeks().getFirst().workouts());
        assertEquals(List.of("Hrudník", "Záda", "Ramena"), response.weeks().getFirst().titles());
        assertEquals(MONDAY.minusWeeks(1), response.weeks().get(1).weekStart());
    }

    @Test
    void savesACopyOfTheCurrentPlanUnderTheGivenOrADefaultName() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        current.setCreatedAt(Instant.parse("2026-01-05T12:00:00Z"));
        exercise(day(current, 11L, 1, 1, "Pondělí"), 100L, 0);
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE)).thenReturn(Optional.of(current));
        when(plans.save(any())).thenAnswer(inv -> {
            TrainingPlan saved = inv.getArgument(0);
            saved.setId(50L);
            return saved;
        });

        PlanSummary named = library.save(5L, "  Moje síla ");
        PlanSummary unnamed = library.save(5L, " ");

        assertEquals("Moje síla", named.name());
        assertEquals("Plán z 5. 1. 2026", unnamed.name());
        assertEquals(List.of("Pondělí"), named.workoutTitles());
        assertEquals(PlanStatus.ACTIVE, current.getStatus(), "the plan itself carries on");
        assertEquals(1L, current.getId());
        ArgumentCaptor<TrainingPlan> stored = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans, times(2)).save(stored.capture());
        TrainingPlan copy = stored.getAllValues().getFirst();
        assertEquals(PlanStatus.ARCHIVED, copy.getStatus(), "a saved copy is never current");
        assertNotNull(copy.getSavedAt());
        assertNull(copy.getEndedAt());
        assertNull(copy.getDeletedAt());
    }

    @Test
    void savingWithoutAPlanIsNotFound() {
        ApiException ex = assertThrows(ApiException.class, () -> library.save(6L, "X"));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals(TrainingPlanService.NO_PLAN, ex.getMessage());
    }

    @Test
    void aCopyLeavesRemovedWorkoutsAndExercisesBehind() {
        TrainingPlan source = plan(1L, PlanStatus.ARCHIVED);
        source.setSource(PlanSource.GENERATED);
        source.setGoal(Goal.FITNESS);
        source.setLevel(ExperienceLevel.BEGINNER);
        source.setDaysPerWeek(3);
        source.setWorkoutMinutes(45);
        source.setSetup("DUMBBELLS");
        PlanDay kept = day(source, 11L, 1, 2, "Úterý");
        kept.setFocus("Síla");
        kept.setEstimatedMinutes(41);
        exercise(kept, 100L, 0);
        PlanExercise removed = exercise(kept, 101L, 1);
        removed.setDeletedAt(Instant.now());
        PlanDay deleted = day(source, 12L, 2, 4, "Čtvrtek");
        deleted.setDeletedAt(Instant.now());

        TrainingPlan copy = PlanLibraryService.copy(source, PlanStatus.ARCHIVED, "Kopie");

        assertEquals(PlanStatus.ARCHIVED, copy.getStatus());
        assertEquals("Kopie", copy.getName());
        assertEquals(5L, copy.getUserId());
        assertNull(copy.getId());
        assertEquals(Goal.FITNESS, copy.getGoal());
        assertEquals(45, copy.getWorkoutMinutes());
        assertEquals("DUMBBELLS", copy.getSetup());
        assertEquals(1, copy.getDays().size());
        PlanDay day = copy.getDays().getFirst();
        assertNotSame(kept, day);
        assertEquals(copy, day.getPlan());
        assertNull(day.getId());
        assertEquals("Úterý", day.getName());
        assertEquals(2, day.getWeekday());
        assertEquals("Síla", day.getFocus());
        assertEquals(41, day.getEstimatedMinutes());
        assertEquals(1, day.getExercises().size());
        PlanExercise exercise = day.getExercises().getFirst();
        assertEquals(day, exercise.getDay());
        assertNull(exercise.getId());
        assertEquals(73, exercise.getExerciseId());
        assertEquals(ExerciseRole.ACCESSORY, exercise.getRole());
        assertEquals(3, exercise.getSets());
        assertEquals(PlanStatus.ARCHIVED, source.getStatus(), "the original is untouched");
        assertEquals(2, kept.getExercises().size());
    }

    @Test
    void removingOnlyWorksOnSavedOrFollowedPlansAndHidesThemForGood() {
        TrainingPlan saved = savedPlan(1L);
        TrainingPlan followed = plan(2L, PlanStatus.ARCHIVED);
        TrainingPlan current = plan(3L, PlanStatus.ACTIVE);
        TrainingPlan deleted = deletedPlan(4L);
        for (TrainingPlan plan : List.of(saved, followed, current, deleted)) {
            when(plans.findByIdAndUserId(plan.getId(), 5L)).thenReturn(Optional.of(plan));
        }

        library.remove(5L, 1L);
        library.remove(5L, 2L);

        assertNotNull(saved.getDeletedAt());
        assertNotNull(followed.getDeletedAt());
        for (long id : new long[] {3L, 4L, 99L}) {
            assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> library.remove(5L, id)).getStatus());
        }
        assertEquals(PlanStatus.ACTIVE, current.getStatus());
    }

    @Test
    void aCopyOfAPlanOnlyComesFromSavedOrFollowedOnes() {
        TrainingPlan saved = savedPlan(1L);
        saved.setName("Síla");
        exercise(day(saved, 11L, 1, 1, "Pondělí"), 100L, 0);
        TrainingPlan followed = plan(2L, PlanStatus.ARCHIVED);
        TrainingPlan current = plan(3L, PlanStatus.ACTIVE);
        TrainingPlan deleted = deletedPlan(4L);
        for (TrainingPlan plan : List.of(saved, followed, current, deleted)) {
            when(plans.findByIdAndUserId(plan.getId(), 5L)).thenReturn(Optional.of(plan));
        }

        TrainingPlan copy = library.copyOf(5L, 1L);

        assertEquals(PlanStatus.ACTIVE, copy.getStatus());
        assertNull(copy.getName(), "the new current plan is not a saved one");
        assertEquals(1, copy.getDays().getFirst().getExercises().size());
        assertEquals(PlanStatus.ACTIVE, library.copyOf(5L, 2L).getStatus(), "a followed plan can be copied too");
        for (long id : new long[] {3L, 4L, 99L}) {
            assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> library.copyOf(5L, id)).getStatus());
        }
    }

    @Test
    void aWeekBecomesAManualPlanWithOneWorkoutPerRecordedDay() {
        WorkoutSession monday = record(MONDAY, "Hrudník");
        monday.getExercises().add(logged(monday, 100L, 0, true));
        monday.getExercises().add(logged(monday, 101L, 1, false));
        WorkoutSession wednesday = record(MONDAY.plusDays(2), "Nohy");
        wednesday.getExercises().add(logged(wednesday, 102L, 0, true));
        when(sessions.findAllByUserIdAndDoneOnBetween(5L, MONDAY, MONDAY.plusDays(6)))
                .thenReturn(List.of(wednesday, monday));

        TrainingPlan plan = library.fromWeek(5L, MONDAY.plusDays(3));

        assertEquals(PlanSource.MANUAL, plan.getSource());
        assertEquals(5L, plan.getUserId());
        assertNull(plan.getGoal());
        assertEquals(List.of("Hrudník", "Nohy"), plan.getDays().stream().map(PlanDay::getName).toList());
        assertEquals(List.of(1, 3), plan.getDays().stream().map(PlanDay::getWeekday).toList());
        assertEquals(List.of(1, 2), plan.getDays().stream().map(PlanDay::getDayIndex).toList());
        PlanDay first = plan.getDays().getFirst();
        assertEquals(2, first.getExercises().size(), "every exercise of the record, ticked or not");
        assertEquals(List.of(0, 1), first.getExercises().stream().map(PlanExercise::getSortOrder).toList());
        PlanExercise exercise = first.getExercises().getFirst();
        assertEquals(first, exercise.getDay());
        assertEquals(73, exercise.getExerciseId());
        assertEquals(3, exercise.getSets());
        assertEquals(8, exercise.getRepsMin());
        assertEquals(12, exercise.getRepsMax());
        assertEquals(60, exercise.getRestSeconds());
        assertTrue(first.getEstimatedMinutes() > 0);
    }

    @Test
    void aWeekWithoutRecordsIsNotFound() {
        when(sessions.findAllByUserIdAndDoneOnBetween(anyLong(), any(), any())).thenReturn(List.of());

        ApiException ex = assertThrows(ApiException.class, () -> library.fromWeek(5L, MONDAY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    /** A copy the user saved for later: archived, with a save date. */
    private static TrainingPlan savedPlan(long id) {
        TrainingPlan plan = plan(id, PlanStatus.ARCHIVED);
        plan.setSavedAt(Instant.now());
        return plan;
    }

    private static TrainingPlan deletedPlan(long id) {
        TrainingPlan plan = plan(id, PlanStatus.ARCHIVED);
        plan.setDeletedAt(Instant.now());
        return plan;
    }

    private static TrainingPlan plan(long id, PlanStatus status) {
        TrainingPlan plan = new TrainingPlan();
        plan.setId(id);
        plan.setUserId(5L);
        plan.setStatus(status);
        return plan;
    }

    private static PlanDay day(TrainingPlan plan, long id, int index, int weekday, String name) {
        PlanDay day = new PlanDay();
        day.setId(id);
        day.setPlan(plan);
        day.setDayIndex(index);
        day.setWeekday(weekday);
        day.setName(name);
        plan.getDays().add(day);
        return day;
    }

    private static PlanExercise exercise(PlanDay day, long id, int order) {
        PlanExercise item = new PlanExercise();
        item.setId(id);
        item.setDay(day);
        item.setSortOrder(order);
        item.setExerciseId(73);
        item.setRole(ExerciseRole.ACCESSORY);
        item.setSets(3);
        item.setRepsMin(8);
        item.setRepsMax(12);
        item.setRestSeconds(60);
        day.getExercises().add(item);
        return item;
    }

    private static WorkoutSession record(LocalDate date, String title) {
        WorkoutSession record = new WorkoutSession();
        record.setUserId(5L);
        record.setDoneOn(date);
        record.setTitle(title);
        return record;
    }

    private static SessionExercise logged(WorkoutSession record, long planExerciseId, int order, boolean done) {
        SessionExercise item = new SessionExercise();
        item.setSession(record);
        item.setPlanExerciseId(planExerciseId);
        item.setSortOrder(order);
        item.setExerciseId(73);
        item.setRole(ExerciseRole.ACCESSORY);
        item.setSets(3);
        item.setRepsMin(8);
        item.setRepsMax(12);
        item.setRestSeconds(60);
        item.setDoneAt(done ? Instant.now() : null);
        return item;
    }
}
