package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.service.TemplateCatalog.Setup;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class TemplateCatalogTest {

    private static final String SETUPS = "GYM;1;GYM;Posilovna\nDUMBBELLS;2;3;Jednoručky\nBODYWEIGHT;3;;Vlastní váha\n";
    private static final String TEMPLATES = "FULL_BODY_A/GYM;1;73;MAIN;;CHEST;Bench press\n"
            + "FULL_BODY_A/BODYWEIGHT;1;1551;MAIN;;CHEST;Kliky\n";

    private final TemplateCatalog catalog = new TemplateCatalog();

    @Test
    void curatedFilesAreConsistent() {
        for (int days = 1; days <= 7; days++) {
            for (Goal goal : Goal.values()) {
                TemplateCatalog.Week week = catalog.week(days, goal);
                assertEquals(days, week.days().size(), days + " days, " + goal);
                assertEquals(days, week.weekdays().size(), days + " days, " + goal);
            }
        }
        for (Setup setup : catalog.setups()) {
            for (DayType type : DayType.values()) {
                assertFalse(catalog.slots(type, setup).isEmpty(), type + " has no rows for " + setup.key());
            }
        }
    }

    @Test
    void everyTemplateExerciseIsInTheCatalogNamesFile() throws IOException {
        Set<Integer> included = new HashSet<>();
        try (InputStream in = new ClassPathResource("exercise-names-cs.csv").getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] cols = line.split(";", -1);
                if (!cols[2].isBlank()) {
                    included.add(Integer.parseInt(cols[0].trim()));
                }
            }
        }
        Set<Integer> missing = new HashSet<>(catalog.exerciseIds());
        missing.removeAll(included);
        assertTrue(missing.isEmpty(), "template exercises missing or excluded in exercise-names-cs.csv: " + missing);
    }

    @Test
    void setupIsTheRichestOneTheUserQualifiesFor() {
        assertEquals("GYM", catalog.chooseSetup(true, Set.of()).key());
        assertEquals("GYM", catalog.chooseSetup(true, Set.of(3)).key());
        assertEquals("DUMBBELLS", catalog.chooseSetup(false, Set.of(3, 8)).key());
        assertEquals("BARBELL_CABLE", catalog.chooseSetup(false, Set.of(1, 3, 12)).key());
        assertEquals("BARBELL", catalog.chooseSetup(false, Set.of(1, 3, 8)).key());
        assertEquals("CABLE", catalog.chooseSetup(false, Set.of(3, 12)).key());
        assertEquals("GYM", catalog.chooseSetup(true, Set.of(1, 3, 12)).key());
        assertEquals("BODYWEIGHT", catalog.chooseSetup(false, Set.of(1, 8, 12)).key());
        assertEquals("BODYWEIGHT", catalog.chooseSetup(false, Set.of()).key());
    }

    @Test
    void dayTypeWithoutVariantFallsBackToPoorerSetup() {
        Setup dumbbells = catalog.chooseSetup(false, Set.of(3));
        assertEquals(catalog.variants().get("CARDIO/BODYWEIGHT"), catalog.slots(DayType.CARDIO, dumbbells));
        assertEquals(catalog.variants().get("CHEST_TRICEPS/DUMBBELLS"), catalog.slots(DayType.CHEST_TRICEPS, dumbbells));
    }

    @Test
    void goalSpecificWeekOverridesTheGenericOne() {
        assertEquals(DayType.UPPER, catalog.week(5, Goal.MUSCLE_GAIN).days().getLast());
        assertTrue(catalog.week(5, Goal.WEIGHT_LOSS).days().contains(DayType.CARDIO));
        assertEquals(List.of(DayType.FULL_BODY_A), catalog.week(1, Goal.MUSCLE_GAIN).days());
    }

    @Test
    void rejectsVariantOfUnknownSetup() {
        String message = failure(SETUPS, splits(), "FULL_BODY_A/NOPE;1;73;MAIN;;CHEST;Bench press\n");
        assertTrue(message.contains("training-templates.csv line 1") && message.contains("known setup"), message);
    }

    @Test
    void rejectsPoorestSetupWithoutEveryUsedDayType() {
        String message = failure(SETUPS, splits(), "FULL_BODY_A/GYM;1;73;MAIN;;CHEST;Bench press\n");
        assertTrue(message.contains("missing variant FULL_BODY_A/BODYWEIGHT"), message);
    }

    @Test
    void rejectsLastSetupThatRequiresEquipment() {
        String message = failure("GYM;1;GYM;Posilovna\nDUMBBELLS;2;3;Jednoručky\n", splits(), TEMPLATES);
        assertTrue(message.contains("last setup must require nothing"), message);
    }

    @Test
    void rejectsDuplicateOrderAndRepeatedExercise() {
        String twice = TEMPLATES + "FULL_BODY_A/GYM;1;74;MAIN;;CHEST;Other\n";
        assertTrue(failure(SETUPS, splits(), twice).contains("duplicate order 1"));
        String repeated = TEMPLATES + "FULL_BODY_A/GYM;2;73;ACCESSORY;;CHEST;Bench press\n";
        assertTrue(failure(SETUPS, splits(), repeated).contains("exercise 73 twice"));
    }

    @Test
    void rejectsVariantWithoutMainLiftForBeginners() {
        String templates = "FULL_BODY_A/GYM;1;73;MAIN;INTERMEDIATE;CHEST;Bench press\n"
                + "FULL_BODY_A/BODYWEIGHT;1;1551;MAIN;;CHEST;Kliky\n";
        assertTrue(failure(SETUPS, splits(), templates).contains("needs a MAIN row without min_level"));
    }

    @Test
    void rejectsCardioRoleOutsideCardioDays() {
        String templates = TEMPLATES + "FULL_BODY_A/GYM;2;530;CARDIO;;CARDIO;Běh\n";
        assertTrue(failure(SETUPS, splits(), templates).contains("role CARDIO is for CARDIO days"));
    }

    @Test
    void rejectsWeekWithWrongNumberOfDays() {
        String splits = splits().replace("2;*;1,2;FULL_BODY_A,FULL_BODY_A", "2;*;1,2;FULL_BODY_A");
        assertTrue(failure(SETUPS, splits, TEMPLATES).contains("expected 2 weekdays and 2 day types"));
    }

    @Test
    void rejectsNonIncreasingWeekdays() {
        String splits = splits().replace("2;*;1,2;FULL_BODY_A,FULL_BODY_A", "2;*;2,1;FULL_BODY_A,FULL_BODY_A");
        assertTrue(failure(SETUPS, splits, TEMPLATES).contains("weekdays must be increasing"));
    }

    @Test
    void rejectsMissingGenericWeek() {
        String splits = String.join("\n", splits().lines().filter(l -> !l.startsWith("7;")).toList());
        assertTrue(failure(SETUPS, splits, TEMPLATES).contains("no generic (*) row for 7 days"));
    }

    @Test
    void rejectsLineWithWrongColumnCount() {
        String message = failure(SETUPS, splits(), "FULL_BODY_A/GYM;1;73;MAIN\n");
        assertTrue(message.contains("line 1: expected 7 columns"), message);
    }

    private static String failure(String setups, String splits, String templates) {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new TemplateCatalog(stream(setups), stream(splits), stream(templates)));
        return ex.getMessage();
    }

    /** Valid generic weeks of 1 to 7 days, all FULL_BODY_A. */
    private static String splits() {
        StringBuilder sb = new StringBuilder("# days;goal;weekdays;week\n");
        for (int days = 1; days <= 7; days++) {
            sb.append(days).append(";*;");
            for (int d = 1; d <= days; d++) {
                sb.append(d).append(d < days ? "," : ";");
            }
            for (int d = 1; d <= days; d++) {
                sb.append("FULL_BODY_A").append(d < days ? "," : "\n");
            }
        }
        return sb.toString();
    }

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
