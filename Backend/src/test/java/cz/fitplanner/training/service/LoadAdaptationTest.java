package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import cz.fitplanner.training.dto.TrainingDtos.LoadChange;
import cz.fitplanner.training.dto.TrainingDtos.LoadSuggestion;
import cz.fitplanner.training.entity.Effort;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import java.math.BigDecimal;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Sets are written as reps x kg, "12x" is body weight only. The plan is 3 sets of 8 to 12 unless said otherwise. */
class LoadAdaptationTest {

    @Test
    void allSetsAtTheTopAddAStepAndStartFromTheBottom() {
        LoadSuggestion next = suggest(done(8, "12x60 12x60 13x60"), null);

        assertEquals(LoadChange.INCREASE, next.change());
        assertEquals(LoadAdaptation.STEP_KG, next.stepKg());
        assertEquals("8x62.5 8x62.5 8x62.5", text(next));
    }

    @Test
    void belowTheTopTheWeightStaysAndTheRepsGrow() {
        LoadSuggestion next = suggest(done(8, "12x60 10x60 8x60"), null);

        assertEquals(LoadChange.MORE_REPS, next.change());
        assertNull(next.stepKg());
        assertEquals("12x60 11x60 9x60", text(next));
    }

    @Test
    void aMissIsRetriedAndTheSecondInARowTakesAStepOff() {
        SessionExercise miss = done(8, "9x60 7x60 6x60");

        LoadSuggestion once = suggest(miss, done(8, "10x57.5 10x57.5 10x57.5"));
        LoadSuggestion twice = suggest(miss, done(8, "8x60 8x60 7x60"));

        assertEquals(LoadChange.RETRY, once.change());
        assertEquals("9x60 8x60 8x60", text(once));
        assertEquals(LoadChange.DECREASE, twice.change());
        assertEquals(LoadAdaptation.STEP_KG, twice.stepKg());
        assertEquals("8x57.5 8x57.5 8x57.5", text(twice));
    }

    @Test
    void theWeightGrowsOnlyWithAllThePlannedSets() {
        LoadSuggestion next = suggest(done(8, "12x60"), null);

        assertEquals(LoadChange.ALL_SETS, next.change());
        assertEquals("12x60 12x60 12x60", text(next));
    }

    @Test
    void lighterSetsAreNeitherJudgedNorChanged() {
        LoadSuggestion next = suggest(done(8, "6x20 12x60 12x60 12x60"), null);

        assertEquals(LoadChange.INCREASE, next.change());
        assertEquals("6x20 8x62.5 8x62.5 8x62.5", text(next));
    }

    @Test
    void bodyWeightProgressesByRepsOnly() {
        LoadSuggestion more = suggest(done(8, "14x 12x 10x"), null);
        LoadSuggestion stillMissing = suggest(done(8, "7x 6x 5x"), done(8, "7x 6x 5x"));

        assertEquals(LoadChange.MORE_REPS, more.change());
        assertEquals("15x 13x 11x", text(more));
        assertEquals(LoadChange.RETRY, stillMissing.change());
        assertEquals("8x 8x 8x", text(stillMissing));
    }

    @Test
    void aMissIsJudgedByTheRangeOfThatDay() {
        // Done fine under 6 to 10, now planned 10 to 12: same weight, aim for the new minimum.
        LoadSuggestion next = LoadAdaptation.suggest(done(6, "8x80 8x80 8x80"), null, 3, 10, 12,
                LoadAdaptation.STEP_KG);

        assertEquals(LoadChange.MORE_REPS, next.change());
        assertEquals("10x80 10x80 10x80", text(next));
    }

