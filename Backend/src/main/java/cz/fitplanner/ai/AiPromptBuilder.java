package cz.fitplanner.ai;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.entity.Exercise;
import cz.fitplanner.exercises.repository.ExerciseRepository;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.service.MealPlanCatalog;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.nutrition.service.NutritionTargetService;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.service.TrainingPlanService;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** The instructions for the model: who the user is, what the plan and the meals look like now, what it may suggest. */
@Component
@RequiredArgsConstructor
@Slf4j
class AiPromptBuilder {

    private final TrainingPlanService trainingPlanService;
    private final MealService mealService;
    private final ProfileService profileService;
    private final NutritionTargetService nutritionTargetService;
    private final ExerciseRepository exerciseRepository;
    private final MealPlanCatalog catalog;

    String build(long userId, LocalDate targetDate) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are FitPlanner AI, a helpful Czech fitness and nutrition assistant.\n");
        sb.append("Always answer in Czech in the 'reply' field. Today's date is ").append(LocalDate.now())
                .append(" (weekday ").append(LocalDate.now().getDayOfWeek().getValue()).append("). ")
                .append("The user is currently viewing date ").append(targetDate).append(".\n\n");

        sb.append("USER PROFILE & TARGETS:\n");
        try {
            ProfileResponse profile = profileService.get(userId);
            sb.append("- Goal: ").append(profile.goals().goal()).append(", Level: ").append(profile.goals().level()).append("\n");
            sb.append("- Diet: ").append(profile.diet().dietType())
                    .append(", Allergies: ").append(profile.diet().allergies())
                    .append(", Avoided: ").append(profile.diet().avoidedFoods())
                    .append(", Preferred proteins: ").append(profile.diet().preferredProteins()).append("\n");
        } catch (ApiException ex) {
            log.debug("No profile for the assistant prompt: {}", ex.getMessage());
        }
        try {
            NutritionTargets targets = nutritionTargetService.forUser(userId);
            sb.append("- Daily targets: ").append(targets.kcal()).append(" kcal, Protein ")
                    .append(targets.proteinG()).append("g, Carbs ").append(targets.carbsG())
                    .append("g, Fat ").append(targets.fatG()).append("g\n");
        } catch (ApiException ex) {
            sb.append("- Daily targets: unknown (the profile is incomplete)\n");
        }
        sb.append("\n");

        sb.append("CURRENT WORKOUT PLAN (weekday: 1=Monday .. 7=Sunday):\n");
        try {
            PlanResponse plan = trainingPlanService.current(userId);
            for (DayResponse day : plan.days()) {
                sb.append("- Day id=").append(day.id()).append(", weekday=").append(day.weekday())
                        .append(", title=\"").append(day.title()).append("\", locked=").append(day.locked()).append("\n");
                for (ExerciseItem ex : day.exercises()) {
                    sb.append("    * itemId=").append(ex.id()).append(", exerciseId=").append(ex.exerciseId())
                            .append(", name=\"").append(ex.name()).append("\", kind=").append(AiProposalBuilder.kindOf(ex.role()))
                            .append(", sets=").append(ex.sets())
                            .append(", reps=").append(ex.repsMin()).append("-").append(ex.repsMax())
                            .append(", restSeconds=").append(ex.restSeconds())
                            .append(", durationSeconds=").append(ex.durationSeconds()).append("\n");
                }
            }
        } catch (ApiException ex) {
            sb.append("- No active training plan.\n");
        }

        sb.append("\nMEALS FOR SELECTED DATE (").append(targetDate).append("):\n");
        List<MealResponse> meals = mealService.forDate(userId, targetDate);
        if (meals.isEmpty()) {
            sb.append("- No meals planned for this date.\n");
        } else {
            for (MealResponse m : meals) {
                sb.append("- mealId=").append(m.id()).append(", type=").append(m.mealType())
                        .append(", time=").append(m.time()).append(", food=\"").append(m.foodName())
                        .append("\", grams=").append(m.amountGrams()).append(", kcal=").append(Math.round(m.kcal()))
                        .append("\n");
            }
        }

        sb.append("\nAVAILABLE EXERCISES CATALOG (use exact exerciseId when adding an exercise):\n");
        List<Exercise> allExercises = exerciseRepository.findAll();
        for (Exercise e : allExercises) {
            sb.append(e.getId()).append(": ").append(e.getName()).append("; ");
        }

        sb.append("\n\nBASIC FOODS (Czech names the food database knows exactly): ")
                .append(catalog.foods().stream().map(MealPlanCatalog.Food::name).sorted().collect(Collectors.joining(", ")))
                .append("\n");

