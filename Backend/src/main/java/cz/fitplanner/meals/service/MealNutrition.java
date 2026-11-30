package cz.fitplanner.meals.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MealNutrition {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private MealNutrition() {
    }

    public static double forPortion(double per100Grams, BigDecimal amountGrams) {
        return BigDecimal.valueOf(per100Grams)
                .multiply(amountGrams)
                .divide(HUNDRED, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
