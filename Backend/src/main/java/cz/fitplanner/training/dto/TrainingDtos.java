package cz.fitplanner.training.dto;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.Effort;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** API shapes of the training module. Names and titles are Czech. */
public final class TrainingDtos {

    private TrainingDtos() {
    }

    /**
     * id identifies the item in its workout. Reps are null for TIMED and CARDIO. durationSeconds is per set (TIMED)
     * or the whole block (CARDIO), null for rep-based exercises. Full description: GET /api/exercises/{exerciseId}.
     */
    public record ExerciseItem(long id, int exerciseId, String name, List<String> muscles, ExerciseRole role, int sets,
                               Integer repsMin, Integer repsMax, int restSeconds, Integer durationSeconds) {
    }

    /**
     * weekday is ISO (1 = Monday). type is null for workouts added by the user, focus only set by the user.
     * locked = something is ticked off today and this workout is on today's weekday: it can't be changed until the
     * ticks are taken back or the day ends, whichever plan they were ticked in.
     */
    public record DayResponse(long id, int index, int weekday, DayType type, String title, String focus,
                              int estimatedMinutes, boolean locked, List<ExerciseItem> exercises) {
    }

    /**
     * The user's current plan. Workouts are sorted by weekday, at most one per day. level, goal, daysPerWeek,
     * workoutMinutes and setup are the settings a generated plan was made from, null on manual plans.
     */
    public record PlanResponse(long id, PlanSource source, Instant createdAt, ExperienceLevel level, Goal goal,
                               Integer daysPerWeek, Integer workoutMinutes, String setup, String setupTitle,
                               List<DayResponse> days) {
    }

    /** A set the user logged: how many reps with how many kg (null weight = body weight only). */
    public record LoggedSet(int number, int reps, BigDecimal weightKg) {
    }

    /** What kind of personal best. */
    public enum BestType {
        /** The heaviest weight in a set. */
        WEIGHT,
        /** The best estimated one-rep max (Epley), weight x (1 + reps / 30). */
        ONE_REP_MAX,
        /** The most reps in a set with body weight only. */
        REPS
    }

    /** A personal best set in a workout: value beats previous, the best of all the earlier days. */
    public record PersonalBest(BestType type, double value, double previous) {
    }

    /**
     * An exercise of a workout record as it was planned that day, and whether it is ticked off. exercise.id is the
     * plan exercise it was copied from, the id that ticking refers to. sets are what the user logged (empty when it
     * is only ticked), bests the personal bests those sets set. effort is how hard the user found them (or the timed
     * exercise). next is what to try the next time, only while this is the latest day the exercise has sets;
     * nextSeconds the same for a ticked timed exercise, seconds per set. Neither is in the history.
     */
    public record LoggedExercise(ExerciseItem exercise, boolean done, List<LoggedSet> sets, List<PersonalBest> bests,
                                 Effort effort, LoadSuggestion next, Integer nextSeconds) {
    }

    /**
     * The seconds per set to aim for in a timed exercise, the seconds in the plan and how hard it was the last time
     * (null if not said).
     */
    public record TimedTarget(int seconds, int plannedSeconds, Effort lastEffort) {
    }

    /**
     * A workout as it was done on a date: copied from the plan when its first exercise was ticked off and kept apart
     * from it, so later changes to the plan don't touch it. planDayId is the plan workout it was copied from.
     * volumeKg is reps times weight over the logged sets.
     */
    public record WorkoutRecord(long id, LocalDate date, Long planDayId, String title, int estimatedMinutes,
                                double volumeKg, List<LoggedExercise> exercises) {
    }

    /**
     * What was ticked off on date: the ids of the plan exercises and the record of that day (null while nothing is
     * ticked), plus the progress of the week of that date, Monday to Sunday. weekPlanned = days on or after the
     * plan was created that have a record or a current-plan workout with exercises, weekCompleted = those records
     * with every exercise ticked. targets, by plan exercise id, are the timed exercises of that weekday whose time
     * for the day differs from the plan.
     */
    public record ProgressResponse(LocalDate date, List<Long> doneItemIds, int weekPlanned, int weekCompleted,
                                   WorkoutRecord record, Map<Long, TimedTarget> targets) {
    }

    /** How hard a timed exercise was; null takes the rating back. */
    public record RateRequest(Effort effort) {
    }

    public record MarkDoneRequest(boolean done) {
    }

