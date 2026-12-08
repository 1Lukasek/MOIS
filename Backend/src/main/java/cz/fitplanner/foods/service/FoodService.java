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
import cz.fitplanner.meals.service.MealPlanCatalog;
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
    private static final Collator EN_COLLATOR = Collator.getInstance(Locale.ENGLISH);

    private final FoodRepository foods;
    private final OffClient off;
    private final FoodNameTranslator translator;
    private final MealPlanCatalog mealCatalog;

public FoodSearchResponse search(String q, Collection<String> excludeAllergens, int page, int size) {
        Set<String> excluded = knownAllergens(excludeAllergens);
        List<String> excludedTags = excluded.stream()
                .map(AllergenNames::toTag)
                .flatMap(java.util.Optional::stream)
                .toList();
        int normalizedPage = Math.max(page, 0);
        int normalizedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

    List<FoodSearchResult> catalogItems = normalizedPage == 0
            ? mealCatalog.foods().stream()
                    .filter(food -> q == null || q.isBlank()
                            || normalize(food.name()).contains(normalize(q))
                            || normalize(food.category()).contains(normalize(q)))
                    .filter(food -> food.allergens().stream().noneMatch(excluded::contains))
                    .limit(normalizedSize)
                    .map(food -> new FoodSearchResult(
                            "catalog:" + food.id(),
                            food.name(),
                            "Lokální databáze",
                            "100 g"))
                    .toList()
            : List.of();

        SearchResponse response = off.search(q, excludedTags, normalizedPage, normalizedSize);

        List<FoodSearchResult> items = response.hits() == null
                ? List.of()
                : response.hits().stream()
                        .filter(hit -> hit.code() != null && !hit.code().isBlank()
                            && (hasText(hit.nameCs()) || hasText(hit.name()) || hasText(hit.nameEn())))
                        .map(hit -> new FoodSearchResult(
                                hit.code(),
                            localizedName(hit),
                                hit.brands() == null || hit.brands().isEmpty()
                                        ? null : String.join(", ", hit.brands()),
                                hit.quantity()))
                        .toList();

    List<FoodSearchResult> combined = new ArrayList<>(catalogItems);
    combined.addAll(items.stream()
            .filter(item -> catalogItems.stream()
                    .noneMatch(catalog -> normalize(catalog.name()).equals(normalize(item.name()))))
            .limit(normalizedSize)
            .toList());
    if (combined.size() > normalizedSize) {
        combined = combined.subList(0, normalizedSize);
    }

    return new FoodSearchResponse(combined, normalizedPage, normalizedSize,
            catalogItems.size() + response.count());
    }

    @Transactional
    public FoodDto get(String code) {
        Food food = foods.findById(code).orElseGet(() -> fetchAndCache(code));
        ensureCzechName(food);
        return toDto(food);
    }

    @Transactional
    public String ensureCzechName(Food food) {
        if (!food.isNameTranslated() || isEnglishCharactersOnly(food.getName())) {
            food.setNameTranslated(false);
            try {
                List<String> translated = translator.translateToCzech(List.of(food.getName()));
                if (translated.size() == 1 && hasText(translated.get(0))) {
                    food.setName(translated.get(0).trim());
                    food.setNameTranslated(true);
                    foods.save(food);
                }
            } catch (RuntimeException ex) {
                food.setNameTranslated(false);
            }
        }
        return food.getName();
    }

    /** All Czech allergen names a food can have. */
    public List<String> allergens() {
        return AllergenNames.names().stream().sorted(EN_COLLATOR).toList();
    }

    private static Set<String> knownAllergens(Collection<String> values) {
        if (values == null) {
            return Set.of();
        }
        Set<String> result = values.stream()
                .map(v -> v.trim().toLowerCase(Locale.ENGLISH))
                .filter(v -> !v.isEmpty())
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        Set<String> unknown = new TreeSet<>(result);
        unknown.removeAll(AllergenNames.names());
        if (!unknown.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown allergen: " + String.join(", ", unknown) + ".");
        }
        return result;
    }

    private String localizedName(ProductSearchHit hit) {
        if (hasText(hit.nameCs())) return hit.nameCs().trim();
        String candidate;
        if (hasText(hit.nameEn())) {
            candidate = hit.nameEn().trim();
        } else if (hasText(hit.name())) {
            candidate = hit.name().trim();
        } else {
            return "";
        }
        if (!isEnglishCharactersOnly(candidate)) {
            return candidate;
        }
        try {
            List<String> translated = translator.translateToCzech(List.of(candidate));
            if (translated.size() == 1 && hasText(translated.get(0))) {
                return translated.get(0).trim();
            }
        } catch (RuntimeException ignored) {
            // Keep the original name if LibreTranslate is temporarily unavailable.
        }
        return candidate;
    }

    private static String localizedName(ProductDto product) {
        if (hasText(product.nameCs())) return product.nameCs().trim();
        if (hasText(product.name())) return product.name().trim();
        if (hasText(product.nameEn())) return product.nameEn().trim();
        return "";
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.forLanguageTag("cs"));
    }

    private Food fetchAndCache(String code) {
        if (code.startsWith("catalog:")) {
            MealPlanCatalog.Food curated = mealCatalog.food(code.substring("catalog:".length()));
            if (curated == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Potravina nenalezena.");
            }
            Food food = new Food();
            food.setCode(code);
            food.setName(curated.name());
            food.setNameTranslated(true);
            food.setBrand("Lokální databáze");
            food.setQuantity("100 g");
            food.setKcal(curated.kcal());
            food.setProtein(curated.protein());
            food.setCarbs(curated.carbs());
            food.setFat(curated.fat());
            food.setFiber(curated.fiber());
            curated.allergens().forEach(food.getAllergens()::add);
            return foods.save(food);
        }
        ProductDto product = off.getProduct(code);
        if (product == null || !code.equals(product.code())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Food not found.");
        }
        if (!isUsable(product)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Food does not have complete nutritional values for portion calculation.");
        }
        String czechName = localizedName(product);
        Food food = toFood(product, czechName);
        food.setNameTranslated(hasText(product.nameCs())
                || (!isEnglishCharactersOnly(czechName) && hasText(czechName)));
        return foods.save(food);
    }

    private static boolean isUsable(ProductDto product) {
        NutrimentsDto nutrients = product.nutriments();
        return (hasText(product.nameCs()) || hasText(product.nameEn()) || hasText(product.name()))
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
        food.setNameTranslated(false);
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
                f.getAllergens().stream().sorted(EN_COLLATOR).toList());
    }

    private static boolean isEnglishCharactersOnly(String value) {
        return value.trim().matches("^[\\x20-\\x7E\\u2018\\u2019\\u201C\\u201D\\u2013\\u2014\\u00AE\\u2122\\u00B0]+$");
    }
}