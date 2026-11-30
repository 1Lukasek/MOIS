package cz.fitplanner.foods.dto;

import java.util.List;

public record FoodSearchResponse(List<FoodSearchResult> items, int page, int size, long total) {

    public record FoodSearchResult(String code, String name, String brand, String quantity) {
    }
}
