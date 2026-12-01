package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.entity.ExerciseCompletion;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.ExerciseCompletionRepository;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ticking off the exercises of the current plan, day by day. */
@Service
@RequiredArgsConstructor
public class TrainingProgressService {

    private final TrainingPlanRepository plans;
    private final ExerciseCompletionRepository completions;

    /** Without a plan nothing is planned and nothing is ticked, which is not an error. */
    @Transactional(readOnly = true)
    public ProgressResponse progress(long userId, LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<ExerciseCompletion> week = completions.findAllByUserIdAndDoneOnBetween(userId, monday, monday.plusDays(6));
        List<Long> done = week.stream().filter(c -> c.getDoneOn().equals(date))
                .map(ExerciseCompletion::getPlanExerciseId).toList();

        int planned = 0;
        int completed = 0;
        Optional<TrainingPlan> plan = current(userId);
        if (plan.isPresent()) {
            for (PlanDay day : plan.get().activeDays()) {
                List<PlanExercise> items = day.activeExercises();
                if (items.isEmpty()) {
                    continue;
                }
                planned++;
                LocalDate dayDate = monday.plusDays(day.getWeekday() - 1L);
                Set<Long> ticked = new HashSet<>();
                week.stream().filter(c -> c.getDoneOn().equals(dayDate)).forEach(c -> ticked.add(c.getPlanExerciseId()));
                if (items.stream().allMatch(e -> ticked.contains(e.getId()))) {
                    completed++;
                }
            }
        }
        return new ProgressResponse(date, done, planned, completed);
    }

    /** Ticks or unticks an exercise on a day. It has to belong to that weekday's workout, and not to a future day. */
    @Transactional
    public ProgressResponse mark(long userId, LocalDate date, long itemId, boolean done) {
        TrainingPlan plan = current(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, TrainingPlanService.NO_PLAN));
        PlanDay day = plan.activeDays().stream()
                .filter(d -> d.activeExercises().stream().anyMatch(e -> e.getId() != null && e.getId() == itemId))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Cvik nenalezen."));
        if (date.getDayOfWeek().getValue() != day.getWeekday()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Tento cvik patří do jiného dne.");
        }
        // One day of slack: the user's date can be ahead of the server's around midnight.
        if (date.isAfter(LocalDate.now().plusDays(1))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cvik lze odškrtnout nejdříve v den tréninku.");
        }

        Optional<ExerciseCompletion> existing = completions.findByPlanExerciseIdAndDoneOn(itemId, date);
        if (done && existing.isEmpty()) {
            ExerciseCompletion completion = new ExerciseCompletion();
            completion.setUserId(userId);
            completion.setPlanExerciseId(itemId);
            completion.setDoneOn(date);
            completions.save(completion);
        } else if (!done && existing.isPresent()) {
            completions.delete(existing.get());
        }
        return progress(userId, date);
    }

    private Optional<TrainingPlan> current(long userId) {
        return plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE);
    }
}
