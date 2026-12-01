package cz.fitplanner.exercises.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.exercises.service.ExerciseNames.Row;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class ExerciseNamesTest {

    @Test
    void namesFileHasUniqueIdsAndUniqueCzechNames() throws IOException {
        List<Row> rows;
        try (InputStream in = new ClassPathResource(ExerciseNames.RESOURCE).getInputStream()) {
            rows = ExerciseNames.read(in);
        }
        assertTrue(rows.size() > 900, "file should cover the whole Wger catalog");

        Set<Integer> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Row row : rows) {
            assertTrue(ids.add(row.id()), "duplicate id " + row.id());
            if (row.czech().isEmpty()) {
                continue;
            }
            assertTrue(names.add(row.czech().toLowerCase(Locale.ROOT)), "duplicate name " + row.czech());
            assertFalse(row.czech().contains("(Custom)"), "Custom suffix left in " + row.id());
            assertFalse(row.czech().contains("�"), "broken character in " + row.id());
        }
    }

    @Test
    void resolveUsesFileThenCleansEnglishFallback() {
        ExerciseNames names = new ExerciseNames();
        assertEquals("Bench press", names.resolve(73, "Bench Press"));
        assertNull(names.resolve(2700, "Bench Press (Custom)"));
        assertEquals("New Move", names.resolve(999_999, "New Move (Custom):"));
    }
}
