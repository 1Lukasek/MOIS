package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ChatRequest;
import cz.fitplanner.ai.AiDtos.ChatResponse;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.entity.Exercise;
import cz.fitplanner.exercises.repository.ExerciseRepository;
import cz.fitplanner.foods.dto.FoodSearchResponse.FoodSearchResult;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.nutrition.service.NutritionTargetService;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.service.PlanEditService;
import cz.fitplanner.training.service.TrainingPlanService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiAssistantService {

    private final GeminiClient gemini;
    private final TrainingPlanService trainingPlanService;
    private final PlanEditService planEditService;
    private final ExerciseRepository exerciseRepository;
    private final MealService mealService;
    private final FoodService foodService;
    private final ProfileService profileService;
    private final NutritionTargetService nutritionTargetService;

    public ChatResponse handle(long userId, ChatRequest request) {
        LocalDate targetDate = request.selectedDate() != null ? request.selectedDate() : LocalDate.now();
        String systemPrompt = buildSystemPrompt(userId, targetDate);
        String rawJson = gemini.completeJson(systemPrompt, request.message().trim());

        Map<String, Object> parsed;
        try {
            parsed = JsonParserFactory.getJsonParser().parseMap(rawJson);
        } catch (Exception ex) {
            log.warn("Failed to parse Gemini JSON response: {}", rawJson, ex);
            return new ChatResponse("Omlouvám se, odpověď modelu se nepodařilo zpracovat.", false, false, List.of());
        }

        String reply = stringVal(parsed.get("reply"), "Hotovo.");
        boolean planUpdated = false;
        boolean mealsUpdated = false;
        List<String> executedActions = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        Object rawActions = parsed.get("actions");
        if (rawActions instanceof List<?> actionList) {
            for (Object item : actionList) {
                if (!(item instanceof Map<?, ?> actionMap)) {
                    continue;
                }
                String type = stringVal(actionMap.get("type"), "");
                try {
                    switch (type) {
                        case "MOVE_WORKOUT" -> {
                            executeMoveWorkout(userId, actionMap);
                            planUpdated = true;
                            executedActions.add("Přesunutý trénink");
                        }
                        case "ADD_WORKOUT" -> {
                            int weekday = intVal(actionMap.get("weekday"), 1);
                            String title = stringVal(actionMap.get("title"), "Trénink");
                            String focus = stringVal(actionMap.get("focus"), null);
                            planEditService.addDay(userId, new DayRequest(title, weekday, focus));
                            planUpdated = true;
                            executedActions.add("Přidaný trénink: " + title);
                        }
                        case "DELETE_WORKOUT" -> {
                            long dayId = longVal(actionMap.get("dayId"), -1);
                            planEditService.deleteDay(userId, dayId);
                            planUpdated = true;
                            executedActions.add("Odebraný trénink");
                        }
                        case "ADD_EXERCISE" -> {
                            long dayId = longVal(actionMap.get("dayId"), -1);
                            int exerciseId = intVal(actionMap.get("exerciseId"), -1);
                            ExerciseKind kind = parseKind(actionMap);
                            Prescription prescription = parsePrescription(actionMap, kind);
                            planEditService.addExercise(userId, dayId,
                                    new AddExerciseRequest(exerciseId, kind, prescription));
                            planUpdated = true;
                            executedActions.add("Přidaný cvik do tréninku");
                        }
                        case "UPDATE_EXERCISE" -> {
                            long dayId = longVal(actionMap.get("dayId"), -1);
                            long itemId = longVal(actionMap.get("itemId"), -1);
                            ExerciseKind kind = parseKind(actionMap);
                            Prescription prescription = parsePrescription(actionMap, kind);
                            planEditService.updateExercise(userId, dayId, itemId,
                                    new UpdateExerciseRequest(prescription));
                            planUpdated = true;
                            executedActions.add("Upravené série/opakování cviku");
                        }
                        case "REMOVE_EXERCISE" -> {
                            long dayId = longVal(actionMap.get("dayId"), -1);
                            long itemId = longVal(actionMap.get("itemId"), -1);
                            planEditService.deleteExercise(userId, dayId, itemId);
                            planUpdated = true;
                            executedActions.add("Odebraný cvik z tréninku");
                        }
                        case "ADD_MEAL" -> {
                            String addedName = executeAddMeal(userId, targetDate, actionMap);
                            mealsUpdated = true;
                            executedActions.add("Přidané jídlo: " + addedName);
                        }
                        case "REPLACE_MEAL" -> {
                            String replacedName = executeReplaceMeal(userId, targetDate, actionMap);
                            mealsUpdated = true;
                            executedActions.add("Nahrazené jídlo: " + replacedName);
                        }
                        case "REMOVE_MEAL" -> {
                            long mealId = longVal(actionMap.get("mealId"), -1);
                            mealService.delete(userId, mealId);
                            mealsUpdated = true;
                            executedActions.add("Odebrané jídlo z jídelníčku");
                        }
                        default -> log.debug("Ignoring unknown AI action type: {}", type);
                    }
                } catch (ApiException ex) {
                    errors.add(ex.getMessage());
                } catch (Exception ex) {
                    log.warn("Error executing AI action {}", type, ex);
                    errors.add("Akce " + type + " se nezdařila.");
                }
            }
        }

        if (!errors.isEmpty()) {
            reply = reply + "\n\nUpozornění: " + String.join(" ", errors);
        }
        return new ChatResponse(reply, planUpdated, mealsUpdated, List.copyOf(executedActions));
    }

    private void executeMoveWorkout(long userId, Map<?, ?> actionMap) {
        long dayId = longVal(actionMap.get("dayId"), -1);
        int targetWeekday = intVal(actionMap.get("targetWeekday"), 1);
        PlanResponse currentPlan = trainingPlanService.current(userId);
        DayResponse moving = currentPlan.days().stream()
                .filter(d -> d.id() == dayId)
                .findFirst()
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "Trénink nenalezen."));

        String newTitle = stringVal(actionMap.get("title"), moving.title());
        if (moving.weekday() == targetWeekday) {
            planEditService.updateDay(userId, dayId, new DayRequest(newTitle, targetWeekday, moving.focus()));
            return;
        }

        DayResponse conflict = currentPlan.days().stream()
                .filter(d -> d.weekday() == targetWeekday && d.id() != dayId)
                .findFirst()
                .orElse(null);

        if (conflict == null) {
            planEditService.updateDay(userId, dayId, new DayRequest(newTitle, targetWeekday, moving.focus()));
            return;
        }

        // Swap two workouts using a free weekday as temporary slot
        Set<Integer> used = currentPlan.days().stream().map(DayResponse::weekday).collect(Collectors.toSet());
        int freeWeekday = -1;
        for (int w = 1; w <= 7; w++) {
            if (!used.contains(w)) {
                freeWeekday = w;
                break;
            }
        }
        if (freeWeekday == -1) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT,
                    "Všechny dny v týdnu jsou obsazené, tréninky nelze prohodit.");
        }
        int originalWeekday = moving.weekday();
        planEditService.updateDay(userId, conflict.id(), new DayRequest(conflict.title(), freeWeekday, conflict.focus()));
        planEditService.updateDay(userId, dayId, new DayRequest(newTitle, targetWeekday, moving.focus()));
        planEditService.updateDay(userId, conflict.id(), new DayRequest(conflict.title(), originalWeekday, conflict.focus()));
    }

    private String executeAddMeal(long userId, LocalDate defaultDate, Map<?, ?> actionMap) {
        String foodQuery = stringVal(actionMap.get("foodQuery"), "");
        if (foodQuery.isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "Chybí název potraviny.");
        }
        ProfileResponse profile = profileService.get(userId);
        List<FoodSearchResult> hits = foodService.search(foodQuery, profile.diet().allergies(), 0, 5).items();
        if (hits.isEmpty()) {
            throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                    "Potravina '" + foodQuery + "' nebyla v databázi nalezena.");
        }
        FoodSearchResult chosen = hits.get(0);
        foodService.get(chosen.code()); // Uloží potravinu do lokální DB

        LocalDate date = parseDate(actionMap.get("date"), defaultDate);
        MealType mealType = parseMealType(actionMap.get("mealType"), MealType.LUNCH);
        LocalTime time = parseTime(actionMap.get("time"), defaultTimeFor(mealType));
        BigDecimal grams = BigDecimal.valueOf(doubleVal(actionMap.get("amountGrams"), 150.0));

        mealService.create(userId, new CreateMealRequest(date, mealType, time, chosen.code(), grams));
        return chosen.name();
    }

    private String executeReplaceMeal(long userId, LocalDate defaultDate, Map<?, ?> actionMap) {
        long mealId = longVal(actionMap.get("mealId"), -1);
        LocalDate date = parseDate(actionMap.get("date"), defaultDate);
        MealResponse existing = mealService.forDate(userId, date).stream()
                .filter(m -> m.id() == mealId)
                .findFirst()
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                        "Původní jídlo v jídelníčku nenalezeno."));

        String foodQuery = stringVal(actionMap.get("newFoodQuery"), "");
        if (foodQuery.isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "Chybí náhrada potraviny.");
        }
        ProfileResponse profile = profileService.get(userId);
        List<FoodSearchResult> hits = foodService.search(foodQuery, profile.diet().allergies(), 0, 5).items();
        if (hits.isEmpty()) {
            throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                    "Náhradní potravina '" + foodQuery + "' nebyla nalezena.");
        }
        FoodSearchResult chosen = hits.get(0);
        foodService.get(chosen.code());

        double gramsVal = doubleVal(actionMap.get("amountGrams"), existing.amountGrams().doubleValue());
        BigDecimal grams = BigDecimal.valueOf(gramsVal);

        mealService.delete(userId, mealId);
        mealService.create(userId, new CreateMealRequest(
                existing.date(), existing.mealType(), existing.time(), chosen.code(), grams));
        return chosen.name();
    }

    private String buildSystemPrompt(long userId, LocalDate targetDate) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are FitPlanner AI, a helpful Czech fitness and nutrition assistant.\n");
        sb.append("Always answer in Czech in the 'reply' field. Today's date is ").append(LocalDate.now())
                .append(" (weekday ").append(LocalDate.now().getDayOfWeek().getValue()).append("). ")
                .append("The user is currently viewing date ").append(targetDate).append(".\n\n");

        try {
            ProfileResponse profile = profileService.get(userId);
            NutritionTargets targets = nutritionTargetService.forUser(userId);
            sb.append("USER PROFILE & TARGETS:\n");
            sb.append("- Goal: ").append(profile.goals().goal()).append(", Level: ").append(profile.goals().level()).append("\n");
            sb.append("- Diet: ").append(profile.diet().dietType())
                    .append(", Allergies: ").append(profile.diet().allergies())
                    .append(", Avoided: ").append(profile.diet().avoidedFoods())
                    .append(", Preferred proteins: ").append(profile.diet().preferredProteins()).append("\n");
            sb.append("- Daily targets: ").append(targets.kcal()).append(" kcal, Protein ")
                    .append(targets.proteinG()).append("g, Carbs ").append(targets.carbsG())
                    .append("g, Fat ").append(targets.fatG()).append("g\n\n");
        } catch (Exception ignored) {
        }

        sb.append("CURRENT WORKOUT PLAN (weekday: 1=Monday .. 7=Sunday):\n");
        try {
            PlanResponse plan = trainingPlanService.current(userId);
            for (DayResponse day : plan.days()) {
                sb.append("- Day id=").append(day.id()).append(", weekday=").append(day.weekday())
                        .append(", title=\"").append(day.title()).append("\", locked=").append(day.locked()).append("\n");
                for (ExerciseItem ex : day.exercises()) {
                    sb.append("    * itemId=").append(ex.id()).append(", exerciseId=").append(ex.exerciseId())
                            .append(", name=\"").append(ex.name()).append("\", sets=").append(ex.sets())
                            .append(", reps=").append(ex.repsMin()).append("-").append(ex.repsMax())
                            .append(", durationSec=").append(ex.durationSeconds()).append("\n");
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

        sb.append("\n\nRESPONSE FORMAT (strict JSON object):\n");
        sb.append("{\n");
        sb.append("  \"reply\": \"Czech explanation to the user\",\n");
        sb.append("  \"actions\": [\n");
        sb.append("    // Supported action objects (omit or empty array if only answering a question):\n");
        sb.append("    // {\"type\": \"MOVE_WORKOUT\", \"dayId\": 12, \"targetWeekday\": 5, \"title\": \"Optional new title\"}\n");
        sb.append("    // {\"type\": \"ADD_WORKOUT\", \"weekday\": 3, \"title\": \"Upper Body\", \"focus\": \"Chest & Back\"}\n");
        sb.append("    // {\"type\": \"DELETE_WORKOUT\", \"dayId\": 12}\n");
        sb.append("    // {\"type\": \"ADD_EXERCISE\", \"dayId\": 12, \"exerciseId\": 74, \"kind\": \"REPS\", \"sets\": 3, \"repsMin\": 8, \"repsMax\": 12, \"restSeconds\": 60}\n");
        sb.append("    // {\"type\": \"UPDATE_EXERCISE\", \"dayId\": 12, \"itemId\": 55, \"kind\": \"REPS\", \"sets\": 4, \"repsMin\": 10, \"repsMax\": 12, \"restSeconds\": 60}\n");
        sb.append("    // {\"type\": \"REMOVE_EXERCISE\", \"dayId\": 12, \"itemId\": 55}\n");
        sb.append("    // {\"type\": \"ADD_MEAL\", \"date\": \"YYYY-MM-DD\", \"mealType\": \"BREAKFAST|SNACK|LUNCH|DINNER\", \"time\": \"12:30\", \"foodQuery\": \"simple English food name e.g. salmon fillet\", \"amountGrams\": 150}\n");
        sb.append("    // {\"type\": \"REPLACE_MEAL\", \"mealId\": 34, \"date\": \"YYYY-MM-DD\", \"newFoodQuery\": \"simple English food name e.g. tofu\", \"amountGrams\": 150}\n");
        sb.append("    // {\"type\": \"REMOVE_MEAL\", \"mealId\": 34}\n");
        sb.append("  ]\n");
        sb.append("}\n");
        sb.append("Important rules:\n");
        sb.append("- For foodQuery and newFoodQuery, always use simple 1-2 word English search terms (e.g. 'chicken breast', 'oats', 'greek yogurt', 'salmon') because the food database is in English.\n");
        sb.append("- Never modify a workout day with locked=true; explain in Czech that today's workout is already started and locked.\n");
        return sb.toString();
    }

    private static ExerciseKind parseKind(Map<?, ?> map) {
        String raw = stringVal(map.get("kind"), "REPS").toUpperCase();
        return switch (raw) {
            case "TIMED" -> ExerciseKind.TIMED;
            case "CARDIO" -> ExerciseKind.CARDIO;
            default -> ExerciseKind.REPS;
        };
    }

    private static Prescription parsePrescription(Map<?, ?> map, ExerciseKind kind) {
        Integer sets = intObj(map.get("sets"), kind == ExerciseKind.CARDIO ? 1 : 3);
        Integer repsMin = kind == ExerciseKind.REPS ? intObj(map.get("repsMin"), 8) : null;
        Integer repsMax = kind == ExerciseKind.REPS ? intObj(map.get("repsMax"), 12) : null;
        Integer rest = kind == ExerciseKind.CARDIO ? 0 : intObj(map.get("restSeconds"), 60);
        Integer duration = kind == ExerciseKind.REPS ? null : intObj(map.get("durationSeconds"), 60);
        return new Prescription(sets, repsMin, repsMax, rest, duration);
    }

    private static MealType parseMealType(Object val, MealType fallback) {
        if (val == null) return fallback;
        try {
            return MealType.valueOf(val.toString().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static LocalTime defaultTimeFor(MealType type) {
        return switch (type) {
            case BREAKFAST -> LocalTime.of(8, 0);
            case SNACK -> LocalTime.of(10, 30);
            case LUNCH -> LocalTime.of(13, 0);
            case DINNER -> LocalTime.of(19, 0);
        };
    }

    private static LocalDate parseDate(Object val, LocalDate fallback) {
        if (val == null) return fallback;
        try {
            return LocalDate.parse(val.toString().trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static LocalTime parseTime(Object val, LocalTime fallback) {
        if (val == null) return fallback;
        try {
            return LocalTime.parse(val.toString().trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String stringVal(Object val, String fallback) {
        return val == null ? fallback : val.toString();
    }

    private static int intVal(Object val, int fallback) {
        return val instanceof Number n ? n.intValue() : fallback;
    }

    private static Integer intObj(Object val, Integer fallback) {
        return val instanceof Number n ? n.intValue() : fallback;
    }

    private static long longVal(Object val, long fallback) {
        return val instanceof Number n ? n.longValue() : fallback;
    }

    private static double doubleVal(Object val, double fallback) {
        return val instanceof Number n ? n.doubleValue() : fallback;
    }
}