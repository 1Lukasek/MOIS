package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.Direction;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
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
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.http.HttpStatus;

class PlanEditServiceTest {

    /** The lock follows today's weekday, so the lock tests take weekdays relative to it. */
    private static final int TODAY = LocalDate.now().getDayOfWeek().getValue();
    private static final int OTHER = TODAY % 7 + 1;
    private static final int THIRD = OTHER % 7 + 1;
    private static final int FOURTH = THIRD % 7 + 1;

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final WorkoutLock lock = new WorkoutLock(sessions);
    private final PlanEditService service = new PlanEditService(plans, exercises,
            new PlanMapper(exercises, new TemplateCatalog(), lock), lock);
    private final TrainingPlan plan = new TrainingPlan();

    PlanEditServiceTest() {
        plan.setId(1L);
        plan.setUserId(5L);
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(5L, PlanStatus.ACTIVE))
                .thenReturn(Optional.of(plan));
        doAnswer(inv -> {
            long next = 1000;
            for (PlanDay d : plan.getDays()) {
                if (d.getId() == null) {
                    d.setId(next++);
                }
                for (PlanExercise e : d.getExercises()) {
                    if (e.getId() == null) {
                        e.setId(next++);
                    }
                }
            }
            return null;
        }).when(plans).flush();
        when(exercises.summaries(any())).thenAnswer(inv -> {
            Map<Integer, ExerciseSummary> known = new HashMap<>();
            for (Object id : (Iterable<?>) inv.getArgument(0)) {
                int exerciseId = (Integer) id;
                if (exerciseId < 1000) {
                    known.put(exerciseId, new ExerciseSummary(exerciseId, "Cvik " + exerciseId, null, List.of(),
                            List.of(), List.of()));
                }
            }
            return known;
        });
    }

    @Test
    void addsWorkouts() {
        service.addDay(5L, new DayRequest(" Ráno ", 3, "  "));
        PlanResponse response = service.addDay(5L, new DayRequest("Večer", 5, "Kardio po práci"));

        assertEquals(2, response.days().size());
        DayResponse morning = response.days().get(0);
        assertEquals("Ráno", morning.title());
        assertEquals(3, morning.weekday());
        assertNull(morning.focus());
        assertNull(morning.type());
        assertEquals(0, morning.estimatedMinutes());
        assertEquals("Večer", response.days().get(1).title());
        assertEquals(5, response.days().get(1).weekday());
        assertEquals("Kardio po práci", response.days().get(1).focus());
        assertEquals(List.of(1, 2), plan.getDays().stream().map(PlanDay::getDayIndex).toList());
        verify(plans, atLeastOnce()).flush();
    }

    @Test
    void noPlanMeansNotFound() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(6L, PlanStatus.ACTIVE))
                .thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () -> service.addDay(6L, new DayRequest("X", 1, null)));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals(TrainingPlanService.NO_PLAN, ex.getMessage());
    }

    @Test
    void oneWorkoutPerWeekdayAndADeletedOneFreesItsDay() {
        day(10L, 2);
        day(11L, 4);

        ApiException clash = assertThrows(ApiException.class, () -> service.addDay(5L, new DayRequest("Další", 2, null)));
        assertEquals(HttpStatus.CONFLICT, clash.getStatus());
        assertEquals("V tento den už trénink máte.", clash.getMessage());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class,
                () -> service.updateDay(5L, 11L, new DayRequest("Čtvrtek", 2, null))).getStatus());
        assertEquals(4, plan.getDays().get(1).getWeekday(), "a refused move changes nothing");

        service.updateDay(5L, 11L, new DayRequest("Čtvrtek", 4, "stejný den je v pořádku"));
        assertEquals("Čtvrtek", plan.getDays().get(1).getName());

        plan.getDays().getFirst().setDeletedAt(Instant.now());
        assertEquals(2, service.addDay(5L, new DayRequest("Znovu", 2, null)).days().size());
    }

    @Test
    void updatesAWorkout() {
        day(10L, 2);
        day(11L, 4);

        PlanResponse updated = service.updateDay(5L, 10L, new DayRequest("Přejmenovaný", 6, "Síla"));

        assertEquals("Přejmenovaný", updated.days().stream().filter(d -> d.id() == 10L).findFirst().orElseThrow().title());
        assertEquals(6, plan.getDays().getFirst().getWeekday());
        assertEquals("Síla", plan.getDays().getFirst().getFocus());
    }

    @Test
    void deletingAWorkoutOnlyHidesItAndKeepsItsExercises() {
        PlanDay hidden = day(10L, 2);
        hidden.getExercises().add(item(100L, 0));
        day(11L, 4);

        PlanResponse response = service.deleteDay(5L, 10L);

        assertEquals(List.of(11L), response.days().stream().map(DayResponse::id).toList());
        assertEquals(2, plan.getDays().size(), "stays stored");
        assertNotNull(hidden.getDeletedAt());
        assertEquals(1, hidden.getExercises().size());
        assertNull(hidden.getExercises().getFirst().getDeletedAt());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.deleteDay(5L, 10L)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class,
                () -> service.updateDay(5L, 10L, new DayRequest("X", 1, null))).getStatus());
    }

    @Test
    void addsExercisesOfEveryKindAndKeepsTheEstimateCurrent() {
        PlanDay day = day(10L, 1);

        service.addExercise(5L, 10L, new AddExerciseRequest(73, ExerciseKind.REPS,
                new Prescription(3, 8, 12, 90, null)));
        assertEquals(13, day.getEstimatedMinutes(), "5 min warm-up + 3 x (40 + 90) s + 60 s");
        PlanExercise reps = day.getExercises().getFirst();
        assertEquals(ExerciseRole.ACCESSORY, reps.getRole());
        assertEquals(3, reps.getSets());
        assertEquals(8, reps.getRepsMin());
        assertEquals(12, reps.getRepsMax());
        assertEquals(90, reps.getRestSeconds());
        assertNull(reps.getDurationSeconds());
        assertEquals(0, reps.getSortOrder());

        service.addExercise(5L, 10L, new AddExerciseRequest(458, ExerciseKind.TIMED,
                new Prescription(3, null, null, null, 45)));
        PlanExercise timed = day.getExercises().get(1);
        assertEquals(ExerciseRole.TIMED, timed.getRole());
        assertEquals(45, timed.getDurationSeconds());
        assertEquals(PlanEditService.DEFAULT_TIMED_REST_SECONDS, timed.getRestSeconds());
        assertNull(timed.getRepsMin());
        assertEquals(1, timed.getSortOrder());

        PlanResponse response = service.addExercise(5L, 10L, new AddExerciseRequest(319, ExerciseKind.CARDIO,
                new Prescription(null, null, null, null, 900)));
        PlanExercise cardio = day.getExercises().get(2);
        assertEquals(ExerciseRole.CARDIO, cardio.getRole());
        assertEquals(1, cardio.getSets());
        assertEquals(0, cardio.getRestSeconds());
        assertEquals(900, cardio.getDurationSeconds());
        assertEquals(3, response.days().getFirst().exercises().size());
        assertEquals("Cvik 319", response.days().getFirst().exercises().get(2).name());
        assertEquals(PlanGenerator.minutes(List.of(
                new PlanGenerator.Item(73, ExerciseRole.ACCESSORY, 3, 8, 12, 90, null),
                new PlanGenerator.Item(458, ExerciseRole.TIMED, 3, null, null, 45, 45),
                new PlanGenerator.Item(319, ExerciseRole.CARDIO, 1, null, null, 0, 900))), day.getEstimatedMinutes());
    }

    @Test
    void rejectsExercisesThatAreNotInTheCatalogOrTooManyOfThem() {
        PlanDay day = day(10L, 1);

        ApiException unknown = assertThrows(ApiException.class, () -> service.addExercise(5L, 10L,
                new AddExerciseRequest(5000, ExerciseKind.REPS, new Prescription(3, 8, 12, 60, null))));
        assertEquals(HttpStatus.NOT_FOUND, unknown.getStatus());

        for (int i = 0; i < PlanEditService.MAX_EXERCISES; i++) {
            day.getExercises().add(item(100L + i, i));
        }
        ApiException many = assertThrows(ApiException.class, () -> service.addExercise(5L, 10L,
                new AddExerciseRequest(73, ExerciseKind.REPS, new Prescription(3, 8, 12, 60, null))));
        assertEquals(HttpStatus.CONFLICT, many.getStatus());

        day.getExercises().getFirst().setDeletedAt(Instant.now());
        PlanResponse response = service.addExercise(5L, 10L,
                new AddExerciseRequest(73, ExerciseKind.REPS, new Prescription(3, 8, 12, 60, null)));
        assertEquals(PlanEditService.MAX_EXERCISES, response.days().getFirst().exercises().size());
        assertEquals(PlanEditService.MAX_EXERCISES, day.getExercises().getLast().getSortOrder(),
                "new items sort after the removed ones too");
    }

    @Test
    void validatesThePrescriptionOfTheKind() {
        day(10L, 1);

        assertBadRequest(ExerciseKind.REPS, new Prescription(3, null, null, 60, null), "Zadejte počet sérií a opakování.");
        assertBadRequest(ExerciseKind.REPS, new Prescription(3, 12, 8, 60, null),
                "Maximum opakování nesmí být menší než minimum.");
        assertBadRequest(ExerciseKind.TIMED, new Prescription(3, null, null, 45, null), "Zadejte počet sérií a délku série.");
        assertBadRequest(ExerciseKind.CARDIO, new Prescription(null, null, null, null, 30), "Kardio musí trvat alespoň minutu.");
        assertBadRequest(ExerciseKind.CARDIO, new Prescription(null, null, null, null, null), "Kardio musí trvat alespoň minutu.");
    }

    @Test
    void updatesThePrescriptionButNotTheKind() {
        PlanDay day = day(10L, 1);
        PlanExercise main = item(100L, 0);
        main.setRole(ExerciseRole.MAIN);
        main.setSets(4);
        main.setRepsMin(6);
        main.setRepsMax(10);
        main.setRestSeconds(120);
        day.getExercises().add(main);

        service.updateExercise(5L, 10L, 100L, new UpdateExerciseRequest(new Prescription(5, 3, 5, 180, null)));

        assertEquals(ExerciseRole.MAIN, main.getRole());
        assertEquals(5, main.getSets());
        assertEquals(3, main.getRepsMin());
        assertEquals(5, main.getRepsMax());
        assertEquals(180, main.getRestSeconds());
        assertEquals(PlanGenerator.minutes(List.of(
                new PlanGenerator.Item(73, ExerciseRole.MAIN, 5, 3, 5, 180, null))), day.getEstimatedMinutes());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.updateExercise(5L, 10L, 999L,
                new UpdateExerciseRequest(new Prescription(5, 3, 5, 180, null)))).getStatus());
    }

    @Test
    void removingAnExerciseOnlyHidesItAndAnEmptyWorkoutTakesNoTime() {
        PlanDay day = day(10L, 1);
        PlanExercise removed = item(100L, 0);
        day.getExercises().add(removed);

        PlanResponse response = service.deleteExercise(5L, 10L, 100L);

        assertTrue(response.days().getFirst().exercises().isEmpty());
        assertEquals(0, day.getEstimatedMinutes());
        assertEquals(1, day.getExercises().size(), "stays stored");
        assertNotNull(removed.getDeletedAt());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.deleteExercise(5L, 10L, 100L)).getStatus());
    }

    @Test
    void removedExercisesDoNotCountTowardsTheEstimate() {
        PlanDay day = day(10L, 1);
        day.getExercises().add(item(100L, 0));
        PlanExercise second = item(101L, 1);
        day.getExercises().add(second);

        service.deleteExercise(5L, 10L, 101L);

        assertEquals(PlanGenerator.minutes(List.of(
                new PlanGenerator.Item(73, ExerciseRole.ACCESSORY, 3, 8, 12, 60, null))), day.getEstimatedMinutes());
    }

    @Test
    void movesAnExerciseUpOrDownAndStopsAtTheEnds() {
        PlanDay day = day(10L, 1);
        day.getExercises().add(item(100L, 0));
        day.getExercises().add(item(101L, 1));
        day.getExercises().add(item(102L, 2));

        assertEquals(List.of(100L, 102L, 101L), ids(service.moveExercise(5L, 10L, 102L, Direction.UP)));
        assertEquals(List.of(100L, 102L, 101L), ids(service.moveExercise(5L, 10L, 100L, Direction.UP)));
        assertEquals(List.of(100L, 102L, 101L), ids(service.moveExercise(5L, 10L, 101L, Direction.DOWN)));
        assertEquals(List.of(102L, 100L, 101L), ids(service.moveExercise(5L, 10L, 102L, Direction.UP)));
    }

    @Test
    void movingSkipsRemovedExercises() {
        PlanDay day = day(10L, 1);
        day.getExercises().add(item(100L, 0));
        PlanExercise removed = item(101L, 1);
        removed.setDeletedAt(Instant.now());
        day.getExercises().add(removed);
        day.getExercises().add(item(102L, 2));

        assertEquals(List.of(102L, 100L), ids(service.moveExercise(5L, 10L, 102L, Direction.UP)));
    }

    @Test
    void todaysWorkoutIsLockedAgainstEveryChangeOnceTodayIsStarted() {
        PlanDay started = day(10L, TODAY);
        started.getExercises().add(item(100L, 0));
        started.getExercises().add(item(101L, 1));
        PlanDay other = day(11L, OTHER);
        other.getExercises().add(item(110L, 0));
        startedToday();

        List<Executable> edits = List.of(
                () -> service.updateDay(5L, 10L, new DayRequest("Jiný", THIRD, null)),
                () -> service.deleteDay(5L, 10L),
                () -> service.addExercise(5L, 10L, new AddExerciseRequest(73, ExerciseKind.REPS,
                        new Prescription(3, 8, 12, 60, null))),
                () -> service.updateExercise(5L, 10L, 101L, new UpdateExerciseRequest(new Prescription(5, 3, 5, 180, null))),
                () -> service.deleteExercise(5L, 10L, 101L),
                () -> service.moveExercise(5L, 10L, 101L, Direction.UP));
        for (Executable edit : edits) {
            ApiException ex = assertThrows(ApiException.class, edit);
            assertEquals(HttpStatus.CONFLICT, ex.getStatus());
            assertEquals(WorkoutLock.DAY_LOCKED, ex.getMessage());
        }

        assertEquals("Trénink 10", started.getName());
        assertEquals(TODAY, started.getWeekday());
        assertNull(started.getDeletedAt());
        assertEquals(2, started.getExercises().size());
        assertEquals(List.of(0, 1), started.getExercises().stream().map(PlanExercise::getSortOrder).toList());
        assertNull(started.getExercises().get(1).getDeletedAt());
        assertEquals(3, started.getExercises().get(1).getSets());

        PlanResponse response = service.addExercise(5L, 11L, new AddExerciseRequest(73, ExerciseKind.REPS,
                new Prescription(3, 8, 12, 60, null)));
        assertEquals(Map.of(10L, true, 11L, false),
                response.days().stream().collect(Collectors.toMap(DayResponse::id, DayResponse::locked)));
        assertEquals(2, other.getExercises().size(), "other workouts stay editable");
    }

    @Test
    void takingTheTicksBackUnlocksTheWorkout() {
        PlanDay day = day(10L, TODAY);
        day.getExercises().add(item(100L, 0));
        startedToday();
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ApiException.class, () -> service.deleteExercise(5L, 10L, 100L)).getStatus());

        when(sessions.findByUserIdAndDoneOn(eq(5L), any())).thenReturn(Optional.empty());

        PlanResponse response = service.deleteExercise(5L, 10L, 100L);
        assertTrue(response.days().getFirst().exercises().isEmpty());
        assertFalse(response.days().getFirst().locked());
    }

    @Test
    void aLockedWorkoutDoesNotStopOtherWorkoutsFromBeingAddedOrMoved() {
        PlanDay started = day(10L, TODAY);
        started.getExercises().add(item(100L, 0));
        day(11L, OTHER);
        startedToday();

        service.addDay(5L, new DayRequest("Nový", THIRD, null));
        PlanResponse moved = service.updateDay(5L, 11L, new DayRequest("Jiný den", FOURTH, null));

        assertEquals(3, moved.days().size());
        assertEquals(FOURTH, plan.getDays().get(1).getWeekday());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class,
                () -> service.addDay(5L, new DayRequest("Jiný", TODAY, null))).getStatus(), "its weekday stays taken");
    }

    @Test
    void noWorkoutCanBeAddedOrMovedOntoTodayWhileTodayIsStarted() {
        day(11L, OTHER);
        startedToday();

        ApiException added = assertThrows(ApiException.class, () -> service.addDay(5L, new DayRequest("Dnes", TODAY, null)));
        ApiException moved = assertThrows(ApiException.class, () -> service.updateDay(5L, 11L, new DayRequest("Dnes", TODAY, null)));

        assertEquals(WorkoutLock.DAY_LOCKED, added.getMessage());
        assertEquals(WorkoutLock.DAY_LOCKED, moved.getMessage());
        assertEquals(1, plan.getDays().size());
        assertEquals(OTHER, plan.getDays().getFirst().getWeekday());
    }

    /** An exercise was ticked off today, in a workout of some plan (id 999): a record of today exists. */
    private void startedToday() {
        WorkoutSession session = new WorkoutSession();
        session.setUserId(5L);
        session.setDoneOn(LocalDate.now());
        session.setPlanDayId(999L);
        when(sessions.findByUserIdAndDoneOn(eq(5L), eq(LocalDate.now()))).thenReturn(Optional.of(session));
    }

    private void assertBadRequest(ExerciseKind kind, Prescription prescription, String message) {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.addExercise(5L, 10L, new AddExerciseRequest(73, kind, prescription)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals(message, ex.getMessage());
    }

    private static List<Long> ids(PlanResponse response) {
        return response.days().getFirst().exercises().stream().map(ExerciseItem::id).toList();
    }

    private PlanDay day(long id, int weekday) {
        PlanDay day = new PlanDay();
        day.setId(id);
        day.setPlan(plan);
        day.setDayIndex((int) id);
        day.setWeekday(weekday);
        day.setName("Trénink " + id);
        plan.getDays().add(day);
        return day;
    }

    private static PlanExercise item(long id, int order) {
        PlanExercise item = new PlanExercise();
        item.setId(id);
        item.setExerciseId(73);
        item.setSortOrder(order);
        item.setRole(ExerciseRole.ACCESSORY);
        item.setSets(3);
        item.setRepsMin(8);
        item.setRepsMax(12);
        item.setRestSeconds(60);
        return item;
    }
}