    /** Everything the statistics page needs, from all the workout records. Lists are oldest first. */
    public record TrainingStatistics(List<WorkoutStat> workouts, List<ExerciseStat> exercises,
                                     List<RecordEvent> records) {
    }

    /** One recorded workout; complete = every exercise was ticked off. */
    public record WorkoutStat(LocalDate date, boolean complete, double volumeKg) {
    }

    /** An exercise the user has logged sets for. */
    public record ExerciseStat(int exerciseId, String name, List<ExercisePoint> days) {
    }

    /**
     * What a day's sets of an exercise reached. topWeightKg and oneRepMaxKg are 0 without weighted sets, topReps
     * (body weight only) is 0 without sets without weight.
     */
    public record ExercisePoint(LocalDate date, double topWeightKg, double oneRepMaxKg, int topReps, double volumeKg) {
    }

    /** A personal best and the day it was set. */
    public record RecordEvent(LocalDate date, int exerciseId, BestType type, double value, double previous) {
    }

    /** Settings a plan is generated from. Same meaning as the goals of the profile. */
    public record PlanSettings(
            @NotNull(message = "Vyberte hlavní cíl.")
            Goal goal,
            @NotNull(message = "Vyberte tréninkovou úroveň.")
            ExperienceLevel level,
            @NotNull(message = "Zadejte počet tréninků týdně.")
            @Min(value = 1, message = "Počet tréninků týdně musí být 1 až 7.")
            @Max(value = 7, message = "Počet tréninků týdně musí být 1 až 7.")
            Integer workoutsPerWeek,
            @NotNull(message = "Zadejte délku tréninku.")
            @Min(value = 15, message = "Délka tréninku musí být 15 až 240 minut.")
            @Max(value = 240, message = "Délka tréninku musí být 15 až 240 minut.")
            Integer workoutMinutes,
            @NotNull(message = "Vyberte alespoň jedno vybavení.")
            Set<@NotNull(message = "Neplatné vybavení.") Integer> equipmentIds,
            boolean gymAccess) {
    }

    /** What happens to the plan that a new plan replaces. */
    public enum PreviousPlan {
        /** It ends and goes to the history, where it shows if it was followed. The default. */
        FINISH,
        /** Like FINISH, and a copy of it is kept among the saved plans too. */
        SAVE,
        /** It is deleted and can't be picked again. */
        DELETE
    }

    /**
     * The new plan replaces the current one. It is a copy of the saved or finished plan fromPlanId, or is rebuilt from
     * the workouts recorded in the week of fromWeek, or is empty (a manual plan), or is generated from settings (from
     * the profile when settings are missing), in this order. previous says what becomes of the replaced plan (default
     * FINISH), savedName names its saved copy.
     */
    public record CreatePlanRequest(
            boolean empty,
            @Valid PlanSettings settings,
            Long fromPlanId,
            LocalDate fromWeek,
            PreviousPlan previous,
            @Size(max = 100, message = "Název může mít nejvýše 100 znaků.")
            String savedName) {

        public CreatePlanRequest(boolean empty, PlanSettings settings) {
            this(empty, settings, null, null, null, null);
        }
    }

    /**
     * A saved or followed plan in the lists. name is set on saved plans. workoutTitles are in weekday order,
     * workoutsDone counts the workouts recorded from the plan (0 for saved ones).
     */
    public record PlanSummary(long id, String name, PlanSource source, Instant createdAt, Instant endedAt,
                              ExperienceLevel level, Goal goal, Integer daysPerWeek, Integer workoutMinutes,
                              String setupTitle, List<String> workoutTitles, int workoutsDone) {
    }

    /** A past week with recorded workouts, which can become a plan. weekStart is its Monday. */
    public record WeekSummary(LocalDate weekStart, int workouts, List<String> titles) {
    }

    /** What can start a new plan: saved plans, followed ones (the latest first) and past weeks. */
    public record LibraryResponse(List<PlanSummary> saved, List<PlanSummary> finished, List<WeekSummary> weeks) {
    }

    /**
     * One workout in the history: what was done on a day. setsDone adds up the planned sets of the exercises that
     * were ticked off, cardio has none. volumeKg is reps times weight over the logged sets, 0 when none were logged.
     */
    public record HistoryEntry(long id, LocalDate date, String title, int exercisesDone, int exercisesTotal,
                               int setsDone, double volumeKg) {
    }

