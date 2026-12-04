package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.LastSets;
import cz.fitplanner.training.dto.TrainingDtos.LoadChange;
import cz.fitplanner.training.dto.TrainingDtos.LoadSuggestion;
import cz.fitplanner.training.dto.TrainingDtos.LoggedExercise;
import cz.fitplanner.training.dto.TrainingDtos.LoggedSet;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.dto.TrainingDtos.SetInput;
import cz.fitplanner.training.dto.TrainingDtos.TimedTarget;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutRecord;
import cz.fitplanner.training.entity.Effort;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.SessionSetRepository;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TrainingProgressServiceTest {

    /** Monday of a past week, so no date used here is in the future. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final SessionSetRepository setRepository = mock(SessionSetRepository.class);
    private final TrainingProgressService service = new TrainingProgressService(plans, sessions,
            new PlanMapper(exercises, new TemplateCatalog(), new WorkoutLock(sessions)),
            new PersonalBests(setRepository), setRepository, exercises);
    private final List<WorkoutSession> stored = new ArrayList<>();
    private TrainingPlan plan = plan(1L, Instant.parse("2026-01-01T00:00:00Z"));
    private long nextId = 1;

    TrainingProgressServiceTest() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenAnswer(inv -> Optional.of(plan));
        when(sessions.findByUserIdAndDoneOn(anyLong(), any())).thenAnswer(inv -> stored.stream()
                .filter(s -> s.getUserId().equals(inv.getArgument(0)) && s.getDoneOn().equals(inv.getArgument(1)))
                .findFirst());
        when(sessions.findAllByUserIdAndDoneOnBetween(anyLong(), any(), any())).thenAnswer(inv -> {
            LocalDate from = inv.getArgument(1);
            LocalDate to = inv.getArgument(2);
            return stored.stream().filter(s -> s.getUserId().equals(inv.getArgument(0))
                    && !s.getDoneOn().isBefore(from) && !s.getDoneOn().isAfter(to)).toList();
        });
        when(sessions.save(any())).thenAnswer(inv -> {
            WorkoutSession session = inv.getArgument(0);
            session.setId(nextId++);
            stored.add(session);
            return session;
        });
        doAnswer(inv -> stored.remove((WorkoutSession) inv.getArgument(0))).when(sessions).delete(any());
    }

    @Test
    void theFirstTickCopiesTheWorkoutAndTakingBackTheLastOneRemovesIt() {
        workout(10L, 1, 100L, 101L);

        ProgressResponse first = service.mark(5L, MONDAY, 100L, true);

        assertEquals(List.of(100L), first.doneItemIds());
        WorkoutRecord record = first.record();
        assertNotNull(record);
        assertEquals(MONDAY, record.date());
        assertEquals(10L, record.planDayId());
        assertEquals("Trénink 10", record.title());
        assertEquals(List.of(100L, 101L), ids(record));
        assertEquals(List.of(true, false), record.exercises().stream().map(LoggedExercise::done).toList());
        assertEquals(PlanGenerator.minutes(List.of(
                new PlanGenerator.Item(73, ExerciseRole.ACCESSORY, 3, 8, 12, 60, null),
                new PlanGenerator.Item(73, ExerciseRole.ACCESSORY, 3, 8, 12, 60, null))), record.estimatedMinutes());
        assertEquals(1, stored.size());
        assertEquals(5L, stored.getFirst().getUserId());

        assertEquals(List.of(100L, 101L), service.mark(5L, MONDAY, 101L, true).doneItemIds());
        assertEquals(List.of(101L), service.mark(5L, MONDAY, 100L, false).doneItemIds());
        ProgressResponse last = service.mark(5L, MONDAY, 101L, false);
        assertTrue(last.doneItemIds().isEmpty());
        assertNull(last.record());
        assertTrue(stored.isEmpty(), "no tick left, no record");
    }

    @Test
    void tickingAndUntickingIsIdempotent() {
        workout(10L, 1, 100L, 101L);

        service.mark(5L, MONDAY, 100L, true);
        service.mark(5L, MONDAY, 100L, true);
        assertEquals(1, stored.size());
        assertEquals(List.of(100L), service.progress(5L, MONDAY).doneItemIds());

        assertEquals(List.of(100L), service.mark(5L, MONDAY, 101L, false).doneItemIds(), "nothing to take back");
        assertTrue(service.mark(5L, MONDAY.minusDays(7), 100L, false).doneItemIds().isEmpty());
        assertEquals(1, stored.size(), "unticking on a day without a record creates none");
    }

    @Test
    void aRecordKeepsWhatWasPlannedWhateverHappensToThePlan() {
        PlanDay day = workout(10L, 1, 100L, 101L);
        service.mark(5L, MONDAY, 100L, true);

        day.setName("Přejmenovaný");
        day.getExercises().get(1).setDeletedAt(Instant.now());
        day.getExercises().add(exercise(day, 102L, 2));

        WorkoutRecord shown = service.progress(5L, MONDAY).record();
        assertEquals("Trénink 10", shown.title());
        assertEquals(List.of(100L, 101L), ids(shown));

        assertEquals(List.of(100L, 101L), service.mark(5L, MONDAY, 101L, true).doneItemIds(),
                "still in the record, though the plan dropped it");
        ApiException added = assertThrows(ApiException.class, () -> service.mark(5L, MONDAY, 102L, true));
        assertEquals(HttpStatus.CONFLICT, added.getStatus());
        assertEquals(TrainingProgressService.NOT_IN_RECORD, added.getMessage());
    }

    @Test
    void weekCountsRecordsAndTheDaysThePlanStillHas() {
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
        assertNull(wednesday.record());

        ProgressResponse friday = service.progress(5L, MONDAY.plusDays(4));
        assertEquals(List.of(103L), friday.doneItemIds());
        assertEquals(1, friday.weekCompleted());

        service.mark(5L, MONDAY.plusDays(2), 102L, true);
        service.mark(5L, MONDAY.plusDays(4), 104L, true);
        ProgressResponse sunday = service.progress(5L, MONDAY.plusDays(6));
        assertEquals(3, sunday.weekPlanned());
        assertEquals(3, sunday.weekCompleted());
        assertEquals(MONDAY.plusDays(6), sunday.date());
    }

    @Test
    void anotherWeeksRecordsDoNotCount() {
        workout(10L, 1, 100L);
        service.mark(5L, MONDAY, 100L, true);

        ProgressResponse nextWeek = service.progress(5L, MONDAY.plusDays(7));

        assertEquals(1, nextWeek.weekPlanned());
        assertEquals(0, nextWeek.weekCompleted());
        assertTrue(nextWeek.doneItemIds().isEmpty());
    }

    @Test
    void aWorkoutIsNotPlannedForDaysBeforeThePlanExisted() {
        workout(10L, 1, 100L);
        workout(11L, 3, 102L);
        plan.setCreatedAt(MONDAY.plusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant());

        assertEquals(1, service.progress(5L, MONDAY).weekPlanned(), "Monday came before the plan");
    }

    @Test
    void replacingThePlanKeepsFinishedWorkoutsInTheWeek() {
        workout(10L, 1, 100L);
        service.mark(5L, MONDAY, 100L, true);

        TrainingPlan replacement = plan(2L, MONDAY.plusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant());
        day(replacement, 20L, 1).getExercises().add(exercise(replacement.getDays().getLast(), 200L, 0));
        day(replacement, 21L, 5).getExercises().add(exercise(replacement.getDays().getLast(), 201L, 0));
        plan = replacement;

        ProgressResponse sunday = service.progress(5L, MONDAY.plusDays(6));
        assertEquals(1, sunday.weekPlanned(), "Monday was before the new plan, so only Friday counts");
        assertEquals(0, sunday.weekCompleted());
        assertEquals("Trénink 10", service.progress(5L, MONDAY).record().title());

        ApiException ex = assertThrows(ApiException.class, () -> service.mark(5L, MONDAY, 200L, true));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(1, stored.size());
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
        assertEquals(List.of(100L), ids(progress.record()), "and it is not copied");
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ApiException.class, () -> service.mark(5L, MONDAY, 101L, true)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ApiException.class, () -> service.mark(5L, MONDAY.plusDays(1), 102L, true)).getStatus());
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
    void withoutAPlanProgressIsEmptyAndStartingADayIsNotFound() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(6L, PlanStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ProgressResponse progress = service.progress(6L, MONDAY);

        assertEquals(0, progress.weekPlanned());
        assertEquals(0, progress.weekCompleted());
        assertTrue(progress.doneItemIds().isEmpty());
        assertNull(progress.record());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ApiException.class, () -> service.mark(6L, MONDAY, 100L, true)).getStatus());
    }

    @Test
    void recordsOutliveThePlan() {
        workout(10L, 1, 100L);
        service.mark(5L, MONDAY, 100L, true);
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ProgressResponse progress = service.progress(5L, MONDAY);
        assertEquals(1, progress.weekPlanned());
        assertEquals(1, progress.weekCompleted());
        assertEquals(List.of(100L), progress.doneItemIds());

        assertTrue(service.mark(5L, MONDAY, 100L, false).doneItemIds().isEmpty(), "the record can still be changed");
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ApiException.class, () -> service.mark(5L, MONDAY.plusDays(2), 100L, true)).getStatus());
    }

    @Test
    void clearingADayRemovesItsRecord() {
        workout(10L, 1, 100L, 101L);
        service.mark(5L, MONDAY, 100L, true);
        service.mark(5L, MONDAY, 101L, true);

        ProgressResponse cleared = service.clear(5L, MONDAY);

        assertNull(cleared.record());
        assertTrue(cleared.doneItemIds().isEmpty());
        assertTrue(stored.isEmpty());
        assertDoesNotThrow(() -> service.clear(5L, MONDAY), "clearing an empty day is fine");
    }

    @Test
    void loggingSetsMakesTheRecordTicksTheExerciseAndKeepsTheSets() {
        workout(10L, 1, 100L, 101L);

        ProgressResponse response = service.logSets(5L, MONDAY, 100L, List.of(
                new SetInput(8, new BigDecimal("60")), new SetInput(8, new BigDecimal("62.5")), new SetInput(6, null)), null);

        assertEquals(List.of(100L), response.doneItemIds(), "logging means the exercise was done");
        LoggedExercise logged = response.record().exercises().getFirst();
        assertEquals(List.of(1, 2, 3), logged.sets().stream().map(LoggedSet::number).toList());
        assertEquals(List.of(8, 8, 6), logged.sets().stream().map(LoggedSet::reps).toList());
        assertEquals(0, new BigDecimal("62.50").compareTo(logged.sets().get(1).weightKg()));
        assertNull(logged.sets().get(2).weightKg(), "body weight only");
        assertTrue(response.record().exercises().get(1).sets().isEmpty());
        assertEquals(980.0, response.record().volumeKg(), 1e-9, "8 x 60 + 8 x 62.5, body weight adds nothing");
        assertEquals(1, stored.size());
    }

    @Test
    void loggingAgainReplacesTheSetsAndAnEmptyListKeepsTheTick() {
        workout(10L, 1, 100L, 101L);
        service.logSets(5L, MONDAY, 100L,
                List.of(new SetInput(8, new BigDecimal("60")), new SetInput(8, new BigDecimal("60"))), null);

        ProgressResponse replaced = service.logSets(5L, MONDAY, 100L, List.of(new SetInput(10, new BigDecimal("50"))), null);
        assertEquals(1, replaced.record().exercises().getFirst().sets().size());
        assertEquals(500.0, replaced.record().volumeKg(), 1e-9);

        ProgressResponse emptied = service.logSets(5L, MONDAY, 100L, List.of(), null);
        assertTrue(emptied.record().exercises().getFirst().sets().isEmpty());
        assertEquals(List.of(100L), emptied.doneItemIds(), "the tick stays");
        assertEquals(0.0, emptied.record().volumeKg(), 1e-9);
    }

    @Test
    void takingBackATickTakesItsSetsWithIt() {
        workout(10L, 1, 100L, 101L);
        service.logSets(5L, MONDAY, 100L, List.of(new SetInput(8, new BigDecimal("60"))), null);
        service.mark(5L, MONDAY, 101L, true);

        ProgressResponse response = service.mark(5L, MONDAY, 100L, false);

        assertEquals(List.of(101L), response.doneItemIds());
        assertTrue(response.record().exercises().getFirst().sets().isEmpty());
        assertEquals(0.0, response.record().volumeKg(), 1e-9);
    }

    @Test
    void onlyExercisesWithRepsHaveSets() {
        PlanDay day = workout(10L, 1, 100L, 101L);
        day.getExercises().get(1).setRole(ExerciseRole.TIMED);
        day.getExercises().get(1).setDurationSeconds(45);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.logSets(5L, MONDAY, 101L, List.of(new SetInput(8, null)), null));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals(TrainingProgressService.NO_SETS, ex.getMessage());
    }

    @Test
    void setsOfAnExerciseThatIsNotInTheRecordAreRefused() {
        PlanDay day = workout(10L, 1, 100L);
        service.mark(5L, MONDAY, 100L, true);
        day.getExercises().add(exercise(day, 102L, 1));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.logSets(5L, MONDAY, 102L, List.of(new SetInput(8, null)), null));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(TrainingProgressService.NOT_IN_RECORD, ex.getMessage());
    }

    @Test
    void theLastSetsComeFromTheLatestEarlierWorkoutThatHasSets() {
        workout(10L, 1, 100L);
        service.logSets(5L, MONDAY, 100L, List.of(new SetInput(8, new BigDecimal("60"))), null);
        when(setRepository.latestWithSets(eq(5L), eq(73), eq(MONDAY.plusDays(7)), any())).thenAnswer(inv -> stored.stream()
                .flatMap(s -> s.getExercises().stream()).filter(e -> !e.getLoggedSets().isEmpty()).toList());

        LastSets last = service.lastSets(5L, 73, MONDAY.plusDays(7), null, null, null);

        assertEquals(MONDAY, last.date());
        assertEquals(List.of(8), last.sets().stream().map(LoggedSet::reps).toList());
        assertNull(last.suggestion(), "nothing planned, nothing to suggest");
        LastSets never = service.lastSets(5L, 99, MONDAY, 3, 8, 12);
        assertNull(never.date());
        assertTrue(never.sets().isEmpty());
        assertNull(never.suggestion());
    }

    @Test
    void theSuggestionTakesASmallerStepWithDumbbells() {
        workout(10L, 1, 100L);
        service.logSets(5L, MONDAY, 100L, List.of(new SetInput(12, new BigDecimal("20"))), null);
        when(setRepository.latestWithSets(eq(5L), eq(73), eq(MONDAY.plusDays(7)), any()))
                .thenAnswer(inv -> List.of(stored.getFirst().getExercises().getFirst()));

        LoadSuggestion barbell = service.lastSets(5L, 73, MONDAY.plusDays(7), 1, 8, 12).suggestion();
        when(exercises.summaries(Set.of(73))).thenReturn(Map.of(73, new ExerciseSummary(73, "Tlaky", null,
                List.of(), List.of(), List.of(new Named(TrainingProgressService.DUMBBELL_ID, "Jednoručky")))));
        LoadSuggestion dumbbells = service.lastSets(5L, 73, MONDAY.plusDays(7), 1, 8, 12).suggestion();

        assertEquals(LoadChange.INCREASE, barbell.change());
        assertEquals(new BigDecimal("22.50"), barbell.sets().getFirst().weightKg());
        assertEquals(new BigDecimal("22.00"), dumbbells.sets().getFirst().weightKg());
    }

    @Test
    void theRatingIsKeptWithTheSetsAndSteersTheNextTargetOfTheLatestDayOnly() {
        workout(10L, 1, 100L, 101L);
        when(setRepository.latestWithSets(eq(5L), eq(73), any(), any())).thenAnswer(inv -> stored.reversed().stream()
                .flatMap(s -> s.getExercises().stream()).filter(e -> !e.getLoggedSets().isEmpty()).toList());
        List<SetInput> sets = List.of(new SetInput(10, new BigDecimal("40")));
        LocalDate nextMonday = MONDAY.plusDays(7);

        LoggedExercise first = service.logSets(5L, MONDAY, 100L, sets, Effort.EASY).record().exercises().getFirst();
        assertEquals(Effort.EASY, first.effort());
        assertEquals(LoadChange.EASY, first.next().change());
        assertEquals(new BigDecimal("42.50"), first.next().sets().getFirst().weightKg());

        LoggedExercise later = service.logSets(5L, nextMonday, 100L, sets, Effort.HARD).record().exercises().getFirst();
        assertEquals(LoadChange.REPEAT, later.next().change());
        LoggedExercise old = service.progress(5L, MONDAY).record().exercises().getFirst();
        assertEquals(Effort.EASY, old.effort());
        assertNull(old.next(), "done again since");

        service.mark(5L, nextMonday, 101L, true);
        LoggedExercise unticked = service.mark(5L, nextMonday, 100L, false).record().exercises().getFirst();
        assertNull(unticked.effort());
        assertNull(unticked.next(), "no sets, no target");
        assertNull(service.logSets(5L, MONDAY, 100L, List.of(), Effort.HARD).record().exercises().getFirst().effort());
    }

    @Test
    void theRatingOfATimedExerciseSetsItsTimeTheNextTime() {
        PlanExercise plank = workout(10L, 1, 100L).getExercises().getFirst();
        plank.setRole(ExerciseRole.TIMED);
        plank.setDurationSeconds(30);
        when(setRepository.latestTimed(eq(5L), eq(73), anyInt(), any(), any())).thenAnswer(inv -> stored.reversed().stream()
                .filter(s -> s.getDoneOn().isBefore(inv.getArgument(3)))
                .flatMap(s -> s.getExercises().stream())
                .filter(e -> e.getDoneAt() != null && Objects.equals(e.getPlannedSeconds(), inv.getArgument(2)))
                .toList());
        LocalDate nextMonday = MONDAY.plusDays(7);

        LoggedExercise first = service.rate(5L, MONDAY, 100L, Effort.EASY).record().exercises().getFirst();
        assertTrue(first.done(), "rating ticks it");
        assertEquals(30, first.exercise().durationSeconds());
        assertEquals(40, first.nextSeconds());

        ProgressResponse before = service.progress(5L, nextMonday);
        assertEquals(Map.of(100L, new TimedTarget(40, 30, Effort.EASY)), before.targets());

        ProgressResponse ticked = service.mark(5L, nextMonday, 100L, true);
        LoggedExercise second = ticked.record().exercises().getFirst();
        assertEquals(40, second.exercise().durationSeconds(), "the record holds the time aimed for");
        assertEquals(40, second.nextSeconds(), "not rated, nothing changes");
        assertEquals(before.targets(), ticked.targets(), "why the time differs is still known");
        assertNull(service.progress(5L, MONDAY).record().exercises().getFirst().nextSeconds(), "done again since");

        plank.setDurationSeconds(60);
        assertTrue(service.progress(5L, nextMonday.plusDays(7)).targets().isEmpty(), "a time changed in the plan wins");
    }

    @Test
    void onlyTimedExercisesAreRatedOnTheirOwn() {
        workout(10L, 1, 100L);

        ApiException ex = assertThrows(ApiException.class, () -> service.rate(5L, MONDAY, 100L, Effort.OK));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals(TrainingProgressService.NOT_TIMED, ex.getMessage());
    }

    private static List<Long> ids(WorkoutRecord record) {
        return record.exercises().stream().map(e -> e.exercise().id()).toList();
    }

    private PlanDay workout(long id, int weekday, long... exerciseIds) {
        PlanDay day = day(plan, id, weekday);
        int order = 0;
        for (long exerciseId : exerciseIds) {
            day.getExercises().add(exercise(day, exerciseId, order++));
        }
        return day;
    }

    private static PlanDay day(TrainingPlan plan, long id, int weekday) {
        PlanDay day = new PlanDay();
        day.setId(id);
        day.setPlan(plan);
        day.setDayIndex((int) id);
        day.setWeekday(weekday);
        day.setName("Trénink " + id);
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
        return item;
    }

    private static TrainingPlan plan(long id, Instant createdAt) {
        TrainingPlan plan = new TrainingPlan();
        plan.setId(id);
        plan.setUserId(5L);
        plan.setStatus(PlanStatus.ACTIVE);
        plan.setCreatedAt(createdAt);
        return plan;
    }
}
