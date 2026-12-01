package cz.fitplanner.meals.service;

import cz.fitplanner.auth.entity.User;
import cz.fitplanner.auth.repository.UserRepository;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.foods.entity.Food;
import cz.fitplanner.foods.repository.FoodRepository;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealEntry;
import cz.fitplanner.meals.repository.MealEntryRepository;
import java.time.LocalDate;
import java.util.List;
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

    @Transactional
    public List<MealResponse> forDate(long userId, LocalDate date) {
        return meals.findAllByUser_IdAndDateOrderByTimeAscIdAsc(userId, date).stream()
                .map(this::toResponse)
                .toList();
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
}
