package cz.fitplanner.training.service;

import cz.fitplanner.training.dto.TrainingDtos.BestType;
import cz.fitplanner.training.dto.TrainingDtos.PersonalBest;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.SessionSetRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The personal bests a workout record sets: a record in an exercise is a set that beats everything the user did in that
 * exercise on earlier days, in the heaviest weight, the estimated one-rep max (Epley, weight x (1 + reps / 30)) or,
 * for sets with body weight only, the reps. The first time an exercise is logged is the baseline, not a record. Worked
 * out when a record is read, nothing is stored.
 */
@Component
@RequiredArgsConstructor
class PersonalBests {

    private static final double EPSILON = 1e-6;

    private final SessionSetRepository sets;

    /**
     * Per wger exercise id with logged sets, what the record's sets reached: heaviest weight, best estimated one-rep
     * max and most reps with body weight only, 0 where there was no such set.
     */
    static Map<Integer, double[]> reached(WorkoutSession record) {
        Map<Integer, double[]> reached = new LinkedHashMap<>();
        for (SessionExercise exercise : record.getExercises()) {
            if (exercise.getLoggedSets().isEmpty()) {
                continue;
            }
            double[] best = reached.computeIfAbsent(exercise.getExerciseId(), id -> new double[3]);
            for (SessionSet set : exercise.getLoggedSets()) {
                double weight = set.getWeightKg() == null ? 0 : set.getWeightKg().doubleValue();
                if (weight > 0) {
                    best[0] = Math.max(best[0], weight);
                    best[1] = Math.max(best[1], weight * (1 + set.getReps() / 30.0));
                } else {
                    best[2] = Math.max(best[2], set.getReps());
                }
            }
        }
        return reached;
    }

    /** Per wger exercise id, the bests this record sets; exercises without any are left out. */
    Map<Integer, List<PersonalBest>> of(WorkoutSession record) {
        Map<Integer, double[]> today = reached(record);
        if (today.isEmpty()) {
            return Map.of();
        }

        Map<Integer, Object[]> earlier = new HashMap<>();
        for (Object[] row : sets.bestsBefore(record.getUserId(), record.getDoneOn(), today.keySet())) {
            earlier.put(((Number) row[0]).intValue(), row);
        }
        Map<Integer, List<PersonalBest>> bests = new HashMap<>();
        today.forEach((exerciseId, best) -> {
            Object[] before = earlier.get(exerciseId);
            if (before == null) {
                return;
            }
            List<PersonalBest> found = new ArrayList<>();
            beat(found, BestType.WEIGHT, best[0], before[1]);
            beat(found, BestType.ONE_REP_MAX, best[1], before[2]);
            beat(found, BestType.REPS, best[2], before[3]);
            if (!found.isEmpty()) {
                bests.put(exerciseId, found);
            }
        });
        return bests;
    }

    /** Adds a best when value beats previous; previous is null when there was nothing to beat. */
    static void beat(List<PersonalBest> found, BestType type, double value, Object previous) {
        if (value > 0 && previous instanceof Number before && value > before.doubleValue() + EPSILON) {
            found.add(new PersonalBest(type, round(value), round(before.doubleValue())));
        }
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
