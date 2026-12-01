package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ticking off the exercises of a workout, day by day. The first tick of a day copies the plan workout into a
 * {@link WorkoutSession}; from then on that record is what the day shows and counts, whatever happens to the plan.
 * Taking back the last tick removes the record.
 */
@Service
@RequiredArgsConstructor
public class TrainingProgressService {

    static final String ITEM_NOT_FOUND = "Cvik nenalezen.";
    static final String NOT_IN_RECORD = "Tento cvik v zaznamenaném tréninku není.";

    private final TrainingPlanRepository plans;
    private final WorkoutSessionRepository sessions;
    private final PlanMapper mapper;

    /** Without a plan nothing is planned, but the records of the week still count. */
    @Transactional(readOnly = true)
    public ProgressResponse progress(long userId, LocalDate date) {
        return response(userId, date);
    }

    /**
     * Ticks or unticks a plan exercise on a day. A day that has a record only accepts the exercises in it. Without a
     * record the exercise has to be in the current plan, on the weekday of the date, and the date not in the future.
     */
    @Transactional
    public ProgressResponse mark(long userId, LocalDate date, long itemId, boolean done) {
        Optional<WorkoutSession> record = sessions.findByUserIdAndDoneOn(userId, date);
        if (record.isPresent()) {
            markInRecord(userId, record.get(), itemId, done);
        } else {
            TrainingPlan plan = current(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, TrainingPlanService.NO_PLAN));
            PlanDay day = dayOf(plan, itemId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ITEM_NOT_FOUND));
            if (date.getDayOfWeek().getValue() != day.getWeekday()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Tento cvik patří do jiného dne.");
            }
            // One day of slack: the user's date can be ahead of the server's around midnight.
            if (date.isAfter(LocalDate.now().plusDays(1))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Cvik lze odškrtnout nejdříve v den tréninku.");
            }
            if (done) {
                start(userId, date, day, itemId);
            }
        }
        return response(userId, date);
    }

    /** Takes back every tick of the day: the record goes and the workout is unlocked. */
    @Transactional
    public ProgressResponse clear(long userId, LocalDate date) {
        sessions.findByUserIdAndDoneOn(userId, date).ifPresent(sessions::delete);
        return response(userId, date);
    }

    private void markInRecord(long userId, WorkoutSession record, long itemId, boolean done) {
        SessionExercise item = record.getExercises().stream()
                .filter(e -> Objects.equals(e.getPlanExerciseId(), itemId))
                .findFirst()
                .orElseThrow(() -> current(userId).flatMap(p -> dayOf(p, itemId)).isPresent()
                        ? new ApiException(HttpStatus.CONFLICT, NOT_IN_RECORD)
                        : new ApiException(HttpStatus.NOT_FOUND, ITEM_NOT_FOUND));
        if (done) {
            if (item.getDoneAt() == null) {
                item.setDoneAt(Instant.now());
            }
            return;
        }
        item.setDoneAt(null);
        if (!record.anyDone()) {
            sessions.delete(record);
        }
    }

    /** Copies the workout as it is now into a new record, with the exercise being ticked done. */
    private void start(long userId, LocalDate date, PlanDay day, long tickedItemId) {
        WorkoutSession record = new WorkoutSession();
        record.setUserId(userId);
        record.setDoneOn(date);
        record.setPlanDayId(day.getId());
        record.setTitle(PlanMapper.titleOf(day));
        for (PlanExercise e : day.activeExercises().stream()
                .sorted(Comparator.comparingInt(PlanExercise::getSortOrder)).toList()) {
            SessionExercise copy = new SessionExercise();
            copy.setSession(record);
            copy.setPlanExerciseId(e.getId());
            copy.setSortOrder(e.getSortOrder());
            copy.setExerciseId(e.getExerciseId());
            copy.setRole(e.getRole());
            copy.setSets(e.getSets());
            copy.setRepsMin(e.getRepsMin());
            copy.setRepsMax(e.getRepsMax());
            copy.setRestSeconds(e.getRestSeconds());
            copy.setDurationSeconds(e.getDurationSeconds());
            if (Objects.equals(e.getId(), tickedItemId)) {
                copy.setDoneAt(Instant.now());
            }
            record.getExercises().add(copy);
        }
        sessions.save(record);
    }

    private ProgressResponse response(long userId, LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<WorkoutSession> week = sessions.findAllByUserIdAndDoneOnBetween(userId, monday, monday.plusDays(6));
        Optional<WorkoutSession> shown = week.stream().filter(s -> s.getDoneOn().equals(date)).findFirst();
        List<Long> done = shown
                .map(s -> s.getExercises().stream().filter(e -> e.getDoneAt() != null)
                        .map(SessionExercise::getPlanExerciseId).toList())
                .orElse(List.of());

        Set<LocalDate> planned = new HashSet<>();
        week.forEach(s -> planned.add(s.getDoneOn()));
        current(userId).ifPresent(plan -> {
            LocalDate start = plan.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
            for (PlanDay day : plan.activeDays()) {
                LocalDate dayDate = monday.plusDays(day.getWeekday() - 1L);
                if (!day.activeExercises().isEmpty() && !dayDate.isBefore(start)) {
                    planned.add(dayDate);
                }
            }
        });
        int completed = (int) week.stream().filter(WorkoutSession::allDone).count();
        return new ProgressResponse(date, done, planned.size(), completed, shown.map(mapper::toRecord).orElse(null));
    }

    private static Optional<PlanDay> dayOf(TrainingPlan plan, long itemId) {
        return plan.activeDays().stream()
                .filter(d -> d.activeExercises().stream().anyMatch(e -> Objects.equals(e.getId(), itemId)))
                .findFirst();
    }

    private Optional<TrainingPlan> current(long userId) {
        return plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE);
    }
}
