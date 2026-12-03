package cz.fitplanner.meals.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.auth.entity.User;
import cz.fitplanner.auth.repository.UserRepository;
import cz.fitplanner.foods.entity.Food;
import cz.fitplanner.foods.repository.FoodRepository;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealEntry;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.repository.MealEntryRepository;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.nutrition.service.NutritionTargetService;
import cz.fitplanner.profile.dto.ProfileDtos.Diet;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.Personal;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.service.ProfileService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MealServiceTest {

    @Mock
    private MealEntryRepository meals;

    @Mock
    private UserRepository users;

    @Mock
    private FoodRepository foods;

    @Mock
    private FoodService foodService;

    @Mock
    private MealPlanGenerator mealPlanGenerator;

    @Mock
    private NutritionTargetService nutritionTargetService;

    @Mock
    private ProfileService profileService;

    @InjectMocks
    private MealService service;

    @Test
    void createsUserMealAndScalesFoodNutritionToPortion() {
        User user = new User();
        Food food = new Food();
        food.setCode("1234567890123");
        food.setName("Kuřecí prsa");
        food.setKcal(165);
        food.setProtein(31);
        food.setCarbs(0);
        food.setFat(4);
        when(users.getReferenceById(7L)).thenReturn(user);
        when(foods.findById(food.getCode())).thenReturn(Optional.of(food));
        when(meals.save(any(MealEntry.class))).thenAnswer(invocation -> {
            MealEntry entry = invocation.getArgument(0);
            entry.setId(12L);
            return entry;
        });

        var response = service.create(7L, new CreateMealRequest(
                LocalDate.of(2026, 11, 30),
                MealType.LUNCH,
                LocalTime.of(12, 30),
                food.getCode(),
                new BigDecimal("50")));

        assertEquals(12L, response.id());
        assertEquals(82.5, response.kcal(), 0.001);
        assertEquals(15.5, response.proteinG(), 0.001);
        assertEquals(2.0, response.fatG(), 0.001);

        ArgumentCaptor<MealEntry> saved = ArgumentCaptor.forClass(MealEntry.class);
        verify(meals).save(saved.capture());
        assertEquals(user, saved.getValue().getUser());
        assertEquals(food, saved.getValue().getFood());
        assertEquals(new BigDecimal("50"), saved.getValue().getAmountGrams());
    }

    @Test
    void returnsCzechFoodNamesForPreviouslySavedMeals() {
        LocalDate date = LocalDate.of(2026, 11, 30);
        Food food = new Food();
        food.setCode("1234567890123");
        food.setName("Oat flakes");
        food.setKcal(370);
        food.setProtein(13);
        food.setCarbs(60);
        food.setFat(7);
        MealEntry meal = new MealEntry();
        meal.setId(5L);
        meal.setFood(food);
        meal.setDate(date);
        meal.setMealType(MealType.BREAKFAST);
        meal.setTime(LocalTime.of(8, 0));
        meal.setAmountGrams(new BigDecimal("100"));
        when(meals.findAllByUser_IdAndDateOrderByTimeAscIdAsc(7L, date)).thenReturn(List.of(meal));
        when(foodService.ensureEnglishName(food)).thenAnswer(invocation -> {
            food.setName("Ovesné vločky");
            return food.getName();
        });

        var response = service.forDate(7L, date);

        assertEquals("Ovesné vločky", response.get(0).foodName());
    }

    @Test
    void appliesGeneratedRecipeAsAUserMealWithRecipeNutrition() {
        long userId = 7L;
        LocalDate date = LocalDate.of(2026, 12, 1);
        NutritionTargets target = new NutritionTargets(2100, 130, 240, 70);
        ProfileResponse profile = new ProfileResponse(
                new Personal("Jan", "Novák", "jan@example.com", null, null, null, null),
                new Goals(Goal.MAINTENANCE, null, null, null, null, Set.of(), false),
                new Diet("Bez omezení", 4, List.of(), List.of("banán"), List.of("Hovězí maso")));
        MealPlanGenerator.Nutrition recipeNutrition = new MealPlanGenerator.Nutrition(400, 30, 40, 15, 5);
        MealPlanGenerator.IngredientPortion ingredient = new MealPlanGenerator.IngredientPortion(
                "beef", "Libové hovězí maso", 200, Set.of(), recipeNutrition);
        MealPlanGenerator.PlannedMeal plannedMeal = new MealPlanGenerator.PlannedMeal(
                1, MealType.LUNCH, "beef_broccoli", "Hovězí s brokolicí",
                "Libové hovězí s brokolicí.", 20, List.of(ingredient), recipeNutrition);
        MealPlanGenerator.Plan plan = new MealPlanGenerator.Plan(
                "balanced", "Vyvážený jídelníček", date, target, List.of(plannedMeal), recipeNutrition);
        when(profileService.get(userId)).thenReturn(profile);
        when(nutritionTargetService.forUser(userId)).thenReturn(target);
        when(mealPlanGenerator.generate("balanced", Goal.MAINTENANCE, "Bez omezení", date, target,
                Set.of(), Set.of("banán"), Set.of("Hovězí maso"), 4)).thenReturn(plan);
        when(users.getReferenceById(userId)).thenReturn(new User());
        when(foods.findById("FITPLAN-beef_broccoli")).thenReturn(Optional.empty());
        when(foods.save(any(Food.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(meals.save(any(MealEntry.class))).thenAnswer(invocation -> {
            MealEntry entry = invocation.getArgument(0);
            entry.setId(99L);
            return entry;
        });

        List<MealResponse> added = service.applyGeneratedPlan(userId,
                new cz.fitplanner.meals.dto.MealDtos.ApplyMealPlanRequest("balanced", date, 4));

        assertEquals(1, added.size());
        ArgumentCaptor<MealEntry> saved = ArgumentCaptor.forClass(MealEntry.class);
        verify(meals).save(saved.capture());
        assertEquals(date, saved.getValue().getDate());
        assertEquals(MealType.LUNCH, saved.getValue().getMealType());
        assertEquals(LocalTime.of(13, 0), saved.getValue().getTime());
        assertEquals(new BigDecimal("200.00"), saved.getValue().getAmountGrams());
        assertEquals(200, saved.getValue().getFood().getKcal(), 0.001);
    }
}
