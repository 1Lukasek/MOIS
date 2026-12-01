package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.Direction;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Edits of the user's current plan: workouts (at most one per weekday) and the exercises in them. Works the
 * same on generated and manual plans. Deleting a workout or an exercise only hides it, the data stays stored.
 * Today's workout is locked against every change once an exercise has been ticked off today (see {@link WorkoutLock}).
 * Every method returns the whole updated plan.
 */
@Service
@RequiredArgsConstructor
public class PlanEditService {

    static final int MAX_EXERCISES = 30;
    static final int DEFAULT_REST_SECONDS = 60;
    static final int DEFAULT_TIMED_REST_SECONDS = 45;
    static final int MIN_CARDIO_SECONDS = 60;

    private final TrainingPlanRepository plans;
    private final ExerciseService exerciseService;
    private final PlanMapper mapper;
    private final WorkoutLock lock;

    @Transactional
    public PlanResponse addDay(long userId, DayRequest request) {
        TrainingPlan plan = plan(userId);
        requireFreeWeekday(plan, request.weekday(), null);
        lock.requireWeekdayUnlocked(plan.getUserId(), request.weekday());
        PlanDay day = new PlanDay();
        day.setPlan(plan);
        day.setDayIndex(plan.getDays().stream().mapToInt(PlanDay::getDayIndex).max().orElse(0) + 1);
        applyDay(day, request);
        plan.getDays().add(day);
        return respond(plan);
    }

    @Transactional
    public PlanResponse updateDay(long userId, long dayId, DayRequest request) {
        TrainingPlan plan = plan(userId);
        PlanDay day = editableDay(plan, dayId);
        requireFreeWeekday(plan, request.weekday(), day);
        lock.requireWeekdayUnlocked(plan.getUserId(), request.weekday());
        applyDay(day, request);
        return respond(plan);
    }

    @Transactional
    public PlanResponse deleteDay(long userId, long dayId) {
        TrainingPlan plan = plan(userId);
        editableDay(plan, dayId).setDeletedAt(Instant.now());
        return respond(plan);
    }

    @Transactional
    public PlanResponse addExercise(long userId, long dayId, AddExerciseRequest request) {
        TrainingPlan plan = plan(userId);
        PlanDay day = editableDay(plan, dayId);
        if (day.activeExercises().size() >= MAX_EXERCISES) {
            throw new ApiException(HttpStatus.CONFLICT, "Trénink může mít nejvýše " + MAX_EXERCISES + " cviků.");
        }
        if (exerciseService.summaries(List.of(request.exerciseId())).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Cvik nenalezen.");
        }
        PlanExercise item = new PlanExercise();
        item.setDay(day);
        item.setExerciseId(request.exerciseId());
        item.setSortOrder(day.getExercises().stream().mapToInt(PlanExercise::getSortOrder).max().orElse(-1) + 1);
        item.setRole(switch (request.kind()) {
            case REPS -> ExerciseRole.ACCESSORY;
            case TIMED -> ExerciseRole.TIMED;
            case CARDIO -> ExerciseRole.CARDIO;
        });
        applyPrescription(item, request.prescription());
        day.getExercises().add(item);
        day.setEstimatedMinutes(estimate(day));
        return respond(plan);
    }

    /** Changes sets, reps, rest or duration; the exercise and its kind stay. */
    @Transactional
    public PlanResponse updateExercise(long userId, long dayId, long itemId, UpdateExerciseRequest request) {
        TrainingPlan plan = plan(userId);
        PlanDay day = editableDay(plan, dayId);
        applyPrescription(item(day, itemId), request.prescription());
        day.setEstimatedMinutes(estimate(day));
        return respond(plan);
    }

    @Transactional
    public PlanResponse deleteExercise(long userId, long dayId, long itemId) {
        TrainingPlan plan = plan(userId);
        PlanDay day = editableDay(plan, dayId);
        item(day, itemId).setDeletedAt(Instant.now());
        day.setEstimatedMinutes(estimate(day));
        return respond(plan);
    }

