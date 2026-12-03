package cz.fitplanner.foods.service;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Open Food Facts allergen ids (14 EU allergens) to English display names. */
public final class AllergenNames {

    private static final Map<String, String> EN = Map.ofEntries(
            Map.entry("gluten", "gluten"),
            Map.entry("crustaceans", "crustaceans"),
            Map.entry("eggs", "eggs"),
            Map.entry("fish", "fish"),
            Map.entry("peanuts", "peanuts"),
            Map.entry("soybeans", "soybeans"),
            Map.entry("milk", "milk"),
            Map.entry("nuts", "nuts"),
            Map.entry("celery", "celery"),
            Map.entry("mustard", "mustard"),
            Map.entry("sesame-seeds", "sesame seeds"),
            Map.entry("sulphur-dioxide-and-sulphites", "sulphur dioxide and sulphites"),
            Map.entry("lupin", "lupin"),
            Map.entry("molluscs", "molluscs"));

    private AllergenNames() {
    }

    /** All English allergen names a food can have (same strings as stored in food_allergen). */
    public static Set<String> names() {
        return Set.copyOf(EN.values());
    }

    static Optional<String> toTag(String englishName) {
        return EN.entrySet().stream()
                .filter(entry -> entry.getValue().equals(englishName))
                .map(entry -> "en:" + entry.getKey())
                .findFirst();
    }

    /** English name for a tag like "en:milk"; empty for non-English or unknown tags. */
    static Optional<String> toEnglish(String tag) {
        if (tag == null || !tag.startsWith("en:")) {
            return Optional.empty();
        }
        return Optional.ofNullable(EN.get(tag.substring(3)));
    }
}