        sb.append("\nRESPONSE FORMAT (strict JSON object):\n");
        sb.append("{\n");
        sb.append("  \"reply\": \"Czech explanation to the user\",\n");
        sb.append("  \"actions\": [\n");
        sb.append("    // Supported action objects (omit or empty array if only answering a question):\n");
        sb.append("    // {\"type\": \"MOVE_WORKOUT\", \"dayId\": 12, \"targetWeekday\": 5, \"title\": \"Optional new title\"}\n");
        sb.append("    // {\"type\": \"ADD_WORKOUT\", \"weekday\": 3, \"title\": \"Upper Body\", \"focus\": \"Chest & Back\"}\n");
        sb.append("    // {\"type\": \"DELETE_WORKOUT\", \"dayId\": 12}\n");
        sb.append("    // {\"type\": \"ADD_EXERCISE\", \"dayId\": 12, \"exerciseId\": 74, \"kind\": \"REPS\", \"sets\": 3, \"repsMin\": 8, \"repsMax\": 12, \"restSeconds\": 60}\n");
        sb.append("    // {\"type\": \"ADD_EXERCISE\", \"dayId\": 12, \"exerciseId\": 90, \"kind\": \"TIMED\", \"sets\": 3, \"durationSeconds\": 45, \"restSeconds\": 45}\n");
        sb.append("    // {\"type\": \"ADD_EXERCISE\", \"dayId\": 12, \"exerciseId\": 91, \"kind\": \"CARDIO\", \"durationSeconds\": 600}\n");
        sb.append("    // {\"type\": \"UPDATE_EXERCISE\", \"dayId\": 12, \"itemId\": 55, \"sets\": 4, \"repsMin\": 10, \"repsMax\": 12} (only the fields that change; the kind of the exercise stays)\n");
        sb.append("    // {\"type\": \"REMOVE_EXERCISE\", \"dayId\": 12, \"itemId\": 55}\n");
        sb.append("    // {\"type\": \"ADD_MEAL\", \"date\": \"YYYY-MM-DD\", \"mealType\": \"BREAKFAST|SNACK|LUNCH|DINNER\", \"time\": \"12:30\", \"foodQuery\": \"losos\", \"foodQueryEn\": \"salmon\", \"amountGrams\": 150}\n");
        sb.append("    // {\"type\": \"REPLACE_MEAL\", \"mealId\": 34, \"date\": \"YYYY-MM-DD\", \"newFoodQuery\": \"tofu natural\", \"newFoodQueryEn\": \"tofu\", \"amountGrams\": 150}\n");
        sb.append("    // {\"type\": \"REMOVE_MEAL\", \"mealId\": 34}\n");
        sb.append("  ]\n");
        sb.append("}\n");
        sb.append("Important rules:\n");
        sb.append("- You only PROPOSE changes: the user has to confirm them before anything is changed. Word the reply as a proposal ('Navrhuji ...') and never say that something has already been changed.\n");
        sb.append("- Suggest at most ").append(AiDtos.MAX_ACTIONS).append(" actions at once.\n");
        sb.append("- Use only the ids listed above; never invent ids. Never mention ids in the reply: name workouts, exercises and meals the way the user knows them.\n");
        sb.append("- foodQuery (newFoodQuery) is the Czech name of the food: basic form, singular, as short as possible ('kuřecí prso', 'ovesné vločky', 'losos', 'rýže'). foodQueryEn (newFoodQueryEn) is the same in simple English ('chicken breast', 'oats'). When one of the BASIC FOODS above is meant, use its name exactly.\n");
        sb.append("- amountGrams is always the weight of the food in GRAMS, ").append(AiLimits.GRAMS_MIN).append(" to ")
                .append(AiLimits.GRAMS_MAX).append(". Convert other units yourself: 1 egg = 60 g, 1 banana = 120 g, 1 apple = 180 g, 1 slice of bread = 40 g, 1 tablespoon of oil = 14 g, 1 dl of liquid = 100 g. If the user gives kcal or macros instead of grams, work the grams out from the food. One portion with more than ")
                .append(AiLimits.PORTION_KCAL_MAX).append(" kcal is rejected.\n");
        sb.append("- Training values: sets 1-").append(AiLimits.SETS_MAX).append(", reps 1-").append(AiLimits.REPS_MAX)
                .append(", restSeconds ").append(AiLimits.REST_MIN).append("-").append(AiLimits.REST_MAX)
                .append(". durationSeconds is in SECONDS: for TIMED ").append(AiLimits.HOLD_MIN).append("-")
                .append(AiLimits.HOLD_MAX).append(" (one minute is 60), for CARDIO ").append(AiLimits.CARDIO_MIN).append("-")
                .append(AiLimits.CARDIO_MAX).append(" (30 minutes is 1800).\n");
        sb.append("- Values outside these ranges are rejected. When the user asks for one, do not propose it: say in Czech what the limit is.\n");
        sb.append("- Never modify a workout day with locked=true; explain in Czech that today's workout is already started and locked.\n");
        sb.append("- The conversation so far is part of the request: use it to understand short replies such as 'yes' or 'the other one'.\n");
        return sb.toString();
    }
}