    /** Swaps the exercise with its neighbour. At either end nothing changes. */
    @Transactional
    public PlanResponse moveExercise(long userId, long dayId, long itemId, Direction direction) {
        TrainingPlan plan = plan(userId);
        PlanDay day = editableDay(plan, dayId);
        List<PlanExercise> ordered = day.activeExercises().stream()
                .sorted(Comparator.comparingInt(PlanExercise::getSortOrder)).toList();
        int from = ordered.indexOf(item(day, itemId));
        int to = direction == Direction.UP ? from - 1 : from + 1;
        if (to >= 0 && to < ordered.size()) {
            int order = ordered.get(from).getSortOrder();
            ordered.get(from).setSortOrder(ordered.get(to).getSortOrder());
            ordered.get(to).setSortOrder(order);
        }
        return respond(plan);
    }

    /** One workout per weekday: the exercises of a day are ticked off one by one. A deleted workout frees its day. */
    private static void requireFreeWeekday(TrainingPlan plan, int weekday, PlanDay except) {
        if (plan.activeDays().stream().anyMatch(d -> d != except && d.getWeekday() == weekday)) {
            throw new ApiException(HttpStatus.CONFLICT, "V tento den už trénink máte.");
        }
    }

    private static void applyDay(PlanDay day, DayRequest request) {
        day.setName(request.name().trim());
        day.setWeekday(request.weekday());
        String focus = request.focus() == null ? "" : request.focus().trim();
        day.setFocus(focus.isEmpty() ? null : focus);
    }

    /** Required fields depend on the kind: reps for MAIN and ACCESSORY, seconds for TIMED, minutes for CARDIO. */
    private static void applyPrescription(PlanExercise item, Prescription p) {
        switch (item.getRole()) {
            case MAIN, ACCESSORY -> {
                if (p.sets() == null || p.repsMin() == null || p.repsMax() == null) {
                    throw badRequest("Zadejte počet sérií a opakování.");
                }
                if (p.repsMax() < p.repsMin()) {
                    throw badRequest("Maximum opakování nesmí být menší než minimum.");
                }
                item.setSets(p.sets());
                item.setRepsMin(p.repsMin());
                item.setRepsMax(p.repsMax());
                item.setRestSeconds(p.restSeconds() != null ? p.restSeconds() : DEFAULT_REST_SECONDS);
                item.setDurationSeconds(null);
            }
            case TIMED -> {
                if (p.sets() == null || p.durationSeconds() == null) {
                    throw badRequest("Zadejte počet sérií a délku série.");
                }
                item.setSets(p.sets());
                item.setRepsMin(null);
                item.setRepsMax(null);
                item.setRestSeconds(p.restSeconds() != null ? p.restSeconds() : DEFAULT_TIMED_REST_SECONDS);
                item.setDurationSeconds(p.durationSeconds());
            }
            case CARDIO -> {
                if (p.durationSeconds() == null || p.durationSeconds() < MIN_CARDIO_SECONDS) {
                    throw badRequest("Kardio musí trvat alespoň minutu.");
                }
                item.setSets(1);
                item.setRepsMin(null);
                item.setRepsMax(null);
                item.setRestSeconds(0);
                item.setDurationSeconds(p.durationSeconds());
            }
        }
    }

    /** Same estimate as the generator uses; a workout without exercises takes no time. */
    static int estimate(PlanDay day) {
        List<PlanGenerator.Item> items = day.activeExercises().stream()
                .map(e -> new PlanGenerator.Item(e.getExerciseId(), e.getRole(), e.getSets(), e.getRepsMin(),
                        e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds()))
                .toList();
        return items.isEmpty() ? 0 : PlanGenerator.minutes(items);
    }

    private PlanResponse respond(TrainingPlan plan) {
        plans.flush();
        return mapper.toResponse(plan);
    }

    private TrainingPlan plan(long userId) {
        return plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, TrainingPlanService.NO_PLAN));
    }

    private static PlanDay day(TrainingPlan plan, long dayId) {
        return plan.activeDays().stream().filter(d -> d.getId() != null && d.getId() == dayId).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Trénink nenalezen."));
    }

    /** The workout, unless it is locked by ticks of this week. */
    private PlanDay editableDay(TrainingPlan plan, long dayId) {
        PlanDay day = day(plan, dayId);
        lock.requireDayUnlocked(plan.getUserId(), day);
        return day;
    }

    private static PlanExercise item(PlanDay day, long itemId) {
        return day.activeExercises().stream().filter(e -> e.getId() != null && e.getId() == itemId).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Cvik v tréninku nenalezen."));
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }
}
