package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.entity.ExerciseCompletion;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.ExerciseCompletionRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * A workout with an exercise ticked off this week (Monday to Sunday) is locked: it can't be edited, moved or deleted,
 * and neither can the plan it belongs to be replaced or deleted, so the numbers of the week stay right. Unticking
 * the exercises unlocks it. Nothing is stored: the lock follows from the ticks.
 */
@Component
@RequiredArgsConstructor
class WorkoutLock {

    static final String DAY_LOCKED = "Trénink má tento týden odškrtnuté cviky, proto je zamčený. "
            + "Odškrtnutí zrušte, nebo počkejte do pondělí.";
    static final String PLAN_LOCKED = "Některý trénink má tento týden odškrtnuté cviky, proto plán nejde nahradit "
            + "ani smazat. Odškrtnutí zrušte, nebo počkejte do pondělí.";

    private final ExerciseCompletionRepository completions;

    /** Ids of the plan exercises the user has ticked off this week, on any day. */
    Set<Long> tickedThisWeek(long userId) {
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return completions.findAllByUserIdAndDoneOnBetween(userId, monday, monday.plusDays(6)).stream()
                .map(ExerciseCompletion::getPlanExerciseId)
                .collect(Collectors.toSet());
    }

    /** Only exercises the user still sees count: a removed one can't change the numbers. */
    static boolean isLocked(PlanDay day, Set<Long> ticked) {
        return !ticked.isEmpty() && day.activeExercises().stream().anyMatch(e -> ticked.contains(e.getId()));
    }

    void requireDayUnlocked(long userId, PlanDay day) {
        if (isLocked(day, tickedThisWeek(userId))) {
            throw new ApiException(HttpStatus.CONFLICT, DAY_LOCKED);
        }
    }

    /** For replacing or deleting plans: one locked workout locks them all. */
    void requirePlanUnlocked(long userId, Collection<TrainingPlan> plans) {
        Set<Long> ticked = tickedThisWeek(userId);
        if (plans.stream().flatMap(p -> p.activeDays().stream()).anyMatch(d -> isLocked(d, ticked))) {
            throw new ApiException(HttpStatus.CONFLICT, PLAN_LOCKED);
        }
    }
}
