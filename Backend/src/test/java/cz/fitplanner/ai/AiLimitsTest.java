package cz.fitplanner.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.foods.dto.FoodDto;
import cz.fitplanner.meals.service.MealPlanCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which nutrition values per 100 g the assistant believes. */
class AiLimitsTest {

    @Test
    void everyCuratedBasicFoodIsBelieved() {
        List<MealPlanCatalog.Food> foods = new MealPlanCatalog().foods();

        assertTrue(foods.size() >= 30);
        for (MealPlanCatalog.Food food : foods) {
            assertTrue(AiLimits.plausible(dto(food.kcal(), food.protein(), food.carbs(), food.fat())), food.name());
        }
    }

    @ParameterizedTest(name = "{0} kcal, {1} g protein, {2} g carbs, {3} g fat: {4}")
    @CsvSource({
            // values that are real
            "130, 2.7, 28, 0.3, true",
            "884, 0, 0, 100, true",
            "400, 0, 100, 0, true",
            "0, 0, 0, 0, true",
            "25, 0.5, 5.3, 0.1, true",
            // kilojoules in the field of kilocalories
            "1500, 7, 78, 0.6, false",
            // missing energy
            "0, 7, 78, 0.6, false",
            // energy without anything that gives it
            "300, 0, 0, 0, false",
            // more than 900 kcal in 100 g
            "950, 0, 0, 100, false",
            // more than 100 g in 100 g
            "800, 70, 80, 10, false",
            "100, 0, 120, 0, false",
            // below zero
            "-5, 1, 1, 1, false",
            "100, -1, 20, 5, false",
    })
    void believesOnlyValuesThatCanBeReal(double kcal, double protein, double carbs, double fat, boolean believed) {
        assertEquals(believed, AiLimits.plausible(dto(kcal, protein, carbs, fat)));
    }

    @Test
    void doesNotBelieveWhatIsNotANumber() {
        assertFalse(AiLimits.plausible(dto(Double.NaN, 1, 1, 1)));
        assertFalse(AiLimits.plausible(dto(100, Double.NaN, 1, 1)));
        assertFalse(AiLimits.plausible(dto(Double.POSITIVE_INFINITY, 1, 1, 1)));
    }

    private static FoodDto dto(double kcal, double protein, double carbs, double fat) {
        return new FoodDto("1", "Jídlo", null, null, kcal, protein, carbs, fat, null, null, null, null, List.of());
    }
}
