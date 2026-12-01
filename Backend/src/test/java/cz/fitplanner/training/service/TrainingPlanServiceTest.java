package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.CreatePlanRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSettings;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseCompletion;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.ExerciseCompletionRepository;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class TrainingPlanServiceTest {

    private static final PlanSettings GYM_SETTINGS =
            new PlanSettings(Goal.MUSCLE_GAIN, ExperienceLevel.INTERMEDIATE, 4, 60, Set.of(), true);

    private final ProfileService profiles = mock(ProfileService.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TemplateCatalog templates = new TemplateCatalog();
    private final ExerciseCompletionRepository completions = mock(ExerciseCompletionRepository.class);
    private final WorkoutLock lock = new WorkoutLock(completions);
    private final TrainingPlanService service = new TrainingPlanService(profiles, exercises, templates,
            new PlanGenerator(templates), plans, new PlanMapper(exercises, templates, lock), lock);

    @Test
    void createsGeneratedPlanFromTheSentSettingsAndKeepsTheReplacedOneStored() {
        when(exercises.summaries(any())).thenReturn(catalog());
        TrainingPlan old = plan(1L, PlanStatus.ACTIVE);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(old));
        savingAssignsIds(9L);

        PlanResponse response = service.create(5L, new CreatePlanRequest(false, GYM_SETTINGS));

        assertEquals(PlanStatus.ARCHIVED, old.getStatus());
        verify(plans, never()).delete(any());
        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(saved.capture());
        TrainingPlan plan = saved.getValue();
        assertEquals(PlanStatus.ACTIVE, plan.getStatus());
        assertEquals(PlanSource.GENERATED, plan.getSource());
        assertEquals(5L, plan.getUserId());
        assertEquals(ExperienceLevel.INTERMEDIATE, plan.getLevel());
        assertEquals(Goal.MUSCLE_GAIN, plan.getGoal());
        assertEquals(4, plan.getDaysPerWeek());
        assertEquals(60, plan.getWorkoutMinutes());
        assertEquals("GYM", plan.getSetup());
        assertEquals(4, plan.getDays().size());
        PlanDay firstDay = plan.getDays().getFirst();
        assertEquals(plan, firstDay.getPlan());
        assertEquals(DayType.CHEST_TRICEPS, firstDay.getDayType());
        assertEquals("Hrudník & triceps", firstDay.getName());
        PlanExercise first = firstDay.getExercises().getFirst();
        assertEquals(73, first.getExerciseId());
        assertEquals(ExerciseRole.MAIN, first.getRole());
        assertEquals(firstDay, first.getDay());

        assertEquals(9L, response.id());
        assertEquals(PlanSource.GENERATED, response.source());
        assertEquals("Posilovna", response.setupTitle());
        DayResponse day = response.days().getFirst();
        assertEquals("Hrudník & triceps", day.title());
        assertEquals("Cvik 73", day.exercises().getFirst().name());
        assertEquals(List.of("Prsní svaly"), day.exercises().getFirst().muscles());
        verify(profiles, never()).get(anyLong());
    }

    @Test
    void usesTheProfileWhenNoSettingsAreSent() {
        when(profiles.get(5L)).thenReturn(profile(new Goals(Goal.FITNESS, ExperienceLevel.BEGINNER, 3, null, 45,
                Set.of(3), false)));
        when(exercises.summaries(any())).thenReturn(catalog());
        savingAssignsIds(9L);

        PlanResponse response = service.create(5L, new CreatePlanRequest(false, null));

        assertEquals("DUMBBELLS", response.setup());
        assertEquals(3, response.daysPerWeek());
        assertEquals(ExperienceLevel.BEGINNER, response.level());
    }

    @Test
    void incompleteProfileIsRejectedAndTheCurrentPlanStays() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(current));
        when(profiles.get(5L)).thenReturn(profile(new Goals(null, null, null, null, null, Set.of(), false)));

        ApiException ex = assertThrows(ApiException.class, () -> service.create(5L, new CreatePlanRequest(false, null)));

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, ex.getStatus());
        assertEquals("Pro vytvoření plánu doplňte: hlavní cíl, tréninkovou úroveň, počet tréninků týdně, délku tréninku, "
                + "vybavení.", ex.getMessage());
        assertEquals(PlanStatus.ACTIVE, current.getStatus());
        verify(plans, never()).save(any());
    }

    @Test
    void settingsWithoutGymOrEquipmentAreRejected() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(current));
        PlanSettings none = new PlanSettings(Goal.FITNESS, ExperienceLevel.BEGINNER, 3, 45, Set.of(), false);

        ApiException ex = assertThrows(ApiException.class, () -> service.create(5L, new CreatePlanRequest(false, none)));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Vyberte alespoň jedno vybavení.", ex.getMessage());
        assertEquals(PlanStatus.ACTIVE, current.getStatus());
    }

    @Test
    void emptyExerciseCatalogMeansTryLaterAndTheCurrentPlanStays() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(current));
        when(exercises.summaries(any())).thenReturn(Map.of());

        ApiException ex = assertThrows(ApiException.class, () -> service.create(5L, new CreatePlanRequest(false, GYM_SETTINGS)));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals(PlanStatus.ACTIVE, current.getStatus());
        verify(plans, never()).save(any());
    }

    @Test
    void createsAnEmptyManualPlanWithoutSettings() {
        savingAssignsIds(4L);

        PlanResponse response = service.create(5L, new CreatePlanRequest(true, null));

        assertEquals(PlanSource.MANUAL, response.source());
        assertTrue(response.days().isEmpty());
        assertNull(response.level());
        assertNull(response.daysPerWeek());
        assertNull(response.setup());
        assertNull(response.setupTitle());
        verify(profiles, never()).get(anyLong());
    }

    @Test
    void currentPlanIsNotFoundWhenThereIsNone() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () -> service.current(5L));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals(TrainingPlanService.NO_PLAN, ex.getMessage());
    }

    @Test
    void olderPlansWithoutSourceOrDayNamesStillShowAndMissingExercisesGetAPlaceholder() {
        TrainingPlan plan = plan(3L, PlanStatus.ACTIVE);
        PlanDay day = day(plan, 10L, 1, 1, null);
        day.setDayType(DayType.CARDIO);
        PlanExercise gone = exercise(day, 100L, 0);
        gone.setExerciseId(999_999);
        gone.setRole(ExerciseRole.CARDIO);
        gone.setDurationSeconds(600);
        plan.setSetup("RETIRED");
        current(plan);
        when(exercises.summaries(any())).thenReturn(Map.of());

        PlanResponse response = service.current(5L);

        assertEquals(PlanSource.GENERATED, response.source());
        assertEquals("RETIRED", response.setupTitle());
        assertEquals("Kardio", response.days().getFirst().title());
        assertEquals(PlanMapper.MISSING_EXERCISE, response.days().getFirst().exercises().getFirst().name());
        assertTrue(response.days().getFirst().exercises().getFirst().muscles().isEmpty());
    }

    @Test
    void workoutsComeSortedByWeekdayThenCreation() {
        TrainingPlan plan = plan(3L, PlanStatus.ACTIVE);
        day(plan, 11L, 1, 3, "A");
        day(plan, 12L, 2, 1, "B");
        day(plan, 13L, 3, 3, "C");
        day(plan, 14L, 4, 1, "D");
        current(plan);

        PlanResponse response = service.current(5L);

        assertEquals(List.of("B", "D", "A", "C"), response.days().stream().map(DayResponse::title).toList());
    }

    @Test
    void deletedWorkoutsAndExercisesAreNotShown() {
        TrainingPlan plan = plan(3L, PlanStatus.ACTIVE);
        PlanDay shown = day(plan, 11L, 1, 1, "Zůstane");
        exercise(shown, 100L, 0);
        PlanExercise removed = exercise(shown, 101L, 1);
        removed.setDeletedAt(Instant.now());
        PlanDay deleted = day(plan, 12L, 2, 2, "Smazaný");
        deleted.setDeletedAt(Instant.now());
        current(plan);

        PlanResponse response = service.current(5L);

        assertEquals(List.of("Zůstane"), response.days().stream().map(DayResponse::title).toList());
        assertEquals(List.of(100L), response.days().getFirst().exercises().stream().map(e -> e.id()).toList());
    }

    @Test
    void deletingThePlanOnlyHidesIt() {
        TrainingPlan plan = plan(2L, PlanStatus.ACTIVE);
        day(plan, 11L, 1, 1, "Trénink");
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(plan));

        service.delete(5L);

        assertEquals(PlanStatus.ARCHIVED, plan.getStatus());
        assertEquals(1, plan.getDays().size());
        verify(plans, never()).delete(any());
        verify(plans, never()).deleteAll(any());
    }

    @Test
    void deletingWithoutAPlanIsNotFound() {
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of());

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.delete(5L)).getStatus());
    }

    @Test
    void aWorkoutLockedByTicksKeepsThePlanFromBeingReplacedOrDeleted() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        exercise(day(current, 11L, 1, 2, "Úterý"), 100L, 0);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(current));
        ticked(100L);

        ApiException replace = assertThrows(ApiException.class, () -> service.create(5L, new CreatePlanRequest(true, null)));
        ApiException delete = assertThrows(ApiException.class, () -> service.delete(5L));

        assertEquals(HttpStatus.CONFLICT, replace.getStatus());
        assertEquals(WorkoutLock.PLAN_LOCKED, replace.getMessage());
        assertEquals(HttpStatus.CONFLICT, delete.getStatus());
        assertEquals(WorkoutLock.PLAN_LOCKED, delete.getMessage());
        assertEquals(PlanStatus.ACTIVE, current.getStatus());
        verify(plans, never()).save(any());

        ticked();
        service.delete(5L);
        assertEquals(PlanStatus.ARCHIVED, current.getStatus(), "free again once the ticks are taken back");
    }

    @Test
    void theCurrentPlanShowsWhichWorkoutsAreLocked() {
        TrainingPlan plan = plan(3L, PlanStatus.ACTIVE);
        exercise(day(plan, 11L, 1, 1, "Pondělí"), 100L, 0);
        exercise(day(plan, 12L, 2, 3, "Středa"), 200L, 0);
        current(plan);
        ticked(200L, 999L);

        PlanResponse response = service.current(5L);

        assertEquals(List.of(false, true), response.days().stream().map(DayResponse::locked).toList());
    }

    /** The user has these plan exercises ticked off this week. */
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

    private void current(TrainingPlan plan) {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenReturn(Optional.of(plan));
    }

    /** Like the database: the plan gets the id, its workouts and exercises get ids too. */
    private void savingAssignsIds(long id) {
        when(plans.save(any())).thenAnswer(inv -> {
            TrainingPlan p = inv.getArgument(0);
            p.setId(id);
            long next = 100;
            for (PlanDay d : p.getDays()) {
                d.setId(next++);
                for (PlanExercise e : d.getExercises()) {
                    e.setId(next++);
                }
            }
            return p;
        });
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
        day.getExercises().add(item);
        return item;
    }

    private static ProfileResponse profile(Goals goals) {
        return new ProfileResponse(null, goals, null);
    }

    /** Every template exercise exists, named "Cvik <id>", chest for all. */
    private Map<Integer, ExerciseSummary> catalog() {
        Map<Integer, ExerciseSummary> result = new HashMap<>();
        for (int id : templates.exerciseIds()) {
            result.put(id, new ExerciseSummary(id, "Cvik " + id, null, List.of(new Named(4, "Prsní svaly")), List.of(),
                    List.of()));
        }
        return result;
    }
}
