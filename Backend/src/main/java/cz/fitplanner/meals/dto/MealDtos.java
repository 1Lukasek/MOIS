package cz.fitplanner.meals.dto;

import cz.fitplanner.meals.entity.MealType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public final class MealDtos {

    private MealDtos() {
    }

    public record CreateMealRequest(
            @NotNull LocalDate date,
            @NotNull MealType mealType,
            @NotNull LocalTime time,
            @NotBlank @Size(max = 64) String foodCode,
            @NotNull @DecimalMin("1.00") @DecimalMax("5000.00") BigDecimal amountGrams) {
    }

    public record ApplyMealPlanRequest(
            @NotBlank @Size(max = 64) String preset,
            @NotNull LocalDate date,
            @Min(1) @Max(8) Integer mealsPerDay) {
    }

    public record MealResponse(
            long id,
            LocalDate date,
            MealType mealType,
            LocalTime time,
            String foodCode,
            String foodName,
            String brand,
            BigDecimal amountGrams,
            double kcal,
            double proteinG,
            double carbsG,
            double fatG) {
    }
}
