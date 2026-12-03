package cz.fitplanner.meals.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.meals.service.MealPlanCatalog.Preset;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.profile.entity.Goal;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MealPlanCatalogTest {

    private final MealPlanCatalog catalog = new MealPlanCatalog();
    private final MealPlanGenerator generator = new MealPlanGenerator(catalog);

    @Test
    void curatedPresetsHaveRecipesForEveryMealType() {
        assertTrue(catalog.presets().size() >= 5);
        for (Preset preset : catalog.presets()) {
            assertEquals(preset.defaultMealsPerDay(), preset.mealTypes().size());
            assertEquals(preset.defaultMealsPerDay(), preset.calorieShares().size());
            assertEquals(1.0, preset.calorieShares().stream().mapToDouble(Double::doubleValue).sum(), 0.001);
            assertTrue(catalog.recipes().stream().anyMatch(recipe ->
                    recipe.mealType() == preset.mealTypes().getFirst()));
        }
        assertTrue(catalog.recipes().stream().allMatch(recipe -> !recipe.ingredients().isEmpty()));
    }

    @Test
    void generatedPlanHonorsProfileDietAllergensAndAvoidedFoods() {
        var plan = generator.generate("balanced", Goal.MAINTENANCE, "Bez omezení",
                LocalDate.of(2026, 12, 1), new NutritionTargets(2100, 130, 240, 70),
                Set.of("mléko"), Set.of("banán"));

        assertEquals(4, plan.meals().size());
        assertTrue(plan.meals().stream().flatMap(meal -> meal.ingredients().stream())
                .noneMatch(ingredient -> ingredient.foodId().equals("milk")
                        || ingredient.foodId().equals("greek_yogurt")
                        || ingredient.foodId().equals("skyr")
                        || ingredient.foodId().equals("banana")));
        assertEquals(plan.meals().stream().mapToDouble(meal -> meal.nutrition().kcal()).sum(),
                plan.total().kcal(), 0.001);
    }

    @Test
    void veganPresetDoesNotIncludeAnimalProducts() {
        var plan = generator.generate("vegan", Goal.MAINTENANCE, "Bez omezení",
                LocalDate.of(2026, 12, 1), new NutritionTargets(2000, 100, 250, 65), Set.of(), Set.of());

        assertTrue(plan.meals().stream().flatMap(meal -> meal.ingredients().stream())
                .allMatch(ingredient -> !Set.of("milk", "greek_yogurt", "skyr", "egg", "cottage", "chicken", "salmon")
                        .contains(ingredient.foodId())));
        assertFalse(plan.meals().isEmpty());
    }

    @Test
    void requestedMealCountOverridesPresetDefault() {
        var plan = generator.generate("balanced", Goal.MAINTENANCE, "Bez omezení",
                LocalDate.of(2026, 12, 1), new NutritionTargets(2100, 130, 240, 70),
                Set.of(), Set.of(), 6);

        assertEquals(6, plan.meals().size());
        assertEquals(2100, plan.total().kcal(), 0.1);
        assertTrue(plan.meals().stream().allMatch(meal ->
                meal.nutrition().kcal() > 150 && meal.ingredients().stream().allMatch(ingredient -> ingredient.grams() >= 1)));
        assertTrue(plan.meals().stream().mapToDouble(meal -> meal.nutrition().kcal()).sum() >= 2099);
        assertTrue(plan.meals().stream().mapToDouble(meal -> meal.nutrition().kcal()).sum() <= 2101);
    }

    @Test
    void scaledPortionsMatchCalorieTargetsForSingleAndManyMeals() {
        NutritionTargets target = new NutritionTargets(2400, 150, 280, 75);
        for (int mealCount : new int[]{1, 3, 5, 8}) {
            var plan = generator.generate("balanced", Goal.MAINTENANCE, "Bez omezení",
                    LocalDate.of(2026, 12, 1), target, Set.of(), Set.of(), mealCount);

            assertEquals(mealCount, plan.meals().size());
            assertEquals(target.kcal(), plan.total().kcal(), 1.0);
            assertTrue(plan.meals().stream().allMatch(meal -> meal.nutrition().kcal() > 0));
        }
    }

    @Test
    void lowCarbProfileFiltersRecipesForEveryMeal() {
        var plan = generator.generate("balanced", Goal.MAINTENANCE, "Low carb",
                LocalDate.of(2026, 12, 1), new NutritionTargets(2100, 130, 240, 70),
                Set.of(), Set.of());

        assertTrue(plan.meals().stream().allMatch(meal -> meal.nutrition().carbsG() <= 30));
    }

    @Test
    void preferredProteinSourceInfluencesRecipeSelection() {
        var plan = generator.generate("balanced", Goal.MAINTENANCE, "Bez omezení",
                LocalDate.of(2026, 12, 1), new NutritionTargets(2100, 130, 240, 70),
                Set.of(), Set.of(), Set.of("Hovězí maso"), 4);

        assertTrue(plan.meals().stream().flatMap(meal -> meal.ingredients().stream())
                .anyMatch(ingredient -> ingredient.foodId().equals("beef")));
    }
}
