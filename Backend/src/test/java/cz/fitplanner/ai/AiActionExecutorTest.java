package cz.fitplanner.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import cz.fitplanner.ai.AiDtos.ActionType;
import cz.fitplanner.ai.AiDtos.AiAction;
import cz.fitplanner.ai.AiDtos.ApplyResponse;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.service.PlanEditService;
import cz.fitplanner.training.service.TrainingPlanService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

/** Confirmed changes: they go through the plan and meal services, all in one transaction. */
@ExtendWith(MockitoExtension.class)
class AiActionExecutorTest {

    private static final long USER = 7;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 8);

    @Mock
    private PlanEditService planEditService;

    @Mock
    private TrainingPlanService trainingPlanService;

    @Mock
    private MealService mealService;

    private AiActionExecutor executor() {
        return new AiActionExecutor(planEditService, trainingPlanService, mealService);
    }

    @Test
    void allTheChangesAreMadeInOneTransaction() throws NoSuchMethodException {
        Transactional transactional = AiActionExecutor.class
                .getMethod("apply", long.class, List.class).getAnnotation(Transactional.class);

        // One transaction around all of them: an exception from any rolls back what was done before it.
        assertNotNull(transactional);
        assertFalse(transactional.readOnly());
    }

    @Test
    void aFailureStopsTheRestAndReachesTheCaller() {
        when(planEditService.addDay(USER, new DayRequest("Legs", 2, null)))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "V tento den už trénink máte."));
        List<AiAction> actions = List.of(
                AiAction.builder().type(ActionType.REMOVE_MEAL).mealId(5L).build(),
                AiAction.builder().type(ActionType.ADD_WORKOUT).weekday(2).title("Legs").build(),
                AiAction.builder().type(ActionType.REMOVE_MEAL).mealId(6L).build());

        ApiException ex = assertThrows(ApiException.class, () -> executor().apply(USER, actions));

        assertEquals("V tento den už trénink máte.", ex.getMessage());
        verify(mealService).delete(USER, 5L);
        verify(mealService, never()).delete(USER, 6L);
    }

    @Test
    void movesAWorkoutToAFreeDay() {
        plan(day(10, 1, "Push"), day(11, 3, "Pull"));

        executor().apply(USER, List.of(move(10, 5, "Push")));

        verify(planEditService).updateDay(USER, 10L, new DayRequest("Push", 5, null));
        verifyNoMoreInteractions(planEditService);
    }

    @Test
    void swapsTwoWorkoutsThroughAFreeWeekday() {
        List<DayResponse> days = List.of(day(10, 1, "Push"), day(11, 5, "Pull"));
        plan(days.toArray(new DayResponse[0]));
        int parking = AiActionExecutor.freeWeekday(days);

        executor().apply(USER, List.of(move(10, 5, "Push")));

        // Pull steps aside, Push takes Friday, Pull takes Monday.
        InOrder order = inOrder(planEditService);
        order.verify(planEditService).updateDay(USER, 11L, new DayRequest("Pull", parking, null));
        order.verify(planEditService).updateDay(USER, 10L, new DayRequest("Push", 5, null));
        order.verify(planEditService).updateDay(USER, 11L, new DayRequest("Pull", 1, null));
    }

    @Test
    void doesNotSwapWhenEveryWeekdayIsTaken() {
        plan(daysExcept().toArray(new DayResponse[0]));

        ApiException ex = assertThrows(ApiException.class, () -> executor().apply(USER, List.of(move(1, 2, "D1"))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verifyNoInteractions(planEditService);
    }

    @Test
    void parksOnTodayOnlyWhenNoOtherWeekdayIsFree() {
        int today = LocalDate.now().getDayOfWeek().getValue();
        int other = today == 7 ? 6 : 7;

        assertEquals(other, AiActionExecutor.freeWeekday(daysExcept(today, other)));
        assertEquals(today, AiActionExecutor.freeWeekday(daysExcept(today)));
        assertEquals(-1, AiActionExecutor.freeWeekday(daysExcept()));
    }

    @Test
    void addsAndEditsAndRemovesExercises() {
        Prescription reps = new Prescription(3, 8, 12, 60, null);

        executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.ADD_EXERCISE).dayId(10L).exerciseId(74).kind(ExerciseKind.REPS)
                        .prescription(reps).build(),
                AiAction.builder().type(ActionType.UPDATE_EXERCISE).dayId(10L).itemId(55L).prescription(reps).build(),
                AiAction.builder().type(ActionType.REMOVE_EXERCISE).dayId(10L).itemId(56L).build(),
                AiAction.builder().type(ActionType.DELETE_WORKOUT).dayId(11L).build()));

        verify(planEditService).addExercise(USER, 10L, new AddExerciseRequest(74, ExerciseKind.REPS, reps));
        verify(planEditService).updateExercise(USER, 10L, 55L, new UpdateExerciseRequest(reps));
        verify(planEditService).deleteExercise(USER, 10L, 56L);
        verify(planEditService).deleteDay(USER, 11L);
    }

    @Test
    void addsAMealWithTheFoodThatWasChosenInTheProposal() {
        executor().apply(USER, List.of(AiAction.builder().type(ActionType.ADD_MEAL).date(DATE)
                .mealType(MealType.LUNCH).time(LocalTime.of(13, 0)).foodCode("222")
                .amountGrams(BigDecimal.valueOf(150)).build()));

        verify(mealService).create(USER, new CreateMealRequest(DATE, MealType.LUNCH, LocalTime.of(13, 0), "222",
                BigDecimal.valueOf(150)));
    }

    @Test
    void replacesAMealByDeletingItAndCreatingTheNewOneInItsPlace() {
        executor().apply(USER, List.of(AiAction.builder().type(ActionType.REPLACE_MEAL).mealId(34L).date(DATE)
                .mealType(MealType.DINNER).time(LocalTime.of(19, 0)).foodCode("333")
                .amountGrams(BigDecimal.valueOf(200)).build()));

        InOrder order = inOrder(mealService);
        order.verify(mealService).delete(USER, 34L);
        order.verify(mealService).create(USER, new CreateMealRequest(DATE, MealType.DINNER, LocalTime.of(19, 0),
                "333", BigDecimal.valueOf(200)));
    }

    @Test
    void aMealDeletedMeanwhileFailsTheWholeConfirmation() {
        doThrow(new ApiException(HttpStatus.NOT_FOUND, "Jídlo nenalezeno.")).when(mealService).delete(USER, 34L);

        ApiException ex = assertThrows(ApiException.class, () -> executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.REPLACE_MEAL).mealId(34L).date(DATE).mealType(MealType.DINNER)
                        .time(LocalTime.of(19, 0)).foodCode("333").amountGrams(BigDecimal.valueOf(200)).build())));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(mealService, never()).create(anyLong(), any());
    }

    @Test
    void tellsWhatWasTouched() {
        ApplyResponse meals = executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.REMOVE_MEAL).mealId(1L).build()));
        ApplyResponse plan = executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.DELETE_WORKOUT).dayId(1L).build()));
        ApplyResponse both = executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.DELETE_WORKOUT).dayId(1L).build(),
                AiAction.builder().type(ActionType.REMOVE_MEAL).mealId(1L).build()));

        assertEquals(new ApplyResponse(1, false, true), meals);
        assertEquals(new ApplyResponse(1, true, false), plan);
        assertEquals(new ApplyResponse(2, true, true), both);
    }

    @Test
    void anIncompleteChangeIsRefusedBeforeAnythingIsDoneForIt() {
        ApiException ex = assertThrows(ApiException.class, () -> executor().apply(USER, List.of(
                AiAction.builder().type(ActionType.ADD_EXERCISE).dayId(10L).build())));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verifyNoInteractions(planEditService);
    }

    private void plan(DayResponse... days) {
        when(trainingPlanService.current(USER)).thenReturn(
                new PlanResponse(1, null, null, null, null, null, null, null, null, List.of(days)));
    }

    private static AiAction move(long dayId, int targetWeekday, String title) {
        return AiAction.builder().type(ActionType.MOVE_WORKOUT).dayId(dayId).targetWeekday(targetWeekday)
                .title(title).build();
    }

    private static DayResponse day(long id, int weekday, String title) {
        return new DayResponse(id, (int) id, weekday, null, title, null, 45, false, List.of());
    }

    /** A workout on every weekday (id = weekday) except the given ones. */
    private static List<DayResponse> daysExcept(int... free) {
        Set<Integer> skip = Arrays.stream(free).boxed().collect(Collectors.toSet());
        return IntStream.rangeClosed(1, 7).filter(weekday -> !skip.contains(weekday))
                .mapToObj(weekday -> day(weekday, weekday, "D" + weekday)).toList();
    }
}
