package cz.fitplanner.training.service;

import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.BestType;
import cz.fitplanner.training.dto.TrainingDtos.ExercisePoint;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseStat;
import cz.fitplanner.training.dto.TrainingDtos.PersonalBest;
import cz.fitplanner.training.dto.TrainingDtos.RecordEvent;
import cz.fitplanner.training.dto.TrainingDtos.TrainingStatistics;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutStat;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The numbers behind the statistics page, worked out from the workout records on every read: each workout with its
 * volume, each exercise with logged sets day by day, and the personal bests in the order they were set (the same rule
 * as {@link PersonalBests}, walked forward through the records). Nothing is stored.
 */
@Service
@RequiredArgsConstructor
public class TrainingStatisticsService {

    private final WorkoutSessionRepository sessions;
    private final ExerciseService exercises;

    @Transactional(readOnly = true)
    public TrainingStatistics of(long userId) {
        List<WorkoutStat> workouts = new ArrayList<>();
        List<RecordEvent> records = new ArrayList<>();
        Map<Integer, List<ExercisePoint>> days = new LinkedHashMap<>();
        Map<Integer, double[]> best = new HashMap<>();
        for (WorkoutSession session : sessions.findAllByUserIdOrderByDoneOn(userId)) {
            LocalDate date = session.getDoneOn();
            workouts.add(new WorkoutStat(date, session.allDone(), round(session.volumeKg(), 10)));
            PersonalBests.reached(session).forEach((exerciseId, today) -> {
                days.computeIfAbsent(exerciseId, id -> new ArrayList<>()).add(point(session, exerciseId, today));
                double[] earlier = best.get(exerciseId);
                if (earlier == null) {
                    best.put(exerciseId, today.clone());
                    return;
                }
                List<PersonalBest> found = new ArrayList<>();
                PersonalBests.beat(found, BestType.WEIGHT, today[0], positive(earlier[0]));
                PersonalBests.beat(found, BestType.ONE_REP_MAX, today[1], positive(earlier[1]));
                PersonalBests.beat(found, BestType.REPS, today[2], positive(earlier[2]));
                found.forEach(b -> records.add(new RecordEvent(date, exerciseId, b.type(), b.value(), b.previous())));
                for (int i = 0; i < earlier.length; i++) {
                    earlier[i] = Math.max(earlier[i], today[i]);
                }
            });
        }

        Map<Integer, ExerciseSummary> catalog = exercises.summaries(days.keySet());
        List<ExerciseStat> stats = days.entrySet().stream()
                .map(e -> new ExerciseStat(e.getKey(), nameOf(catalog.get(e.getKey())), e.getValue()))
                .toList();
        return new TrainingStatistics(workouts, stats, records);
    }

    private static ExercisePoint point(WorkoutSession session, int exerciseId, double[] reached) {
        double volume = session.getExercises().stream()
                .filter(e -> e.getExerciseId() == exerciseId)
                .mapToDouble(SessionExercise::volumeKg)
                .sum();
        return new ExercisePoint(session.getDoneOn(), round(reached[0], 100), round(reached[1], 10),
                (int) reached[2], round(volume, 10));
    }

    private static String nameOf(ExerciseSummary summary) {
        return summary == null ? PlanMapper.MISSING_EXERCISE : summary.name();
    }

    private static Double positive(double value) {
        return value > 0 ? value : null;
    }

    private static double round(double value, int scale) {
        return Math.round(value * scale) / (double) scale;
    }
}
