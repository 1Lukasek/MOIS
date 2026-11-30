package cz.fitplanner.meals.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MealNutritionTest {

    @Test
    void scalesValuesPerHundredGramsToPortion() {
        assertEquals(82.5, MealNutrition.forPortion(165, new BigDecimal("50")), 0.001);
    }

    @Test
    void roundsPortionValuesToOneDecimalPlace() {
        assertEquals(0.3, MealNutrition.forPortion(0.5, new BigDecimal("50")), 0.001);
    }
}
