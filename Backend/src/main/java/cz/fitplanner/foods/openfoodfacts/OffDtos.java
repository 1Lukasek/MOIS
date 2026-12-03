package cz.fitplanner.foods.openfoodfacts;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Open Food Facts search response shapes (only fields we use). */
public final class OffDtos {

    private OffDtos() {
    }

    public record SearchResponse(List<ProductSearchHit> hits, int page,
                                 @JsonProperty("page_count") int pageCount,
                                 long count) {
    }

    public record ProductSearchHit(String code,
                                   @JsonProperty("product_name") String name,
                                   @JsonProperty("product_name_en") String nameEn,
                                   @JsonProperty("product_name_cs") String nameCs,
                                   List<String> brands,
                                   String quantity) {
        public ProductSearchHit(String code, String name, String nameEn, List<String> brands, String quantity) {
            this(code, name, nameEn, null, brands, quantity);
        }
    }

    public record ProductResponse(int status, ProductDto product) {
    }

    public record ProductDto(String code,
                             @JsonProperty("product_name") String name,
                             @JsonProperty("product_name_en") String nameEn,
                             @JsonProperty("product_name_cs") String nameCs,
                             String brands,
                             String quantity,
                             @JsonProperty("allergens_tags") List<String> allergens,
                             @JsonProperty("unique_scans_n") Integer scans,
                             NutrimentsDto nutriments) {
        public ProductDto(String code, String name, String nameEn, String brands, String quantity,
                          List<String> allergens, Integer scans, NutrimentsDto nutriments) {
            this(code, name, nameEn, null, brands, quantity, allergens, scans, nutriments);
        }
    }

    public record NutrimentsDto(@JsonProperty("energy-kcal_100g") Double kcal,
                                @JsonProperty("proteins_100g") Double protein,
                                @JsonProperty("carbohydrates_100g") Double carbs,
                                @JsonProperty("fat_100g") Double fat,
                                @JsonProperty("saturated-fat_100g") Double saturatedFat,
                                @JsonProperty("sugars_100g") Double sugars,
                                @JsonProperty("fiber_100g") Double fiber,
                                @JsonProperty("salt_100g") Double salt) {
    }
}