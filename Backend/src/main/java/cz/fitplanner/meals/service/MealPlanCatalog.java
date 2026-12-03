package cz.fitplanner.meals.service;

import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.profile.entity.Goal;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Curated foods, recipes, recipe ingredients, and meal-plan presets from classpath CSV files. */
@Component
public class MealPlanCatalog {

    static final String FOODS_RESOURCE = "meal-foods.csv";
    static final String RECIPES_RESOURCE = "meal-recipes.csv";
    static final String INGREDIENTS_RESOURCE = "meal-recipe-ingredients.csv";
    static final String PRESETS_RESOURCE = "meal-presets.csv";

    public record Food(String id, String name, String category, double kcal, double protein,
                       double carbs, double fat, double fiber, Set<String> allergens, Set<String> dietTags,
                       Set<String> proteinSources) {
    }

    public record Ingredient(Food food, double grams) {
    }

    public record Recipe(String id, MealType mealType, String name, String description,
                         int preparationMinutes, Set<String> tags, List<Ingredient> ingredients) {
    }

    public record Preset(String id, String name, String description, Goal goal, String diet,
                         int defaultMealsPerDay, List<MealType> mealTypes,
                         List<Double> calorieShares, Set<String> focusTags) {
    }

    private record Line(int number, String[] columns) {
    }

    private final Map<String, Food> foods;
    private final Map<String, Recipe> recipes;
    private final Map<String, Preset> presets;

    public MealPlanCatalog() {
        this(open(FOODS_RESOURCE), open(RECIPES_RESOURCE), open(INGREDIENTS_RESOURCE), open(PRESETS_RESOURCE));
    }

    MealPlanCatalog(InputStream foodsCsv, InputStream recipesCsv, InputStream ingredientsCsv, InputStream presetsCsv) {
        foods = readFoods(foodsCsv);
        Map<String, Recipe> recipeMetadata = readRecipes(recipesCsv);
        recipes = readIngredients(ingredientsCsv, recipeMetadata, foods);
        presets = readPresets(presetsCsv, recipes);
    }

    public List<Preset> presets() {
        return presets.values().stream().sorted(Comparator.comparing(Preset::id)).toList();
    }

    public Preset preset(String id) {
        Preset preset = presets.get(id);
        if (preset == null) {
            throw new IllegalArgumentException("Unknown meal-plan preset: " + id);
        }
        return preset;
    }

    public List<Recipe> recipes() {
        return List.copyOf(recipes.values());
    }

    public List<Food> foods() {
        return List.copyOf(foods.values());
    }

    public Food food(String id) {
        return foods.get(id);
    }

    private static Map<String, Food> readFoods(InputStream in) {
        Map<String, Food> result = new LinkedHashMap<>();
        for (Line line : lines(in, FOODS_RESOURCE, 11)) {
            String[] c = line.columns();
            if (c[0].isBlank() || result.containsKey(c[0])) {
                throw fail(FOODS_RESOURCE, line, "food id must be non-empty and unique");
            }
            Food food = new Food(c[0], required(FOODS_RESOURCE, line, c[1]), required(FOODS_RESOURCE, line, c[2]),
                    decimal(FOODS_RESOURCE, line, c[3]), decimal(FOODS_RESOURCE, line, c[4]),
                    decimal(FOODS_RESOURCE, line, c[5]), decimal(FOODS_RESOURCE, line, c[6]),
                    decimal(FOODS_RESOURCE, line, c[7]), lowerTokens(c[8], "+"), tokens(c[9], "+"),
                    tokens(c[10], "+"));
            if (food.kcal() < 0 || food.protein() < 0 || food.carbs() < 0 || food.fat() < 0 || food.fiber() < 0) {
                throw fail(FOODS_RESOURCE, line, "nutrition values cannot be negative");
            }
            result.put(food.id(), food);
        }
        if (result.isEmpty()) {
            throw new IllegalStateException(FOODS_RESOURCE + ": no foods");
        }
        return Map.copyOf(result);
    }

