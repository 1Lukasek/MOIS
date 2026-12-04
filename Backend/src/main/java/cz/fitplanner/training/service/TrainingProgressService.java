package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.LastSets;
import cz.fitplanner.training.dto.TrainingDtos.LoadSuggestion;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.dto.TrainingDtos.SetInput;
import cz.fitplanner.training.dto.TrainingDtos.TimedTarget;
import cz.fitplanner.training.entity.Effort;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.SessionSetRepository;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ticking off the exercises of a workout, day by day, and logging their sets. The first tick of a day copies the plan
 * workout into a {@link WorkoutSession}; from then on that record is what the day shows and counts, whatever happens
 * to the plan. Taking back the last tick removes the record, taking back a tick takes the exercise's sets with it.
 */
@Service
@RequiredArgsConstructor
public class TrainingProgressService {

    static final String ITEM_NOT_FOUND = "Cvik nenalezen.";
    static final String NOT_IN_RECORD = "Tento cvik v zaznamenaném tréninku není.";
    static final String NO_SETS = "U tohoto cviku se série nezapisují.";
    static final String NOT_TIMED = "Samostatné hodnocení mají jen série na čas.";
    /** Wger equipment id of dumbbells, which take a smaller weight step. */
    static final int DUMBBELL_ID = 3;
    private static final LocalDate END_OF_TIME = LocalDate.of(9999, 12, 31);

