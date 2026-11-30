package cz.fitplanner.foods.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.foods.dto.FoodDto;
import cz.fitplanner.foods.dto.FoodSearchResponse;
import cz.fitplanner.foods.dto.FoodSearchResponse.FoodSearchResult;
import cz.fitplanner.foods.entity.Food;
import cz.fitplanner.foods.openfoodfacts.OffClient;
import cz.fitplanner.foods.openfoodfacts.OffDtos.NutrimentsDto;
import cz.fitplanner.foods.openfoodfacts.OffDtos.ProductDto;
import cz.fitplanner.foods.openfoodfacts.OffDtos.ProductSearchHit;
import cz.fitplanner.foods.openfoodfacts.OffDtos.SearchResponse;
import cz.fitplanner.foods.repository.FoodRepository;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FoodService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Locale CS = Locale.forLanguageTag("cs");
    private static final Collator CZ_COLLATOR = Collator.getInstance(CS);

    private final FoodRepository foods;
    private final OffClient off;
    private final FoodNameTranslator translator;

    public FoodSearchResponse search(String q, Collection<String> excludeAllergens, int page, int size) {
        Set<String> excluded = knownAllergens(excludeAllergens);
        List<String> excludedTags = excluded.stream()
                .map(AllergenNames::toTag)
                .flatMap(java.util.Optional::stream)
                .toList();
        int normalizedPage = Math.max(page, 0);
        int normalizedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        SearchResponse response = off.search(q, excludedTags, normalizedPage, normalizedSize);
        List<ProductSearchHit> hits = response.hits() == null
                ? List.of()
                : response.hits().stream()
                        .filter(hit -> hit.code() != null && !hit.code().isBlank()
                                && (hasText(hit.nameCs()) || hasText(hit.name())))
                        .toList();
        List<String> sourceNames = hits.stream()
                .map(hit -> hasText(hit.nameCs()) ? hit.nameCs().trim() : hit.name().trim())
                .toList();
        List<String> translatedNames = translator.translateToCzech(sourceNames);
        List<FoodSearchResult> items = new ArrayList<>(hits.size());
        for (int i = 0; i < hits.size(); i++) {
            ProductSearchHit hit = hits.get(i);
            items.add(new FoodSearchResult(
                    hit.code(),
                    translatedNames.get(i),
                    hit.brands() == null || hit.brands().isEmpty()
                            ? null : String.join(", ", hit.brands()),
                    hit.quantity()));
        }
        return new FoodSearchResponse(items, normalizedPage, normalizedSize, response.count());
    }

    @Transactional
    public FoodDto get(String code) {
        Food food = foods.findById(code).orElseGet(() -> fetchAndCache(code));
        ensureCzechName(food);
        return toDto(food);
    }

    @Transactional
    public String ensureCzechName(Food food) {
        if (!food.isNameTranslated()) {
            food.setName(translator.translateToCzech(List.of(food.getName())).get(0));
            food.setNameTranslated(true);
            foods.save(food);
        }
        return food.getName();
    }

    /** All Czech allergen names a food can have. */
    public List<String> allergens() {
        return AllergenNames.names().stream().sorted(CZ_COLLATOR).toList();
    }

    private static Set<String> knownAllergens(Collection<String> values) {
        if (values == null) {
            return Set.of();
        }
        Set<String> result = values.stream()
                .map(v -> v.trim().toLowerCase(CS))
                .filter(v -> !v.isEmpty())
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        Set<String> unknown = new TreeSet<>(result);
        unknown.removeAll(AllergenNames.names());
        if (!unknown.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Neznámý alergen: " + String.join(", ", unknown) + ".");
        }
        return result;
    }

    private Food fetchAndCache(String code) {
        ProductDto product = off.getProduct(code);
        if (product == null || !code.equals(product.code())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Potravina nenalezena.");
        }
        if (!isUsable(product)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Potravina nemá úplné nutriční hodnoty pro výpočet porce.");
        }
        String sourceName = hasText(product.nameCs())
                ? product.nameCs().trim()
                : product.name().trim();
        String czechName = translator.translateToCzech(List.of(sourceName)).get(0);
        Food food = toFood(product, czechName);
        return foods.save(food);
    }

    private static boolean isUsable(ProductDto product) {
        NutrimentsDto nutrients = product.nutriments();
        return (hasText(product.nameCs()) || hasText(product.name()))
                && nutrients != null
                && valid(nutrients.kcal())
                && valid(nutrients.protein())
                && valid(nutrients.carbs())
                && valid(nutrients.fat());
    }

    private static boolean valid(Double value) {
        return value != null && Double.isFinite(value) && value >= 0;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static Food toFood(ProductDto product, String name) {
        NutrimentsDto nutrients = product.nutriments();
        Food food = new Food();
        food.setCode(product.code());
        food.setName(name);
        food.setNameTranslated(true);
        food.setBrand(product.brands());
        food.setQuantity(product.quantity());
        food.setKcal(nutrients.kcal());
        food.setProtein(nutrients.protein());
        food.setCarbs(nutrients.carbs());
        food.setFat(nutrients.fat());
        food.setSaturatedFat(nutrients.saturatedFat());
        food.setSugars(nutrients.sugars());
        food.setFiber(nutrients.fiber());
        food.setSalt(nutrients.salt());
        food.setScans(product.scans() == null ? 0 : product.scans());
        if (product.allergens() != null) {
            product.allergens().stream()
                    .map(AllergenNames::toCzech)
                    .flatMap(java.util.Optional::stream)
                    .forEach(food.getAllergens()::add);
        }
        return food;
    }

    private static FoodDto toDto(Food f) {
        return new FoodDto(f.getCode(), f.getName(), f.getBrand(), f.getQuantity(),
                f.getKcal(), f.getProtein(), f.getCarbs(), f.getFat(),
                f.getSaturatedFat(), f.getSugars(), f.getFiber(), f.getSalt(),
                f.getAllergens().stream().sorted(CZ_COLLATOR).toList());
    }
}