    private static Map<String, Recipe> readRecipes(InputStream in) {
        Map<String, Recipe> result = new LinkedHashMap<>();
        for (Line line : lines(in, RECIPES_RESOURCE, 6)) {
            String[] c = line.columns();
            if (c[0].isBlank() || result.containsKey(c[0])) {
                throw fail(RECIPES_RESOURCE, line, "recipe id must be non-empty and unique");
            }
            int preparationMinutes = integer(RECIPES_RESOURCE, line, c[4]);
            if (preparationMinutes < 1) {
                throw fail(RECIPES_RESOURCE, line, "preparation_minutes must be positive");
            }
            result.put(c[0], new Recipe(c[0], enumValue(MealType.class, RECIPES_RESOURCE, line, c[1]),
                    required(RECIPES_RESOURCE, line, c[2]), required(RECIPES_RESOURCE, line, c[3]),
                    preparationMinutes, tokens(c[5], "+"), List.of()));
        }
        if (result.isEmpty()) {
            throw new IllegalStateException(RECIPES_RESOURCE + ": no recipes");
        }
        return result;
    }

    private static Map<String, Recipe> readIngredients(InputStream in, Map<String, Recipe> metadata,
                                                        Map<String, Food> foods) {
        Map<String, Map<Integer, Ingredient>> ingredients = new HashMap<>();
        for (Line line : lines(in, INGREDIENTS_RESOURCE, 4)) {
            String[] c = line.columns();
            if (!metadata.containsKey(c[0])) {
                throw fail(INGREDIENTS_RESOURCE, line, "unknown recipe '" + c[0] + "'");
            }
            Food food = foods.get(c[2]);
            if (food == null) {
                throw fail(INGREDIENTS_RESOURCE, line, "unknown food '" + c[2] + "'");
            }
            int order = integer(INGREDIENTS_RESOURCE, line, c[1]);
            double grams = decimal(INGREDIENTS_RESOURCE, line, c[3]);
            if (order < 1 || grams <= 0) {
                throw fail(INGREDIENTS_RESOURCE, line, "order and grams must be positive");
            }
            Ingredient ingredient = new Ingredient(food, grams);
            if (ingredients.computeIfAbsent(c[0], ignored -> new TreeMap<>()).put(order, ingredient) != null) {
                throw fail(INGREDIENTS_RESOURCE, line, "duplicate order " + order + " in " + c[0]);
            }
        }

        Map<String, Recipe> result = new LinkedHashMap<>();
        metadata.forEach((id, recipe) -> {
            List<Ingredient> rows = ingredients.getOrDefault(id, Map.of()).values().stream().toList();
            if (rows.isEmpty()) {
                throw new IllegalStateException(INGREDIENTS_RESOURCE + ": recipe " + id + " has no ingredients");
            }
            result.put(id, new Recipe(recipe.id(), recipe.mealType(), recipe.name(), recipe.description(),
                    recipe.preparationMinutes(), recipe.tags(), rows));
        });
        return Map.copyOf(result);
    }