    private final TrainingPlanRepository plans;
    private final WorkoutSessionRepository sessions;
    private final PlanMapper mapper;
    private final PersonalBests personalBests;
    private final SessionSetRepository setRepository;
    private final ExerciseService exercises;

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
            PlanDay day = dayFor(userId, date, itemId);
            if (done) {
                start(userId, date, day, itemId);
            }
        }
        return response(userId, date);
    }

    /**
     * Logs the sets of an exercise on a day and how hard they were (may be null), replacing what was logged before.
     * Logging means the exercise was done, so it is ticked off too, and the record is made if the day has none. An empty
     * list takes the sets back, not the tick. Only exercises with reps (not timed ones or cardio) have sets.
     */
    @Transactional
    public ProgressResponse logSets(long userId, LocalDate date, long itemId, List<SetInput> input, Effort effort) {
        SessionExercise item = recordedItem(userId, date, itemId);
        if (item.getRole() != ExerciseRole.MAIN && item.getRole() != ExerciseRole.ACCESSORY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, NO_SETS);
        }
        if (item.getDoneAt() == null) {
            item.setDoneAt(Instant.now());
        }
        item.getLoggedSets().clear();
        item.setEffort(input.isEmpty() ? null : effort);
        int number = 1;
        for (SetInput in : input) {
            SessionSet set = new SessionSet();
            set.setExercise(item);
            set.setSetNumber(number++);
            set.setReps(in.reps());
            set.setWeightKg(in.weightKg() == null ? null : in.weightKg().setScale(2, RoundingMode.HALF_UP));
            item.getLoggedSets().add(set);
        }
        return response(userId, date);
    }

    /**
     * Keeps how hard a timed exercise was on a day (null takes it back), which sets its time for the next time. Rating
     * means it was done, so it is ticked off too, like logging sets.
     */
    @Transactional
    public ProgressResponse rate(long userId, LocalDate date, long itemId, Effort effort) {
        SessionExercise item = recordedItem(userId, date, itemId);
        if (item.getRole() != ExerciseRole.TIMED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, NOT_TIMED);
        }
        if (item.getDoneAt() == null) {
            item.setDoneAt(Instant.now());
        }
        item.setEffort(effort);
        return response(userId, date);
    }

    /**
     * What the user did in the wger exercise the last time before the day, to start from, and what to try now. plannedSets,
     * repsMin and repsMax are what is planned for the day; without them there is no suggestion.
     */
    @Transactional(readOnly = true)
    public LastSets lastSets(long userId, int exerciseId, LocalDate before, Integer plannedSets, Integer repsMin,
                             Integer repsMax) {
        // A few more than two: a workout may hold the same exercise twice.
        List<SessionExercise> latest = setRepository.latestWithSets(userId, exerciseId, before, PageRequest.of(0, 5));
        if (latest.isEmpty()) {
            return new LastSets(null, List.of(), null);
        }
        SessionExercise last = latest.getFirst();
        LoadSuggestion suggestion = plannedSets == null || repsMin == null ? null
                : suggestion(last, latest, plannedSets, repsMin, repsMax);
        return new LastSets(last.getSession().getDoneOn(),
                last.getLoggedSets().stream().map(PlanMapper::toLoggedSet).toList(), suggestion);
    }

    /**
     * What to try the next time, by plan exercise id, for the exercises of the record that have sets and were not
     * logged on any later day.
     */
    private Map<Long, LoadSuggestion> nextTargets(long userId, WorkoutSession record) {
        Map<Long, LoadSuggestion> next = new HashMap<>();
        for (SessionExercise item : record.getExercises()) {
            if (item.getLoggedSets().isEmpty() || item.getRepsMin() == null) {
                continue;
            }
            List<SessionExercise> latest = setRepository.latestWithSets(userId, item.getExerciseId(), END_OF_TIME,
                    PageRequest.of(0, 5));
            if (latest.stream().noneMatch(e -> e.getSession().getDoneOn().isAfter(record.getDoneOn()))) {
                next.put(item.getPlanExerciseId(),
                        suggestion(item, latest, item.getSets(), item.getRepsMin(), item.getRepsMax()));
            }
        }
        return next;
    }

    /** What to try after last; latest are the times the exercise was logged, the newest first. */
    private LoadSuggestion suggestion(SessionExercise last, List<SessionExercise> latest, int plannedSets, int repsMin,
                                      Integer repsMax) {
        SessionExercise previous = latest.stream()
                .filter(e -> e.getSession().getDoneOn().isBefore(last.getSession().getDoneOn()))
                .findFirst()
                .orElse(null);
        return LoadAdaptation.suggest(last, previous, plannedSets, repsMin, repsMax == null ? repsMin : repsMax,
                stepFor(last.getExerciseId()));
    }

    /** The seconds for the next time, by plan exercise id, for the ticked timed exercises not done on a later day. */
    private Map<Long, Integer> nextSeconds(long userId, WorkoutSession record) {
        Map<Long, Integer> next = new HashMap<>();
        for (SessionExercise item : record.getExercises()) {
            if (item.getRole() != ExerciseRole.TIMED || item.getDoneAt() == null || item.getDurationSeconds() == null) {
                continue;
            }
            int planned = item.getPlannedSeconds() != null ? item.getPlannedSeconds() : item.getDurationSeconds();
            boolean doneSince = latestTimed(userId, item.getExerciseId(), planned, END_OF_TIME)
                    .filter(latest -> latest.getSession().getDoneOn().isAfter(record.getDoneOn()))
                    .isPresent();
            if (!doneSince) {
                next.put(item.getPlanExerciseId(),
                        LoadAdaptation.nextSeconds(item.getDurationSeconds(), item.getEffort()));
            }
        }
        return next;
    }

    /** What to aim for in the timed exercises of the date's workout, where that differs from the plan. */
    private Map<Long, TimedTarget> timedTargets(long userId, LocalDate date, TrainingPlan plan) {
        Map<Long, TimedTarget> targets = new HashMap<>();
        for (PlanDay day : plan.activeDays()) {
            if (day.getWeekday() != date.getDayOfWeek().getValue()) {
                continue;
            }
            for (PlanExercise e : day.activeExercises()) {
                if (e.getRole() != ExerciseRole.TIMED || e.getDurationSeconds() == null) {
                    continue;
                }
                timedTarget(userId, e.getExerciseId(), e.getDurationSeconds(), date)
                        .filter(target -> target.seconds() != e.getDurationSeconds())
                        .ifPresent(target -> targets.put(e.getId(), target));
            }
        }
        return targets;
    }

    /**
     * The time done the last time before the date, moved by how hard it was. Empty if the exercise was never done with
     * this time in the plan: a time changed in the plan starts over from the plan.
     */
    private Optional<TimedTarget> timedTarget(long userId, int exerciseId, int plannedSeconds, LocalDate before) {
        return latestTimed(userId, exerciseId, plannedSeconds, before)
                .map(last -> new TimedTarget(LoadAdaptation.nextSeconds(last.getDurationSeconds(), last.getEffort()),
                        plannedSeconds, last.getEffort()));
    }

    private Optional<SessionExercise> latestTimed(long userId, int exerciseId, int plannedSeconds, LocalDate before) {
        return setRepository.latestTimed(userId, exerciseId, plannedSeconds, before, PageRequest.of(0, 1)).stream()
                .findFirst();
    }

    private BigDecimal stepFor(int exerciseId) {
        ExerciseSummary summary = exercises.summaries(Set.of(exerciseId)).get(exerciseId);
        boolean dumbbell = summary != null && summary.equipment().stream().anyMatch(e -> e.id() == DUMBBELL_ID);
        return dumbbell ? LoadAdaptation.DUMBBELL_STEP_KG : LoadAdaptation.STEP_KG;
    }

    /** Takes back every tick of the day: the record goes and the workout is unlocked. */
    @Transactional
    public ProgressResponse clear(long userId, LocalDate date) {
        sessions.findByUserIdAndDoneOn(userId, date).ifPresent(sessions::delete);
        return response(userId, date);
    }

    private void markInRecord(long userId, WorkoutSession record, long itemId, boolean done) {
        SessionExercise item = itemOf(userId, record, itemId);
        if (done) {
            if (item.getDoneAt() == null) {
                item.setDoneAt(Instant.now());
            }
            return;
        }
        item.setDoneAt(null);
        item.getLoggedSets().clear();
        item.setEffort(null);
        if (!record.anyDone()) {
            sessions.delete(record);
        }
    }

    /** The exercise in the record of the day, making the record when the day has none yet. */
    private SessionExercise recordedItem(long userId, LocalDate date, long itemId) {
        Optional<WorkoutSession> record = sessions.findByUserIdAndDoneOn(userId, date);
        if (record.isPresent()) {
            return itemOf(userId, record.get(), itemId);
        }
        WorkoutSession started = start(userId, date, dayFor(userId, date, itemId), itemId);
        return itemOf(userId, started, itemId);
    }

    /** The exercise in a record: 409 if it is in the plan but not in the record, 404 if it is nowhere. */
    private SessionExercise itemOf(long userId, WorkoutSession record, long itemId) {
        return record.getExercises().stream()
                .filter(e -> Objects.equals(e.getPlanExerciseId(), itemId))
                .findFirst()
                .orElseThrow(() -> current(userId).flatMap(p -> dayOf(p, itemId)).isPresent()
                        ? new ApiException(HttpStatus.CONFLICT, NOT_IN_RECORD)
                        : new ApiException(HttpStatus.NOT_FOUND, ITEM_NOT_FOUND));
    }

    /** The workout of the current plan that has the exercise, if it can be started on that date. */
    private PlanDay dayFor(long userId, LocalDate date, long itemId) {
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
        return day;
    }

    /** Copies the workout as it is now into a new record, with the exercise being ticked done. */
    private WorkoutSession start(long userId, LocalDate date, PlanDay day, long tickedItemId) {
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
            if (e.getRole() == ExerciseRole.TIMED && e.getDurationSeconds() != null) {
                // The record keeps the time aimed for that day, so the next time builds on it.
                copy.setPlannedSeconds(e.getDurationSeconds());
                timedTarget(userId, e.getExerciseId(), e.getDurationSeconds(), date)
                        .ifPresent(target -> copy.setDurationSeconds(target.seconds()));
            }
            if (Objects.equals(e.getId(), tickedItemId)) {
                copy.setDoneAt(Instant.now());
            }
            record.getExercises().add(copy);
        }
        return sessions.save(record);
    }

    private ProgressResponse response(long userId, LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<WorkoutSession> week = sessions.findAllByUserIdAndDoneOnBetween(userId, monday, monday.plusDays(6));
        Optional<WorkoutSession> shown = week.stream().filter(s -> s.getDoneOn().equals(date)).findFirst();
        List<Long> done = shown
                .map(s -> s.getExercises().stream().filter(e -> e.getDoneAt() != null)
                        .map(SessionExercise::getPlanExerciseId).toList())
                .orElse(List.of());

        Optional<TrainingPlan> active = current(userId);
        LocalDate planStart = active
                .map(plan -> plan.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate())
                .orElse(null);
        // Days before the plan existed are not part of this week yet, even if a record was logged there.
        List<WorkoutSession> counting = week;
        if (planStart != null) {
            LocalDate start = planStart;
            counting = week.stream().filter(session -> !session.getDoneOn().isBefore(start)).toList();
        }
        Set<LocalDate> planned = new HashSet<>();
        counting.forEach(session -> planned.add(session.getDoneOn()));
        active.ifPresent(plan -> {
            LocalDate start = plan.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
            for (PlanDay day : plan.activeDays()) {
                LocalDate dayDate = monday.plusDays(day.getWeekday() - 1L);
                if (!day.activeExercises().isEmpty() && !dayDate.isBefore(start)) {
                    planned.add(dayDate);
                }
            }
        });
        int completed = (int) counting.stream().filter(WorkoutSession::allDone).count();
        Map<Long, TimedTarget> targets = active.map(plan -> timedTargets(userId, date, plan)).orElse(Map.of());
        return new ProgressResponse(date, done, planned.size(), completed,
                shown.map(r -> mapper.toRecord(r, personalBests.of(r), nextTargets(userId, r), nextSeconds(userId, r)))
                        .orElse(null),
                targets);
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
