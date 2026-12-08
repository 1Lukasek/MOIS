package cz.fitplanner.foods.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.foods.entity.Food;
import cz.fitplanner.foods.openfoodfacts.OffClient;
import cz.fitplanner.foods.openfoodfacts.OffDtos.ProductSearchHit;
import cz.fitplanner.foods.openfoodfacts.OffDtos.SearchResponse;
import cz.fitplanner.foods.repository.FoodRepository;
import cz.fitplanner.meals.service.MealPlanCatalog;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FoodServiceTest {

    @Mock
    private FoodRepository foods;

    @Mock
    private OffClient off;

    @Mock
    private FoodNameTranslator translator;

    @Mock
    private MealPlanCatalog mealCatalog;

    @InjectMocks
    private FoodService service;

    @Test
    void searchPrefersCzechOpenFoodFactsNames() {
        when(mealCatalog.foods()).thenReturn(List.of());
        when(translator.translateToCzech(List.of("Chocolate spread")))
                .thenReturn(List.of("Čokoládová pomazánka"));
        when(off.search(null, List.of(), 0, 20)).thenReturn(new SearchResponse(List.of(
                new ProductSearchHit("111", "English title", "Czech title", "Český název", List.of(), null),
                new ProductSearchHit("222", "Chocolate spread", "", List.of(), null)),
                1, 1, 2));

        var response = service.search(null, null, 0, 20);

        assertEquals(List.of("Český název", "Čokoládová pomazánka"),
                response.items().stream().map(item -> item.name()).toList());
    }

    @Test
    void translatesPreviouslyCachedNamesOnce() {
        Food food = new Food();
        food.setCode("123");
        food.setName("Oat flakes");
        when(foods.findById("123")).thenReturn(Optional.of(food));
        when(translator.translateToCzech(List.of("Oat flakes")))
                .thenReturn(List.of("Ovesné vločky"));
        when(foods.save(food)).thenReturn(food);

        var result = service.get("123");

        assertEquals("Ovesné vločky", result.name());
        verify(foods).save(food);
    }
}
