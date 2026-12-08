package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ActionType;
import cz.fitplanner.ai.AiDtos.AiAction;
import cz.fitplanner.ai.AiDtos.ApplyResponse;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.service.PlanEditService;
import cz.fitplanner.training.service.TrainingPlanService;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes the changes the user confirmed. All of them in one transaction: if one fails (a workout locked since the
 * proposal, a meal deleted meanwhile), nothing is changed. Exceptions are deliberately not caught here, the failure
 * has to reach the transaction. The edits go through the same services as the plan and meal pages, so ownership,
 * the workout lock and the limits apply as everywhere. Nothing is looked up on the network: foods are in the local
 * catalog since the proposal.
 */
@Service
@RequiredArgsConstructor
public class AiActionExecutor {

    private final PlanEditService planEditService;
    private final TrainingPlanService trainingPlanService;
    private final MealService mealService;

    @Transactional
    public ApplyResponse apply(long userId, List<AiAction> actions) {
        for (AiAction action : actions) {
            switch (action.type()) {
                case MOVE_WORKOUT -> moveWorkout(userId, action);
                case ADD_WORKOUT -> planEditService.addDay(userId,
                        new DayRequest(required(action.title()), required(action.weekday()), action.focus()));
                case DELETE_WORKOUT -> planEditService.deleteDay(userId, required(action.dayId()));
                case ADD_EXERCISE -> planEditService.addExercise(userId, required(action.dayId()),
                        new AddExerciseRequest(required(action.exerciseId()), required(action.kind()),
                                required(action.prescription())));
                case UPDATE_EXERCISE -> planEditService.updateExercise(userId, required(action.dayId()),
                        required(action.itemId()), new UpdateExerciseRequest(required(action.prescription())));
                case REMOVE_EXERCISE -> planEditService.deleteExercise(userId, required(action.dayId()),
                        required(action.itemId()));
                case ADD_MEAL -> createMeal(userId, action);
                case REPLACE_MEAL -> {
                    mealService.delete(userId, required(action.mealId()));
                    createMeal(userId, action);
                }
                case REMOVE_MEAL -> mealService.delete(userId, required(action.mealId()));
            }
        }
        boolean mealsUpdated = actions.stream().anyMatch(a -> isMeal(a.type()));
        boolean planUpdated = actions.stream().anyMatch(a -> !isMeal(a.type()));
        return new ApplyResponse(actions.size(), planUpdated, mealsUpdated);
    }

    private void createMeal(long userId, AiAction action) {
        mealService.create(userId, new CreateMealRequest(required(action.date()), required(action.mealType()),
                required(action.time()), required(action.foodCode()), required(action.amountGrams())));
    }

    /** Moving onto a day that has a workout swaps the two, with a free weekday as the temporary place. */
    private void moveWorkout(long userId, AiAction action) {
        long dayId = required(action.dayId());
        int target = required(action.targetWeekday());
        PlanResponse plan = trainingPlanService.current(userId);
        DayResponse moving = plan.days().stream().filter(d -> d.id() == dayId).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Trénink nenalezen."));
        String title = action.title() == null || action.title().isBlank() ? moving.title() : action.title();
        DayResponse other = plan.days().stream().filter(d -> d.weekday() == target && d.id() != dayId).findFirst()
                .orElse(null);

        if (other == null) {
            planEditService.updateDay(userId, dayId, new DayRequest(title, target, moving.focus()));
            return;
        }
        int parking = freeWeekday(plan.days());
        if (parking < 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Všechny dny v týdnu jsou obsazené, tréninky nelze prohodit.");
        }
        planEditService.updateDay(userId, other.id(), new DayRequest(other.title(), parking, other.focus()));
        planEditService.updateDay(userId, dayId, new DayRequest(title, target, moving.focus()));
        planEditService.updateDay(userId, other.id(), new DayRequest(other.title(), moving.weekday(), other.focus()));
    }

    /** A weekday without a workout, today's only as the last resort (it may be locked); -1 when all are taken. */
    static int freeWeekday(List<DayResponse> days) {
        Set<Integer> used = days.stream().map(DayResponse::weekday).collect(Collectors.toSet());
        int today = LocalDate.now().getDayOfWeek().getValue();
        int free = -1;
        for (int weekday = 1; weekday <= 7; weekday++) {
            if (used.contains(weekday)) {
                continue;
            }
            if (weekday != today) {
                return weekday;
            }
            free = weekday;
        }
        return free;
    }

    private static boolean isMeal(ActionType type) {
        return type == ActionType.ADD_MEAL || type == ActionType.REPLACE_MEAL || type == ActionType.REMOVE_MEAL;
    }

    /** What the action needs but does not have means it was not made by a proposal: refused as a whole. */
    private static <T> T required(T value) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Změna je neúplná.");
        }
        return value;
    }
}
