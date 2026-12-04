package cz.fitplanner.training.service;

import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.LoadSuggestion;
import cz.fitplanner.training.dto.TrainingDtos.LoggedExercise;
import cz.fitplanner.training.dto.TrainingDtos.LoggedSet;
import cz.fitplanner.training.dto.TrainingDtos.PersonalBest;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSummary;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutRecord;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.service.TemplateCatalog.Setup;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Entities to API shapes. Deleted workouts and exercises are left out; workouts come sorted by weekday, then creation. */
@Component
@RequiredArgsConstructor
class PlanMapper {

    static final String MISSING_EXERCISE = "Cvik už není v katalogu";

    private final ExerciseService exerciseService;
    private final TemplateCatalog templates;
    private final WorkoutLock lock;

    PlanResponse toResponse(TrainingPlan plan) {
        List<PlanDay> active = plan.activeDays();
        Set<Integer> ids = new HashSet<>();
        active.forEach(d -> d.activeExercises().forEach(e -> ids.add(e.getExerciseId())));
        Map<Integer, ExerciseSummary> catalog = exerciseService.summaries(ids);
        Optional<Integer> locked = lock.lockedWeekday(plan.getUserId());
        List<DayResponse> days = active.stream()
                .sorted(Comparator.comparingInt(PlanDay::getWeekday).thenComparingInt(PlanDay::getDayIndex))
                .map(d -> toDay(d, catalog, locked.filter(weekday -> weekday == d.getWeekday()).isPresent()))
                .toList();
        return new PlanResponse(plan.getId(), sourceOf(plan), plan.getCreatedAt(), plan.getLevel(), plan.getGoal(),
                plan.getDaysPerWeek(), plan.getWorkoutMinutes(), plan.getSetup(), setupTitle(plan), days);
    }

    /**
     * A session as the user sees it: exercises in order with their catalog names, what is ticked off, the sets that were
     * logged, the personal bests (per wger exercise id) those sets set and what to try the next time (per plan exercise
     * id): next for exercises with sets, nextSeconds for timed ones.
     */
    WorkoutRecord toRecord(WorkoutSession session, Map<Integer, List<PersonalBest>> bests,
                           Map<Long, LoadSuggestion> next, Map<Long, Integer> nextSeconds) {
        List<SessionExercise> ordered = session.getExercises().stream()
                .sorted(Comparator.comparingInt(SessionExercise::getSortOrder))
                .toList();
        Map<Integer, ExerciseSummary> catalog = exerciseService.summaries(
                ordered.stream().map(SessionExercise::getExerciseId).collect(Collectors.toSet()));
        List<LoggedExercise> items = ordered.stream()
                .map(e -> new LoggedExercise(
                        toItem(e.getPlanExerciseId(), e.getExerciseId(), e.getRole(), e.getSets(), e.getRepsMin(),
                                e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds(),
                                catalog.get(e.getExerciseId())),
                        e.getDoneAt() != null,
                        e.getLoggedSets().stream().sorted(Comparator.comparingInt(SessionSet::getSetNumber))
                                .map(PlanMapper::toLoggedSet).toList(),
                        bests.getOrDefault(e.getExerciseId(), List.of()),
                        e.getEffort(),
                        next.get(e.getPlanExerciseId()),
                        nextSeconds.get(e.getPlanExerciseId())))
                .toList();
        int minutes = ordered.isEmpty() ? 0 : PlanGenerator.minutes(ordered.stream()
                .map(e -> new PlanGenerator.Item(e.getExerciseId(), e.getRole(), e.getSets(), e.getRepsMin(),
                        e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds()))
                .toList());
        return new WorkoutRecord(session.getId(), session.getDoneOn(), session.getPlanDayId(), session.getTitle(),
                minutes, session.volumeKg(), items);
    }

    /** A plan for the lists: what it was made from and which workouts it has, weekday by weekday. */
    PlanSummary toSummary(TrainingPlan plan, int workoutsDone) {
        List<String> titles = plan.activeDays().stream()
                .sorted(Comparator.comparingInt(PlanDay::getWeekday).thenComparingInt(PlanDay::getDayIndex))
                .map(PlanMapper::titleOf)
                .toList();
        return new PlanSummary(plan.getId(), plan.getName(), sourceOf(plan), plan.getCreatedAt(), plan.getEndedAt(),
                plan.getLevel(), plan.getGoal(), plan.getDaysPerWeek(), plan.getWorkoutMinutes(), setupTitle(plan),
                titles, workoutsDone);
    }

    static LoggedSet toLoggedSet(SessionSet set) {
        return new LoggedSet(set.getSetNumber(), set.getReps(), set.getWeightKg());
    }

    static PlanSource sourceOf(TrainingPlan plan) {
        return plan.getSource() == null ? PlanSource.GENERATED : plan.getSource();
    }

    private String setupTitle(TrainingPlan plan) {
        return templates.setups().stream()
                .filter(s -> s.key().equals(plan.getSetup())).map(Setup::title).findFirst()
                .orElse(plan.getSetup());
    }

    private static DayResponse toDay(PlanDay day, Map<Integer, ExerciseSummary> catalog, boolean locked) {
        List<ExerciseItem> items = day.activeExercises().stream()
                .sorted(Comparator.comparingInt(PlanExercise::getSortOrder))
                .map(e -> toItem(e.getId(), e.getExerciseId(), e.getRole(), e.getSets(), e.getRepsMin(),
                        e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds(), catalog.get(e.getExerciseId())))
                .toList();
        return new DayResponse(day.getId(), day.getDayIndex(), day.getWeekday(), day.getDayType(), titleOf(day),
                day.getFocus(), day.getEstimatedMinutes(), locked, items);
    }

    static String titleOf(PlanDay day) {
        if (day.getName() != null && !day.getName().isBlank()) {
            return day.getName();
        }
        return day.getDayType() != null ? day.getDayType().title() : "Trénink";
    }

    private static ExerciseItem toItem(long id, int exerciseId, ExerciseRole role, int sets, Integer repsMin,
                                       Integer repsMax, int restSeconds, Integer durationSeconds,
                                       ExerciseSummary summary) {
        return new ExerciseItem(id, exerciseId,
                summary == null ? MISSING_EXERCISE : summary.name(),
                summary == null ? List.of() : summary.muscles().stream().map(Named::name).toList(),
                role, sets, repsMin, repsMax, restSeconds, durationSeconds);
    }
}
