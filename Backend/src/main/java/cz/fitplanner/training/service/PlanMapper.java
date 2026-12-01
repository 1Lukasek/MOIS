package cz.fitplanner.training.service;

import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.service.TemplateCatalog.Setup;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        Set<Long> ticked = lock.tickedThisWeek(plan.getUserId());
        List<DayResponse> days = active.stream()
                .sorted(Comparator.comparingInt(PlanDay::getWeekday).thenComparingInt(PlanDay::getDayIndex))
                .map(d -> toDay(d, catalog, ticked))
                .toList();
        return new PlanResponse(plan.getId(), sourceOf(plan), plan.getCreatedAt(), plan.getLevel(), plan.getGoal(),
                plan.getDaysPerWeek(), plan.getWorkoutMinutes(), plan.getSetup(), setupTitle(plan), days);
    }

    static PlanSource sourceOf(TrainingPlan plan) {
        return plan.getSource() == null ? PlanSource.GENERATED : plan.getSource();
    }

    private String setupTitle(TrainingPlan plan) {
        return templates.setups().stream()
                .filter(s -> s.key().equals(plan.getSetup())).map(Setup::title).findFirst()
                .orElse(plan.getSetup());
    }

    private static DayResponse toDay(PlanDay day, Map<Integer, ExerciseSummary> catalog, Set<Long> ticked) {
        List<ExerciseItem> items = day.activeExercises().stream()
                .sorted(Comparator.comparingInt(PlanExercise::getSortOrder))
                .map(e -> toItem(e, catalog.get(e.getExerciseId())))
                .toList();
        return new DayResponse(day.getId(), day.getDayIndex(), day.getWeekday(), day.getDayType(), titleOf(day),
                day.getFocus(), day.getEstimatedMinutes(), WorkoutLock.isLocked(day, ticked), items);
    }

    private static String titleOf(PlanDay day) {
        if (day.getName() != null && !day.getName().isBlank()) {
            return day.getName();
        }
        return day.getDayType() != null ? day.getDayType().title() : "Trénink";
    }

    private static ExerciseItem toItem(PlanExercise e, ExerciseSummary summary) {
        return new ExerciseItem(e.getId(), e.getExerciseId(),
                summary == null ? MISSING_EXERCISE : summary.name(),
                summary == null ? List.of() : summary.muscles().stream().map(Named::name).toList(),
                e.getRole(), e.getSets(), e.getRepsMin(), e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds());
    }
}