    /** One set to log: reps and the weight in kg (empty for body weight only). */
    public record SetInput(
            @NotNull(message = "Zadejte počet opakování.")
            @Min(value = 1, message = "Opakování musí být 1 až 100.")
            @Max(value = 100, message = "Opakování musí být 1 až 100.")
            Integer reps,
            @DecimalMin(value = "0", message = "Váha nesmí být záporná.")
            @DecimalMax(value = "1000", message = "Váha může být nejvýše 1000 kg.")
            BigDecimal weightKg) {
    }

    /**
     * The sets of an exercise on a day and how hard they were (optional). They replace the ones logged before; an empty
     * list takes them back.
     */
    public record LogSetsRequest(
            @NotNull(message = "Zadejte série.")
            @Size(max = 20, message = "Cvik může mít nejvýše 20 sérií.")
            List<@Valid SetInput> sets,
            Effort effort) {
    }

    /** What to change compared with the last time: double progression, steered by how hard it was. */
    public enum LoadChange {
        /** Every set reached the top of the range: one step more weight, reps from the bottom again. */
        INCREASE,
        /** It was easy: one step more weight right away (body weight: more reps). */
        EASY,
        /** Same weight, a rep more. */
        MORE_REPS,
        /** The reps were at the top but planned sets were missing: the same again with all of them. */
        ALL_SETS,
        /** The last time missed the minimum reps: the same weight once more. */
        RETRY,
        /** It was hard: the same weight and reps again. */
        REPEAT,
        /** The last two times missed the minimum reps: one step less. */
        DECREASE,
        /** It was too hard: one step less (body weight: fewer reps). */
        TOO_HARD
    }

    /** The sets to try next. stepKg is the weight added or taken off, null when the weight stays. */
    public record LoadSuggestion(LoadChange change, BigDecimal stepKg, List<LoggedSet> sets) {
    }

    /**
     * What the user did in an exercise the last time before a day, to start from. date is null if never. suggestion is
     * what to do now, null if never or when the planned sets and reps were not given.
     */
    public record LastSets(LocalDate date, List<LoggedSet> sets, LoadSuggestion suggestion) {
    }

    public record SavePlanRequest(
            @Size(max = 100, message = "Název může mít nejvýše 100 znaků.")
            String name) {
    }

    public record DayRequest(
            @NotBlank(message = "Zadejte název tréninku.")
            @Size(max = 100, message = "Název tréninku může mít nejvýše 100 znaků.")
            String name,
            @NotNull(message = "Vyberte den.")
            @Min(value = 1, message = "Den musí být 1 až 7.")
            @Max(value = 7, message = "Den musí být 1 až 7.")
            Integer weekday,
            @Size(max = 200, message = "Zaměření může mít nejvýše 200 znaků.")
            String focus) {
    }

    /** REPS = sets x reps, TIMED = sets x seconds, CARDIO = one block of seconds. */
    public enum ExerciseKind {
        REPS, TIMED, CARDIO
    }

    /** Which fields are required depends on the exercise: reps, or durationSeconds (sets as well unless cardio). */
    public record Prescription(
            @Min(value = 1, message = "Série musí být 1 až 10.")
            @Max(value = 10, message = "Série musí být 1 až 10.")
            Integer sets,
            @Min(value = 1, message = "Opakování musí být 1 až 100.")
            @Max(value = 100, message = "Opakování musí být 1 až 100.")
            Integer repsMin,
            @Min(value = 1, message = "Opakování musí být 1 až 100.")
            @Max(value = 100, message = "Opakování musí být 1 až 100.")
            Integer repsMax,
            @Min(value = 0, message = "Pauza musí být 0 až 600 sekund.")
            @Max(value = 600, message = "Pauza musí být 0 až 600 sekund.")
            Integer restSeconds,
            @Min(value = 5, message = "Délka musí být nejméně 5 sekund.")
            @Max(value = 10800, message = "Délka může být nejvýše 3 hodiny.")
            Integer durationSeconds) {
    }

    public record AddExerciseRequest(
            @NotNull(message = "Vyberte cvik.")
            Integer exerciseId,
            @NotNull(message = "Vyberte typ cviku.")
            ExerciseKind kind,
            @NotNull(message = "Zadejte parametry cviku.")
            @Valid Prescription prescription) {
    }

    public record UpdateExerciseRequest(
            @NotNull(message = "Zadejte parametry cviku.")
            @Valid Prescription prescription) {
    }

    public enum Direction {
        UP, DOWN
    }

    public record MoveExerciseRequest(
            @NotNull(message = "Zadejte směr.")
            Direction direction) {
    }
}
