package cz.fitplanner.training.dto;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseRole;
import java.time.Instant;
import java.util.List;

/** API shapes of the training module. Names and titles are Czech. */
public final class TrainingDtos {

    private TrainingDtos() {
    }

    /**
     * Reps are null for TIMED and CARDIO. durationSeconds is per set (TIMED) or the whole block (CARDIO), null for
     * rep-based exercises. Full exercise description: GET /api/exercises/{exerciseId}.
     */
    public record ExerciseItem(int exerciseId, String name, List<String> muscles, ExerciseRole role, int sets,
                               Integer repsMin, Integer repsMax, int restSeconds, Integer durationSeconds) {
    }

    /** weekday is ISO (1 = Monday), index the 1-based position in the week. */
    public record DayResponse(int index, int weekday, DayType type, String title, int estimatedMinutes,
                              List<ExerciseItem> exercises) {
    }

    /** level, goal, daysPerWeek and workoutMinutes are the settings the plan was generated from. */
    public record PlanResponse(long id, Instant createdAt, ExperienceLevel level, Goal goal, int daysPerWeek,
                               int workoutMinutes, String setup, String setupTitle, List<DayResponse> days) {
    }
}
