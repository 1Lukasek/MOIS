package cz.fitplanner.meals.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.service.MealPlanCatalog.Food;
import cz.fitplanner.meals.service.MealPlanCatalog.Ingredient;
import cz.fitplanner.meals.service.MealPlanCatalog.Preset;
import cz.fitplanner.meals.service.MealPlanCatalog.Recipe;
import cz.fitplanner.nutrition.dto.NutritionTargets;
import cz.fitplanner.profile.entity.Goal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Builds a deterministic daily menu from curated recipes and a user's nutrition and diet settings. */
@Component
public class MealPlanGenerator {

    private final MealPlanCatalog catalog;

    public MealPlanGenerator(MealPlanCatalog catalog) {
        this.catalog = catalog;
    }

    public record Nutrition(double kcal, double proteinG, double carbsG, double fatG, double fiberG) {
    }

    public record IngredientPortion(String foodId, String name, double grams, Set<String> allergens,
                                    Nutrition nutrition) {
    }

    public record PlannedMeal(int order, MealType mealType, String recipeId, String name,
                              String description, int preparationMinutes,
                              List<IngredientPortion> ingredients, Nutrition nutrition) {
    }

    public record Plan(String presetId, String presetName, LocalDate date, NutritionTargets target,
                       List<PlannedMeal> meals, Nutrition total) {
    }

    public record PresetSummary(String id, String name, String description, Goal goal, String diet,
                                int defaultMealsPerDay) {
    }

    public List<PresetSummary> presets() {
        return catalog.presets().stream()
                .map(p -> new PresetSummary(p.id(), p.name(), p.description(), p.goal(), p.diet(),
                        p.defaultMealsPerDay()))
                .toList();
    }

    public Plan generate(String presetId, Goal goal, String dietType, LocalDate date, NutritionTargets target,
                         Set<String> allergies, Set<String> avoidedFoods) {
        return generate(presetId, goal, dietType, date, target, allergies, avoidedFoods, Set.of(), null);
    }

    public Plan generate(String presetId, Goal goal, String dietType, LocalDate date, NutritionTargets target,
                         Set<String> allergies, Set<String> avoidedFoods, Integer mealsPerDay) {
        return generate(presetId, goal, dietType, date, target, allergies, avoidedFoods, Set.of(), mealsPerDay);
    }

    public Plan generate(String presetId, Goal goal, String dietType, LocalDate date, NutritionTargets target,
                         Set<String> allergies, Set<String> avoidedFoods, Set<String> preferredProteins,
                         Integer mealsPerDay) {
        Preset preset;
        try {
            preset = catalog.preset(presetId);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vybraný preset jídelníčku neexistuje.");
        }
        if (preset.goal() != null && preset.goal() != goal) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Tento preset není určený pro hlavní cíl nastavený ve vašem profilu.");
        }

