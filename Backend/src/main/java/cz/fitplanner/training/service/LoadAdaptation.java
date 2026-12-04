package cz.fitplanner.training.service;

import cz.fitplanner.training.dto.TrainingDtos.LoadChange;
import cz.fitplanner.training.dto.TrainingDtos.LoadSuggestion;
import cz.fitplanner.training.dto.TrainingDtos.LoggedSet;
import cz.fitplanner.training.entity.Effort;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Double progression: the weight stays and the reps grow until every set reaches the top of the rep range, then the
 * weight goes up a step and the reps start from the bottom. How hard the user found it steers that: easy takes the
 * step right away, hard repeats the same, too hard takes a step off. Two times in a row below the minimum take a step
 * off too. Only the sets at the heaviest weight are judged and changed, lighter (warm-up) sets are carried over. With
 * body weight only the reps change. Nothing is stored: it is worked out from the logged sets.
 */
final class LoadAdaptation {

    static final BigDecimal STEP_KG = new BigDecimal("2.5");
    static final BigDecimal DUMBBELL_STEP_KG = new BigDecimal("2");
    /** Reps more after an easy, fewer after a too hard exercise where the weight can't change. */
    private static final int REPS_STEP = 2;
    private static final int MAX_REPS = 100;
    private static final int MAX_SETS = 20;
    private static final int MIN_SECONDS = 5;
    private static final int MAX_SECONDS = 600;

    private LoadAdaptation() {
    }

    /** Timed exercises have no reps or weight to judge, so only the rating moves the seconds of a set. */
    static int nextSeconds(int seconds, Effort effort) {
        int change = effort == null ? 0 : switch (effort) {
            case EASY -> 10;
            case OK -> 5;
            case HARD -> 0;
            case TOO_HARD -> -10;
        };
        return Math.clamp(seconds + change, MIN_SECONDS, Math.max(seconds, MAX_SECONDS));
    }

    /**
     * last and previous are the two latest times the exercise was logged (previous may be null); plannedSets, repsMin
     * and repsMax are what is planned now.
     */
    static LoadSuggestion suggest(SessionExercise last, SessionExercise previous, int plannedSets, int repsMin,
                                  int repsMax, BigDecimal stepKg) {
        List<SessionSet> logged = last.getLoggedSets().stream()
                .sorted(Comparator.comparingInt(SessionSet::getSetNumber))
                .toList();
        BigDecimal top = topWeight(logged);
        boolean weighted = top.signum() > 0;
        LoadChange change = change(last, previous, plannedSets, repsMax);
        // The weight only goes down while something is left of it.
        boolean canLower = top.compareTo(stepKg) > 0;
        if (change == LoadChange.DECREASE && !canLower) {
            change = LoadChange.RETRY;
        }
        boolean up = weighted && (change == LoadChange.INCREASE || change == LoadChange.EASY);
        boolean down = canLower && (change == LoadChange.DECREASE || change == LoadChange.TOO_HARD);

        List<LoggedSet> next = new ArrayList<>();
        LoggedSet working = null;
        for (SessionSet set : logged) {
            boolean atTop = weight(set).compareTo(top) == 0;
            int reps = set.getReps();
            BigDecimal weightKg = set.getWeightKg();
            if (atTop && (up || down)) {
                weightKg = up ? top.add(stepKg) : top.subtract(stepKg);
                reps = repsMin;
            } else if (atTop) {
                reps = switch (change) {
                    case MORE_REPS -> Math.max(repsMin, Math.min(reps + 1, weighted ? repsMax : MAX_REPS));
                    case RETRY -> Math.max(reps, repsMin);
                    case EASY -> Math.min(MAX_REPS, Math.max(repsMin, reps + REPS_STEP));
                    case TOO_HARD -> Math.max(1, reps - REPS_STEP);
                    case INCREASE, ALL_SETS, REPEAT, DECREASE -> reps;
                };
            } else if (down && weightKg != null) {
                weightKg = weightKg.min(top.subtract(stepKg));
            }
            LoggedSet suggested = new LoggedSet(next.size() + 1, reps, weightKg);
            next.add(suggested);
            if (atTop) {
                working = suggested;
            }
        }
        while (working != null && next.size() < Math.min(plannedSets, MAX_SETS)) {
            next.add(new LoggedSet(next.size() + 1, working.reps(), working.weightKg()));
        }
        return new LoadSuggestion(change, up || down ? stepKg : null, next);
    }

    private static LoadChange change(SessionExercise last, SessionExercise previous, int plannedSets, int repsMax) {
        Effort effort = last.getEffort();
        if (effort == Effort.TOO_HARD) {
            return LoadChange.TOO_HARD;
        }
        // Missed reps outweigh an "easy": the weight never goes up on a missed minimum.
        if (missed(last)) {
            return previous != null && missed(previous) ? LoadChange.DECREASE : LoadChange.RETRY;
        }
        if (effort == Effort.EASY) {
            return LoadChange.EASY;
        }
        if (effort == Effort.HARD) {
            return LoadChange.REPEAT;
        }
        BigDecimal top = topWeight(last.getLoggedSets());
        boolean allAtTop = last.getLoggedSets().stream()
                .filter(s -> weight(s).compareTo(top) == 0)
                .allMatch(s -> s.getReps() >= repsMax);
        if (top.signum() == 0 || !allAtTop) {
            return LoadChange.MORE_REPS;
        }
        return last.getLoggedSets().size() >= plannedSets ? LoadChange.INCREASE : LoadChange.ALL_SETS;
    }

    /** A set at the heaviest weight stayed below the minimum reps planned that day. */
    private static boolean missed(SessionExercise exercise) {
        BigDecimal top = topWeight(exercise.getLoggedSets());
        Integer min = exercise.getRepsMin();
        return min != null && exercise.getLoggedSets().stream()
                .anyMatch(s -> weight(s).compareTo(top) == 0 && s.getReps() < min);
    }

    private static BigDecimal topWeight(List<SessionSet> sets) {
        return sets.stream().map(LoadAdaptation::weight).max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
    }

    private static BigDecimal weight(SessionSet set) {
        return set.getWeightKg() == null ? BigDecimal.ZERO : set.getWeightKg();
    }
}
