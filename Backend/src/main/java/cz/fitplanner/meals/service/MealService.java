package cz.fitplanner.meals.service;

import cz.fitplanner.auth.entity.User;
import cz.fitplanner.auth.repository.UserRepository;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.foods.entity.Food;
import cz.fitplanner.foods.repository.FoodRepository;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.ApplyMealPlanRequest;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealEntry;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.repository.MealEntryRepository;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.nutrition.service.NutritionTargetService;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.service.ProfileService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MealService {

    private final MealEntryRepository meals;
    private final UserRepository users;
    private final FoodRepository foods;
    private final FoodService foodService;
    private final MealPlanGenerator mealPlanGenerator;
    private final NutritionTargetService nutritionTargetService;
    private final ProfileService profileService;

    @Transactional
    public List<MealResponse> forDate(long userId, LocalDate date) {
        return meals.findAllByUser_IdAndDateOrderByTimeAscIdAsc(userId, date).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public MealPlanGenerator.Plan generatePlan(long userId, String preset, LocalDate date, Integer mealsPerDay) {
        ProfileResponse profile = profileService.get(userId);
        NutritionTargets target = nutritionTargetService.forUser(userId);
        return mealPlanGenerator.generate(preset, profile.goals().goal(), profile.diet().dietType(), date, target,
                Set.copyOf(profile.diet().allergies()), Set.copyOf(profile.diet().avoidedFoods()),
                Set.copyOf(profile.diet().preferredProteins()),
                mealsPerDay == null ? profile.diet().mealsPerDay() : mealsPerDay);
    }

    @Transactional
    public List<MealResponse> applyGeneratedPlan(long userId, ApplyMealPlanRequest request) {
        MealPlanGenerator.Plan plan = generatePlan(userId, request.preset(), request.date(), request.mealsPerDay());
        var user = users.getReferenceById(userId);
        List<MealResponse> result = new ArrayList<>();
        int snackIndex = 0;

        for (MealPlanGenerator.PlannedMeal planned : plan.meals()) {
            double grams = planned.ingredients().stream().mapToDouble(MealPlanGenerator.IngredientPortion::grams).sum();
            BigDecimal amount = BigDecimal.valueOf(grams).setScale(2, RoundingMode.HALF_UP);
            String code = "FITPLAN-" + planned.recipeId();
            Food food = foods.findById(code).orElseGet(Food::new);
            food.setCode(code);
            food.setName(planned.name());
            food.setNameTranslated(true);
            food.setBrand("FitPlanner");
            food.setQuantity("1 porce");
            food.setKcal(per100g(planned.nutrition().kcal(), amount));
            food.setProtein(per100g(planned.nutrition().proteinG(), amount));
            food.setCarbs(per100g(planned.nutrition().carbsG(), amount));
            food.setFat(per100g(planned.nutrition().fatG(), amount));
            food.setFiber(per100g(planned.nutrition().fiberG(), amount));
            food.setScans(0);
            Set<String> recipeAllergens = planned.ingredients().stream()
                    .flatMap(ingredient -> ingredient.allergens().stream())
                    .collect(Collectors.toCollection(HashSet::new));
            food.getAllergens().clear();
            food.getAllergens().addAll(recipeAllergens);
            food = foods.save(food);

            MealEntry entry = new MealEntry();
            entry.setUser(user);
            entry.setFood(food);
            entry.setDate(request.date());
            entry.setMealType(planned.mealType());
            entry.setTime(timeFor(planned.mealType(), snackIndex));
            if (planned.mealType() == MealType.SNACK) {
                snackIndex++;
            }
            entry.setAmountGrams(amount);
            result.add(toResponse(meals.save(entry)));
        }
        return List.copyOf(result);
    }

    @Transactional
    public MealResponse create(long userId, CreateMealRequest request) {
        User user = users.getReferenceById(userId);
        Food food = foods.findById(request.foodCode())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Potravina nenalezena."));

        MealEntry meal = new MealEntry();
        meal.setUser(user);
        meal.setFood(food);
        meal.setDate(request.date());
        meal.setMealType(request.mealType());
        meal.setTime(request.time());
        meal.setAmountGrams(request.amountGrams());
        return toResponse(meals.save(meal));
    }

    @Transactional
    public void delete(long userId, long mealId) {
        MealEntry meal = meals.findByIdAndUser_Id(mealId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Jídlo nenalezeno."));
        meals.delete(meal);
    }

    private MealResponse toResponse(MealEntry meal) {
        Food food = meal.getFood();
        foodService.ensureEnglishName(food);
        var amount = meal.getAmountGrams();
        return new MealResponse(
                meal.getId(),
                meal.getDate(),
                meal.getMealType(),
                meal.getTime(),
                food.getCode(),
                food.getName(),
                food.getBrand(),
                amount,
                MealNutrition.forPortion(food.getKcal(), amount),
                MealNutrition.forPortion(food.getProtein(), amount),
                MealNutrition.forPortion(food.getCarbs(), amount),
                MealNutrition.forPortion(food.getFat(), amount));
    }

    private static double per100g(double amount, BigDecimal servingGrams) {
        return amount * 100 / servingGrams.doubleValue();
    }

    private static LocalTime timeFor(MealType mealType, int snackIndex) {
        return switch (mealType) {
            case BREAKFAST -> LocalTime.of(8, 0);
            case SNACK -> LocalTime.of(10, 30).plusMinutes(120L * snackIndex);
            case LUNCH -> LocalTime.of(13, 0);
            case DINNER -> LocalTime.of(19, 0);
        };
    }
}