        Set<String> diets = effectiveDiets(preset.diet(), dietType);
        Set<String> excludedAllergens = normalized(allergies);
        Set<String> avoided = normalized(avoidedFoods);
        Set<String> preferredSources = proteinSources(preferredProteins);
        int mealCount = mealsPerDay == null ? preset.defaultMealsPerDay() : mealsPerDay;
        if (mealCount < 1 || mealCount > 8) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Počet jídel za den musí být 1 až 8.");
        }
        List<MealType> mealTypes = mealTypes(preset, mealCount);
        List<Double> calorieShares = calorieShares(preset, mealTypes);
        List<PlannedMeal> meals = new ArrayList<>();
        Set<String> usedRecipes = new HashSet<>();

        for (int i = 0; i < mealTypes.size(); i++) {
            MealType type = mealTypes.get(i);
            double targetKcal = i == mealTypes.size() - 1
                    ? target.kcal() - meals.stream().mapToDouble(meal -> meal.nutrition().kcal()).sum()
                    : target.kcal() * calorieShares.get(i);
            List<Recipe> candidates = catalog.recipes().stream()
                    .filter(recipe -> recipe.mealType() == type)
                    .filter(recipe -> diets.stream().allMatch(diet -> MealPlanCatalog.supportsDiet(recipe, diet)))
                    .filter(recipe -> recipe.ingredients().stream()
                            .noneMatch(ingredient -> containsAny(ingredient.food().allergens(), excludedAllergens)))
                    .filter(recipe -> recipe.ingredients().stream()
                            .noneMatch(ingredient -> isAvoided(ingredient.food(), avoided)))
                    .toList();
            if (candidates.isEmpty()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Pro preset a omezení ve vašem profilu nelze sestavit jídlo typu "
                                + type.name().toLowerCase(Locale.ROOT) + ".");
            }

            Recipe recipe = choose(candidates, preset, targetKcal, date, i, usedRecipes, preferredSources);
            usedRecipes.add(recipe.id());
            List<IngredientPortion> portions = scaleRecipe(recipe, targetKcal);
            meals.add(new PlannedMeal(i + 1, type, recipe.id(), recipe.name(), recipe.description(),
                    recipe.preparationMinutes(), portions, total(portions)));
        }

        return new Plan(preset.id(), preset.name(), date, target, List.copyOf(meals),
                totalMeals(meals));
    }

    private static List<MealType> mealTypes(Preset preset, int count) {
        if (count == preset.defaultMealsPerDay()) {
            return preset.mealTypes();
        }
        if (count == 1) {
            return List.of(MealType.LUNCH);
        }
        if (count == 2) {
            return List.of(MealType.LUNCH, MealType.DINNER);
        }
        if (count == 3) {
            return List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
        }
        List<MealType> result = new ArrayList<>(List.of(MealType.BREAKFAST, MealType.SNACK, MealType.LUNCH));
        for (int i = 0; i < count - 4; i++) {
            result.add(MealType.SNACK);
        }
        result.add(MealType.DINNER);
        return List.copyOf(result);
    }

    private static List<Double> calorieShares(Preset preset, List<MealType> mealTypes) {
        Map<MealType, Double> defaultShares = new java.util.EnumMap<>(MealType.class);
        Map<MealType, Integer> occurrences = new java.util.EnumMap<>(MealType.class);
        for (int i = 0; i < preset.mealTypes().size(); i++) {
            MealType type = preset.mealTypes().get(i);
            defaultShares.merge(type, preset.calorieShares().get(i), Double::sum);
            occurrences.merge(type, 1, Integer::sum);
        }
        List<Double> shares = mealTypes.stream()
                .map(type -> defaultShares.getOrDefault(type, 0.1) / occurrences.getOrDefault(type, 1))
                .toList();
        double total = shares.stream().mapToDouble(Double::doubleValue).sum();
        return shares.stream().map(share -> share / total).toList();
    }

    private static Recipe choose(List<Recipe> candidates, Preset preset, double targetKcal,
                                 LocalDate date, int mealIndex, Set<String> usedRecipes,
                                 Set<String> preferredSources) {
        List<Recipe> available = candidates.stream().filter(recipe -> !usedRecipes.contains(recipe.id())).toList();
        if (available.isEmpty()) {
            available = candidates;
        }
        List<Recipe> ranked = available.stream()
                .sorted(Comparator.comparingDouble((Recipe recipe) ->
                                score(recipe, preset, targetKcal, preferredSources))
                        .thenComparing(Recipe::id))
                .toList();
        double bestScore = score(ranked.getFirst(), preset, targetKcal, preferredSources);
        double threshold = bestScore + Math.max(30, targetKcal * 0.1);
        List<Recipe> nearBest = ranked.stream()
                .filter(recipe -> score(recipe, preset, targetKcal, preferredSources) <= threshold)
                .toList();
        int selection = Math.floorMod((int) (date.toEpochDay() + mealIndex * 17L), nearBest.size());
        return nearBest.get(selection);
    }

    private static double score(Recipe recipe, Preset preset, double targetKcal, Set<String> preferredSources) {
        return Math.abs(nutrition(recipe).kcal() - targetKcal)
                - (containsAny(recipe.tags(), preset.focusTags()) ? 60 : 0)
                - (recipe.ingredients().stream()
                        .anyMatch(ingredient -> containsAny(ingredient.food().proteinSources(), preferredSources))
                        ? 250 : 0);
    }

    private static IngredientPortion portion(Ingredient ingredient) {
        Food food = ingredient.food();
        double multiplier = ingredient.grams() / 100;
        Nutrition nutrition = new Nutrition(food.kcal() * multiplier, food.protein() * multiplier,
                food.carbs() * multiplier, food.fat() * multiplier, food.fiber() * multiplier);
        return new IngredientPortion(food.id(), food.name(), ingredient.grams(), food.allergens(), nutrition);
    }

    private static List<IngredientPortion> scaleRecipe(Recipe recipe, double targetKcal) {
        Nutrition base = nutrition(recipe);
        if (base.kcal() <= 0 || targetKcal <= 0) {
            return recipe.ingredients().stream().map(MealPlanGenerator::portion).toList();
        }

        double scale = targetKcal / base.kcal();
        List<IngredientPortion> portions = recipe.ingredients().stream()
                .map(ingredient -> scaledPortion(ingredient, scale))
                .toList();

        double correction = targetKcal - total(portions).kcal();
        if (Math.abs(correction) > 0.001) {
            int adjustableIndex = 0;
            double adjustableKcal = -1;
            for (int i = 0; i < portions.size(); i++) {
                if (portions.get(i).nutrition().kcal() > adjustableKcal
                        && recipe.ingredients().get(i).food().kcal() > 0) {
                    adjustableKcal = portions.get(i).nutrition().kcal();
                    adjustableIndex = i;
                }
            }

            Ingredient original = recipe.ingredients().get(adjustableIndex);
            if (original.food().kcal() <= 0) {
                return portions;
            }
            double adjustedGrams = portions.get(adjustableIndex).grams()
                    + correction * 100 / original.food().kcal();
            adjustedGrams = roundGrams(adjustedGrams);
            if (adjustedGrams >= 1) {
                List<IngredientPortion> corrected = new ArrayList<>(portions);
                corrected.set(adjustableIndex, portionAt(original, adjustedGrams));
                return corrected;
            }
        }
        return portions;
    }

    private static IngredientPortion scaledPortion(Ingredient ingredient, double scale) {
        return portionAt(ingredient, roundGrams(ingredient.grams() * scale));
    }

    private static IngredientPortion portionAt(Ingredient ingredient, double grams) {
        Food food = ingredient.food();
        double multiplier = grams / 100;
        Nutrition nutrition = new Nutrition(food.kcal() * multiplier, food.protein() * multiplier,
                food.carbs() * multiplier, food.fat() * multiplier, food.fiber() * multiplier);
        return new IngredientPortion(food.id(), food.name(), grams, food.allergens(), nutrition);
    }

    private static double roundGrams(double grams) {
        return Math.max(1, Math.round(grams * 10) / 10.0);
    }

    private static Nutrition nutrition(Recipe recipe) {
        return total(recipe.ingredients().stream().map(MealPlanGenerator::portion).toList());
    }

    private static Nutrition total(List<IngredientPortion> portions) {
        return new Nutrition(
                portions.stream().mapToDouble(p -> p.nutrition().kcal()).sum(),
                portions.stream().mapToDouble(p -> p.nutrition().proteinG()).sum(),
                portions.stream().mapToDouble(p -> p.nutrition().carbsG()).sum(),
                portions.stream().mapToDouble(p -> p.nutrition().fatG()).sum(),
                portions.stream().mapToDouble(p -> p.nutrition().fiberG()).sum());
    }

    private static Nutrition totalMeals(List<PlannedMeal> meals) {
        return new Nutrition(
                meals.stream().mapToDouble(m -> m.nutrition().kcal()).sum(),
                meals.stream().mapToDouble(m -> m.nutrition().proteinG()).sum(),
                meals.stream().mapToDouble(m -> m.nutrition().carbsG()).sum(),
                meals.stream().mapToDouble(m -> m.nutrition().fatG()).sum(),
                meals.stream().mapToDouble(m -> m.nutrition().fiberG()).sum());
    }

    private static Set<String> effectiveDiets(String presetDiet, String profileDiet) {
        Set<String> diets = new HashSet<>();
        if (!presetDiet.equals("ANY")) {
            diets.add(presetDiet);
        }
        String normalized = profileDiet == null ? "" : profileDiet.toLowerCase(Locale.forLanguageTag("cs"));
        if (normalized.contains("vegan")) {
            diets.add("VEGAN");
        }
        if (normalized.contains("vegetari")) {
            diets.add("VEGETARIAN");
        }
        if (normalized.replace("-", " ").contains("low carb")) {
            diets.add("LOW_CARB");
        }
        return Set.copyOf(diets);
    }

    private static Set<String> proteinSources(Set<String> preferences) {
        if (preferences == null) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String preference : preferences) {
            String value = preference.toLowerCase(Locale.forLanguageTag("cs"));
            if (value.contains("kuřec") || value.contains("chicken")) {
                result.add("CHICKEN");
            } else if (value.contains("ryb") || value.contains("fish")) {
                result.add("FISH");
            } else if (value.contains("hověz") || value.contains("beef")) {
                result.add("BEEF");
            } else if (value.contains("vej") || value.contains("egg")) {
                result.add("EGG");
            } else if (value.contains("mléč") || value.contains("dairy")) {
                result.add("DAIRY");
            } else if (value.contains("luště") || value.contains("legume")) {
                result.add("LEGUMES");
            }
        }
        return Set.copyOf(result);
    }

    private static boolean isAvoided(Food food, Set<String> avoided) {
        String name = food.name().toLowerCase(Locale.forLanguageTag("cs"));
        String category = food.category().toLowerCase(Locale.forLanguageTag("cs"));
        return avoided.stream().anyMatch(value -> name.contains(value) || value.contains(name)
                || category.contains(value) || avoidedAllergen(value, food.allergens()));
    }

    private static boolean avoidedAllergen(String value, Set<String> allergens) {
        String allergen = switch (value) {
            case "laktóza", "mléčné výrobky", "dairy" -> "mléko";
            case "gluten" -> "lepek";
            case "ořechy", "nuts" -> "skořápkové plody";
            case "arašídy", "peanuts" -> "arašídy";
            default -> value;
        };
        return allergens.contains(allergen);
    }

    private static Set<String> normalized(Set<String> values) {
        if (values == null) {
            return Set.of();
        }
        return values.stream().filter(value -> value != null && !value.isBlank())
                .map(value -> value.trim().toLowerCase(Locale.forLanguageTag("cs")))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static boolean containsAny(Set<String> values, Set<String> expected) {
        Set<String> normalizedExpected = expected.stream()
                .map(value -> value.toLowerCase(Locale.forLanguageTag("cs")))
                .collect(java.util.stream.Collectors.toSet());
        return values.stream().map(value -> value.toLowerCase(Locale.forLanguageTag("cs")))
                .anyMatch(normalizedExpected::contains);
    }
}
