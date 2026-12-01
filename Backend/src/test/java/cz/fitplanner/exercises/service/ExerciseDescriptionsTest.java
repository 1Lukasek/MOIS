package cz.fitplanner.exercises.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.exercises.service.ExerciseDescriptions.Row;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class ExerciseDescriptionsTest {

    @Test
    void descriptionsFileIsConsistentWithNamesFile() throws IOException {
        List<Row> rows;
        Set<Integer> catalogIds = new HashSet<>();
        try (InputStream in = new ClassPathResource(ExerciseDescriptions.RESOURCE).getInputStream()) {
            rows = ExerciseDescriptions.read(in);
        }
        try (InputStream in = new ClassPathResource(ExerciseNames.RESOURCE).getInputStream()) {
            ExerciseNames.read(in).stream()
                    .filter(row -> !row.czech().isEmpty())
                    .forEach(row -> catalogIds.add(row.id()));
        }

        Set<Integer> ids = new HashSet<>();
        for (Row row : rows) {
            assertTrue(ids.add(row.id()), "duplicate id " + row.id());
            assertTrue(catalogIds.contains(row.id()), "description for an id that is not in the catalog: " + row.id());
            assertFalse(row.text().contains("\r"), "carriage return in " + row.id());
            assertFalse(row.text().contains("\n\n"), "blank line in " + row.id());
        }
    }

    @Test
    void unescapesNewlinesAndBackslashes() {
        assertEquals("a\nb\\c", ExerciseDescriptions.unescape("a\\nb\\\\c"));
    }

    @Test
    void resolveFallsBackToEnglishWhenNotTranslated() {
        ExerciseDescriptions descriptions = new ExerciseDescriptions();
        assertTrue(descriptions.isTranslated(73));
        assertFalse(descriptions.isTranslated(999_999));
        assertEquals("English text", descriptions.resolve(999_999, "English text"));
        assertTrue(descriptions.resolve(73, "English text").startsWith("Lehněte si na lavici"));
    }
}
