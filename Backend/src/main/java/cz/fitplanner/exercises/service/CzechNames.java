package cz.fitplanner.exercises.service;

import cz.fitplanner.exercises.wger.WgerDtos.MuscleDto;
import cz.fitplanner.exercises.wger.WgerDtos.NamedDto;
import java.util.Map;
import java.util.TreeMap;

/**
 * Czech names of Wger categories, equipment and muscles, by Wger id, applied once at sync time
 * (the database stores only the Czech version). Wger returns them in English (muscles in Latin).
 * Names follow how Czech fitness sites call things, not literal translation: groups in plural
 * (Prsní svaly), gym terms (Hamstringy, Kvadriceps, SZ tyč). Unknown ids (new Wger data) fall
 * back to the Wger name.
 */
final class CzechNames {

    private static final Map<Integer, String> CATEGORIES = Map.ofEntries(
            Map.entry(8, "Paže"),
            Map.entry(9, "Nohy"),
            Map.entry(10, "Břicho"),
            Map.entry(11, "Prsa"),
            Map.entry(12, "Záda"),
            Map.entry(13, "Ramena"),
            Map.entry(14, "Lýtka"),
            Map.entry(15, "Kardio"));

    private static final Map<Integer, String> EQUIPMENT = Map.ofEntries(
            Map.entry(1, "Velká činka"),
            Map.entry(2, "SZ tyč"),
            Map.entry(3, "Jednoručky"),
            Map.entry(4, "Podložka"),
            Map.entry(5, "Fitball"),
            Map.entry(6, "Hrazda"),
            Map.entry(7, "Vlastní váha"),
            Map.entry(8, "Lavice"),
            Map.entry(9, "Šikmá lavice"),
            Map.entry(10, "Kettlebell"),
            Map.entry(11, "Odporová guma"),
            Map.entry(12, "Kladka"));

    private static final Map<Integer, String> MUSCLES = Map.ofEntries(
            Map.entry(1, "Biceps"),
            Map.entry(2, "Přední delty"),
            Map.entry(3, "Serratus"),
            Map.entry(4, "Prsní svaly"),
            Map.entry(5, "Triceps"),
            Map.entry(6, "Břišní svaly"),
            Map.entry(7, "Lýtka"),
            Map.entry(8, "Hýždě"),
            Map.entry(9, "Trapézy"),
            Map.entry(10, "Kvadriceps"),
            Map.entry(11, "Hamstringy"),
            Map.entry(12, "Široký sval zádový"),
            Map.entry(13, "Brachialis"),
            Map.entry(14, "Šikmé břišní svaly"),
            Map.entry(15, "Soleus"));

    private CzechNames() {
    }

    /** Changes when any label changes, so stored rows are rebuilt (maps are sorted: Map.of order varies). */
    static String fingerprint() {
        return CatalogFingerprint.of(
                new TreeMap<>(CATEGORIES).toString(),
                new TreeMap<>(EQUIPMENT).toString(),
                new TreeMap<>(MUSCLES).toString());
    }

    static String category(NamedDto c) {
        return CATEGORIES.getOrDefault(c.id(), c.name());
    }

    static String equipment(NamedDto e) {
        return EQUIPMENT.getOrDefault(e.id(), e.name());
    }

    static String muscle(MuscleDto m) {
        String fallback = m.nameEn() != null && !m.nameEn().isBlank() ? m.nameEn() : m.name();
        return MUSCLES.getOrDefault(m.id(), fallback);
    }
}