    private static Map<String, Preset> readPresets(InputStream in, Map<String, Recipe> recipes) {
        Map<String, Preset> result = new LinkedHashMap<>();
        for (Line line : lines(in, PRESETS_RESOURCE, 9)) {
            String[] c = line.columns();
            if (c[0].isBlank() || result.containsKey(c[0])) {
                throw fail(PRESETS_RESOURCE, line, "preset id must be non-empty and unique");
            }
            Goal goal = c[3].equals("*") ? null : enumValue(Goal.class, PRESETS_RESOURCE, line, c[3]);
            String diet = c[4];
            if (!Set.of("ANY", "VEGETARIAN", "VEGAN", "LOW_CARB").contains(diet)) {
                throw fail(PRESETS_RESOURCE, line, "diet must be ANY, VEGETARIAN, VEGAN, or LOW_CARB");
            }
            int mealCount = integer(PRESETS_RESOURCE, line, c[5]);
            List<MealType> mealTypes = new ArrayList<>();
            for (String value : c[6].split(",")) {
                mealTypes.add(enumValue(MealType.class, PRESETS_RESOURCE, line, value.trim()));
            }
            List<Double> shares = new ArrayList<>();
            for (String value : c[7].split(",")) {
                shares.add(decimal(PRESETS_RESOURCE, line, value.trim()));
            }
            if (mealCount < 1 || mealTypes.size() != mealCount || shares.size() != mealCount
                    || shares.stream().anyMatch(share -> share <= 0)
                    || Math.abs(shares.stream().mapToDouble(Double::doubleValue).sum() - 1.0) > 0.001) {
                throw fail(PRESETS_RESOURCE, line, "meal count, meal types, and positive calorie shares must agree and sum to 1");
            }
            if (mealTypes.stream().anyMatch(type -> recipes.values().stream()
                    .noneMatch(recipe -> recipe.mealType() == type && supportsDiet(recipe, diet)))) {
                throw fail(PRESETS_RESOURCE, line, "no compatible recipes for every meal type");
            }
            Preset preset = new Preset(c[0], required(PRESETS_RESOURCE, line, c[1]),
                    required(PRESETS_RESOURCE, line, c[2]), goal, diet, mealCount,
                    List.copyOf(mealTypes), List.copyOf(shares), tokens(c[8], "+"));
            result.put(preset.id(), preset);
        }
        if (result.isEmpty()) {
            throw new IllegalStateException(PRESETS_RESOURCE + ": no presets");
        }
        return Map.copyOf(result);
    }

    static boolean supportsDiet(Recipe recipe, String diet) {
        return switch (diet) {
            case "ANY" -> true;
            case "LOW_CARB" -> recipe.ingredients().stream()
                    .mapToDouble(ingredient -> ingredient.food().carbs() * ingredient.grams() / 100)
                    .sum() <= 30;
            default -> recipe.ingredients().stream()
                    .allMatch(ingredient -> ingredient.food().dietTags().contains(diet));
        };
    }

    private static List<Line> lines(InputStream in, String resource, int columns) {
        List<Line> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String text;
            int number = 0;
            while ((text = reader.readLine()) != null) {
                number++;
                if (number == 1 && text.startsWith("﻿")) {
                    text = text.substring(1);
                }
                if (text.isBlank() || text.startsWith("#")) {
                    continue;
                }
                String[] values = text.split(";", -1);
                if (values.length != columns) {
                    throw fail(resource, new Line(number, values), "expected " + columns + " columns");
                }
                for (int i = 0; i < values.length; i++) {
                    values[i] = values[i].trim();
                }
                result.add(new Line(number, values));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + resource, ex);
        }
        return result;
    }

    private static InputStream open(String resource) {
        try {
            return new ClassPathResource(resource).getInputStream();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read " + resource, ex);
        }
    }

    private static String required(String resource, Line line, String value) {
        if (value.isBlank()) {
            throw fail(resource, line, "required value is blank");
        }
        return value;
    }

    private static double decimal(String resource, Line line, String value) {
        try {
            double parsed = Double.parseDouble(value);
            if (!Double.isFinite(parsed)) {
                throw fail(resource, line, "'" + value + "' is not a finite number");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw fail(resource, line, "'" + value + "' is not a number");
        }
    }

    private static int integer(String resource, Line line, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw fail(resource, line, "'" + value + "' is not an integer");
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String resource, Line line, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw fail(resource, line, "'" + value + "' is not a " + type.getSimpleName());
        }
    }

    private static Set<String> tokens(String value, String separator) {
        if (value.isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String token : value.split(java.util.regex.Pattern.quote(separator))) {
            String normalized = token.trim().toUpperCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
                result.add(normalized);
            }
        }
        return Set.copyOf(result);
    }

    private static Set<String> lowerTokens(String value, String separator) {
        if (value.isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String token : value.split(java.util.regex.Pattern.quote(separator))) {
            String normalized = token.trim().toLowerCase(Locale.forLanguageTag("cs"));
            if (!normalized.isEmpty()) {
                result.add(normalized);
            }
        }
        return Set.copyOf(result);
    }

    private static IllegalStateException fail(String resource, Line line, String message) {
        return new IllegalStateException(resource + " line " + line.number() + ": " + message);
    }
}