    @Test
    void theRatingSteersWhatComesNext() {
        String did = "10x40 9x40 8x40";

        LoadSuggestion easy = suggest(rated(Effort.EASY, did), null);
        LoadSuggestion ok = suggest(rated(Effort.OK, did), null);
        LoadSuggestion hard = suggest(rated(Effort.HARD, did), null);
        LoadSuggestion tooHard = suggest(rated(Effort.TOO_HARD, did), null);

        assertEquals(LoadChange.EASY, easy.change());
        assertEquals("8x42.5 8x42.5 8x42.5", text(easy));
        assertEquals(LoadChange.MORE_REPS, ok.change());
        assertEquals("11x40 10x40 9x40", text(ok));
        assertEquals(LoadChange.REPEAT, hard.change());
        assertNull(hard.stepKg());
        assertEquals("10x40 9x40 8x40", text(hard));
        assertEquals(LoadChange.TOO_HARD, tooHard.change());
        assertEquals(LoadAdaptation.STEP_KG, tooHard.stepKg());
        assertEquals("8x37.5 8x37.5 8x37.5", text(tooHard));
    }

    @Test
    void aMissIsNeverCalledEasyAndAHardOneStillCounts() {
        LoadSuggestion easyButMissed = suggest(rated(Effort.EASY, "9x60 7x60 6x60"), null);
        LoadSuggestion hardAndMissedAgain = suggest(rated(Effort.HARD, "9x60 7x60 6x60"), done(8, "8x60 8x60 7x60"));

        assertEquals(LoadChange.RETRY, easyButMissed.change());
        assertEquals("9x60 8x60 8x60", text(easyButMissed));
        assertEquals(LoadChange.DECREASE, hardAndMissedAgain.change());
    }

    @Test
    void bodyWeightIsRatedInReps() {
        LoadSuggestion easy = suggest(rated(Effort.EASY, "14x 12x 10x"), null);
        LoadSuggestion tooHard = suggest(rated(Effort.TOO_HARD, "10x 9x 2x"), null);

        assertEquals("16x 14x 12x", text(easy));
        assertNull(easy.stepKg());
        assertEquals("8x 7x 1x", text(tooHard));
    }

    @Test
    void theRatingMovesTheSecondsOfATimedExercise() {
        assertEquals(40, LoadAdaptation.nextSeconds(30, Effort.EASY));
        assertEquals(35, LoadAdaptation.nextSeconds(30, Effort.OK));
        assertEquals(30, LoadAdaptation.nextSeconds(30, Effort.HARD));
        assertEquals(20, LoadAdaptation.nextSeconds(30, Effort.TOO_HARD));
        assertEquals(30, LoadAdaptation.nextSeconds(30, null), "no answer changes nothing");
        assertEquals(5, LoadAdaptation.nextSeconds(10, Effort.TOO_HARD));
        assertEquals(600, LoadAdaptation.nextSeconds(595, Effort.EASY));
    }

    private static SessionExercise rated(Effort effort, String sets) {
        SessionExercise exercise = done(8, sets);
        exercise.setEffort(effort);
        return exercise;
    }

    private static LoadSuggestion suggest(SessionExercise last, SessionExercise previous) {
        return LoadAdaptation.suggest(last, previous, 3, 8, 12, LoadAdaptation.STEP_KG);
    }

    private static SessionExercise done(int repsMin, String sets) {
        SessionExercise exercise = new SessionExercise();
        exercise.setRepsMin(repsMin);
        for (String item : sets.split(" ")) {
            String[] parts = item.split("x", -1);
            SessionSet set = new SessionSet();
            set.setSetNumber(exercise.getLoggedSets().size() + 1);
            set.setReps(Integer.parseInt(parts[0]));
            set.setWeightKg(parts[1].isEmpty() ? null : new BigDecimal(parts[1]).setScale(2));
            exercise.getLoggedSets().add(set);
        }
        return exercise;
    }

    private static String text(LoadSuggestion suggestion) {
        return suggestion.sets().stream()
                .map(s -> s.reps() + "x" + (s.weightKg() == null ? "" : s.weightKg().stripTrailingZeros().toPlainString()))
                .collect(Collectors.joining(" "));
    }
}
