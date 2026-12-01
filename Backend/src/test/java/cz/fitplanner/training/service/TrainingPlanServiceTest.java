package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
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
import cz.fitplanner.training.dto.TrainingDtos.PreviousPlan;
import cz.fitplanner.training.entity.DayType;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class TrainingPlanServiceTest {

    private static final PlanSettings GYM_SETTINGS =
            new PlanSettings(Goal.MUSCLE_GAIN, ExperienceLevel.INTERMEDIATE, 4, 60, Set.of(), true);
    /** The lock follows today's weekday, so the lock tests take weekdays relative to it. */
    private static final int TODAY = LocalDate.now().getDayOfWeek().getValue();
    private static final int OTHER = TODAY % 7 + 1;

    private final ProfileService profiles = mock(ProfileService.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TemplateCatalog templates = new TemplateCatalog();
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final WorkoutLock lock = new WorkoutLock(sessions);
    private final PlanMapper mapper = new PlanMapper(exercises, templates, lock);
    private final PlanLibraryService library = new PlanLibraryService(plans, sessions, mapper);
    private final TrainingPlanService service = new TrainingPlanService(profiles, exercises, templates,
            new PlanGenerator(templates), plans, mapper, library);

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
        assertNotNull(plan.getEndedAt());
        assertNotNull(plan.getDeletedAt());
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
    void aStartedWorkoutDoesNotKeepThePlanFromBeingReplacedOrDeleted() {
        TrainingPlan current = plan(1L, PlanStatus.ACTIVE);
        exercise(day(current, 11L, 1, TODAY, "Dnes"), 100L, 0);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(current));
        startedToday();
        savingAssignsIds(9L);

        service.create(5L, new CreatePlanRequest(true, null));
        assertEquals(PlanStatus.ARCHIVED, current.getStatus());

        TrainingPlan another = plan(2L, PlanStatus.ACTIVE);
        exercise(day(another, 12L, 1, TODAY, "Dnes"), 200L, 0);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(another));

        service.delete(5L);
        assertNotNull(another.getDeletedAt());
    }

    @Test
    void todaysWeekdayIsLockedWhateverPlanTheTicksCameFrom() {
        TrainingPlan plan = plan(3L, PlanStatus.ACTIVE);
        exercise(day(plan, 11L, 1, OTHER, "Jiný den"), 100L, 0);
        exercise(day(plan, 12L, 2, TODAY, "Dnes"), 200L, 0);
        current(plan);
        startedToday();

        PlanResponse response = service.current(5L);

        assertEquals(Map.of(11L, false, 12L, true),
                response.days().stream().collect(Collectors.toMap(DayResponse::id, DayResponse::locked)));
    }

    /** An exercise was ticked off today, in a workout of some plan (id 999): a record of today exists. */
    private void startedToday() {
        WorkoutSession session = new WorkoutSession();
        session.setUserId(5L);
        session.setDoneOn(LocalDate.now());
        session.setPlanDayId(999L);
        when(sessions.findByUserIdAndDoneOn(eq(5L), eq(LocalDate.now()))).thenReturn(Optional.of(session));
    }

    @Test
    void replacingThePlanFinishesSavesOrDeletesTheOldOne() {
        TrainingPlan first = plan(1L, PlanStatus.ACTIVE);
        exercise(day(first, 11L, 1, 1, "Pondělí"), 100L, 0);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(first));
        savingAssignsIds(9L);

        service.create(5L, new CreatePlanRequest(true, null));
        assertEquals(PlanStatus.ARCHIVED, first.getStatus(), "finishing is the default");
        assertNotNull(first.getEndedAt());

        TrainingPlan second = plan(2L, PlanStatus.ACTIVE);
        exercise(day(second, 12L, 1, 1, "Pondělí"), 200L, 0);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(second));
        service.create(5L, new CreatePlanRequest(true, null, null, null, PreviousPlan.SAVE, "Moje síla"));
        assertEquals(PlanStatus.ARCHIVED, second.getStatus(), "a saved plan is a copy, the plan itself ends");
        ArgumentCaptor<TrainingPlan> stored = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans, atLeastOnce()).save(stored.capture());
        TrainingPlan copy = stored.getAllValues().stream().filter(p -> p.getSavedAt() != null).findFirst().orElseThrow();
        assertEquals("Moje síla", copy.getName());
        assertEquals(1, copy.getDays().getFirst().getExercises().size());

        TrainingPlan third = plan(3L, PlanStatus.ACTIVE);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(third));
        service.create(5L, new CreatePlanRequest(true, null, null, null, PreviousPlan.DELETE, null));
        assertNotNull(third.getDeletedAt());
        assertNull(first.getDeletedAt());
    }

    @Test
    void theNewPlanCanBeACopyOfASavedPlan() {
        TrainingPlan saved = plan(7L, PlanStatus.ARCHIVED);
        saved.setSavedAt(java.time.Instant.now());
        saved.setName("Moje síla");
        saved.setGoal(Goal.MUSCLE_GAIN);
        saved.setSource(PlanSource.GENERATED);
        exercise(day(saved, 21L, 1, 3, "Středa"), 300L, 0);
        when(plans.findByIdAndUserId(7L, 5L)).thenReturn(Optional.of(saved));
        savingAssignsIds(9L);

        PlanResponse response = service.create(5L, new CreatePlanRequest(false, null, 7L, null, null, null));

        assertNotNull(saved.getSavedAt(), "the saved plan stays saved");
        assertNull(saved.getDeletedAt());
        ArgumentCaptor<TrainingPlan> made = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(made.capture());
        assertEquals(PlanStatus.ACTIVE, made.getValue().getStatus());
        assertEquals(5L, made.getValue().getUserId());
        assertNull(made.getValue().getName());
        assertEquals(Goal.MUSCLE_GAIN, response.goal());
        assertEquals(List.of("Středa"), response.days().stream().map(DayResponse::title).toList());
        verify(profiles, never()).get(anyLong());
    }

    @Test
    void theNewPlanCanBeRebuiltFromAPastWeek() {
        WorkoutSession record = new WorkoutSession();
        record.setUserId(5L);
        record.setDoneOn(java.time.LocalDate.of(2026, 11, 24));
        record.setTitle("Záda & biceps");
        SessionExercise item = new SessionExercise();
        item.setSession(record);
        item.setPlanExerciseId(5L);
        item.setExerciseId(73);
        item.setRole(ExerciseRole.ACCESSORY);
        item.setSets(3);
        item.setRepsMin(8);
        item.setRepsMax(12);
        item.setRestSeconds(60);
        record.getExercises().add(item);
        when(sessions.findAllByUserIdAndDoneOnBetween(eq(5L), any(), any())).thenReturn(List.of(record));
        savingAssignsIds(9L);

        PlanResponse response = service.create(5L, new CreatePlanRequest(false, null, null,
                java.time.LocalDate.of(2026, 11, 26), null, null));

        assertEquals(PlanSource.MANUAL, response.source());
        assertEquals(2, response.days().getFirst().weekday());
        assertEquals("Záda & biceps", response.days().getFirst().title());
        assertEquals(1, response.days().getFirst().exercises().size());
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
