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
import cz.fitplanner.meals.entity.MealEntry;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.repository.MealEntryRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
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
}
