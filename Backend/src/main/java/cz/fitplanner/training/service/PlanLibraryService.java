package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.dto.TrainingDtos.LibraryResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSummary;
import cz.fitplanner.training.dto.TrainingDtos.WeekSummary;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What can start a new plan besides generating one: plans the user saved for later, plans they followed and then
 * replaced (the history), and past weeks rebuilt from the recorded workouts. Picking any of them makes a copy, so the
 * original stays as it was. Removing one from the lists only marks it deleted, nothing is erased.
 */
@Service
@RequiredArgsConstructor
public class PlanLibraryService {

    /** How many followed plans the history lists. */
    static final int LISTED = 10;
    /** How many weeks back the history of workouts reaches. */
    static final int WEEKS = 12;
    static final String NOT_FOUND = "Plán nenalezen.";

    private final TrainingPlanRepository plans;
    private final WorkoutSessionRepository sessions;
    private final PlanMapper mapper;

    @Transactional(readOnly = true)
    public LibraryResponse library(long userId) {
        List<PlanSummary> saved = plans.findAllByUserIdAndSavedAtIsNotNullAndDeletedAtIsNullOrderByCreatedAtDescIdDesc(userId)
                .stream().map(p -> mapper.toSummary(p, 0)).toList();
        List<PlanSummary> finished = plans.findUsed(userId, PlanStatus.ARCHIVED).stream().limit(LISTED)
                .map(p -> mapper.toSummary(p, (int) sessions.countForPlan(p.getId()))).toList();
        return new LibraryResponse(saved, finished, weeks(userId));
    }

    /** Saves a copy of the current plan for later. The plan itself carries on. */
    @Transactional
    public PlanSummary save(long userId, String name) {
        TrainingPlan current = plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, TrainingPlanService.NO_PLAN));
        return mapper.toSummary(keepCopy(current, name), 0);
    }

    /** Removes a saved or followed plan from the lists. It can't be picked again, but stays stored. */
    @Transactional
    public void remove(long userId, long planId) {
        listed(userId, planId).setDeletedAt(Instant.now());
    }

    /** Stores a copy of the plan among the saved ones. */
    TrainingPlan keepCopy(TrainingPlan plan, String name) {
        TrainingPlan copy = copy(plan, PlanStatus.ARCHIVED, savedName(plan, name));
        copy.setSavedAt(Instant.now());
        return plans.save(copy);
    }

    /** A new, unsaved copy of a saved or followed plan, ready to become the current one. */
    TrainingPlan copyOf(long userId, long planId) {
        return copy(listed(userId, planId), PlanStatus.ACTIVE, null);
    }

    /** A new manual plan made of the workouts recorded in the week of the date, one workout per recorded day. */
    TrainingPlan fromWeek(long userId, LocalDate week) {
        LocalDate monday = weekOf(week);
        List<WorkoutSession> records = sessions.findAllByUserIdAndDoneOnBetween(userId, monday, monday.plusDays(6))
                .stream().sorted(Comparator.comparing(WorkoutSession::getDoneOn)).toList();
        if (records.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "V tom týdnu nemáte žádný odcvičený trénink.");
        }
        TrainingPlan plan = new TrainingPlan();
        plan.setUserId(userId);
        plan.setSource(PlanSource.MANUAL);
        int index = 1;
        for (WorkoutSession record : records) {
            PlanDay day = new PlanDay();
            day.setPlan(plan);
            day.setDayIndex(index++);
            day.setWeekday(record.getDoneOn().getDayOfWeek().getValue());
            day.setName(record.getTitle());
            List<SessionExercise> items = record.getExercises().stream()
                    .sorted(Comparator.comparingInt(SessionExercise::getSortOrder)).toList();
            int order = 0;
            for (SessionExercise item : items) {
                PlanExercise exercise = new PlanExercise();
                exercise.setDay(day);
                exercise.setSortOrder(order++);
                exercise.setExerciseId(item.getExerciseId());
                exercise.setRole(item.getRole());
                exercise.setSets(item.getSets());
                exercise.setRepsMin(item.getRepsMin());
                exercise.setRepsMax(item.getRepsMax());
                exercise.setRestSeconds(item.getRestSeconds());
                exercise.setDurationSeconds(item.getDurationSeconds());
                day.getExercises().add(exercise);
            }
            day.setEstimatedMinutes(items.isEmpty() ? 0 : PlanGenerator.minutes(items.stream()
                    .map(e -> new PlanGenerator.Item(e.getExerciseId(), e.getRole(), e.getSets(), e.getRepsMin(),
                            e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds()))
                    .toList()));
            plan.getDays().add(day);
        }
        return plan;
    }

    /** Copies the plan as the user sees it: workouts and exercises they removed stay behind. */
    static TrainingPlan copy(TrainingPlan source, PlanStatus status, String name) {
        TrainingPlan copy = new TrainingPlan();
        copy.setUserId(source.getUserId());
        copy.setSource(PlanMapper.sourceOf(source));
        copy.setStatus(status);
        copy.setName(name);
        copy.setLevel(source.getLevel());
        copy.setGoal(source.getGoal());
        copy.setDaysPerWeek(source.getDaysPerWeek());
        copy.setWorkoutMinutes(source.getWorkoutMinutes());
        copy.setSetup(source.getSetup());
        for (PlanDay day : source.activeDays()) {
            PlanDay dayCopy = new PlanDay();
            dayCopy.setPlan(copy);
            dayCopy.setDayIndex(day.getDayIndex());
            dayCopy.setWeekday(day.getWeekday());
            dayCopy.setDayType(day.getDayType());
            dayCopy.setName(PlanMapper.titleOf(day));
            dayCopy.setFocus(day.getFocus());
            dayCopy.setEstimatedMinutes(day.getEstimatedMinutes());
            for (PlanExercise exercise : day.activeExercises()) {
                PlanExercise exerciseCopy = new PlanExercise();
                exerciseCopy.setDay(dayCopy);
                exerciseCopy.setSortOrder(exercise.getSortOrder());
                exerciseCopy.setExerciseId(exercise.getExerciseId());
                exerciseCopy.setRole(exercise.getRole());
                exerciseCopy.setSets(exercise.getSets());
                exerciseCopy.setRepsMin(exercise.getRepsMin());
                exerciseCopy.setRepsMax(exercise.getRepsMax());
                exerciseCopy.setRestSeconds(exercise.getRestSeconds());
                exerciseCopy.setDurationSeconds(exercise.getDurationSeconds());
                dayCopy.getExercises().add(exerciseCopy);
            }
            copy.getDays().add(dayCopy);
        }
        return copy;
    }

    private TrainingPlan listed(long userId, long planId) {
        return plans.findByIdAndUserId(planId, userId)
                .filter(p -> p.getStatus() == PlanStatus.ARCHIVED && p.getDeletedAt() == null)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    /** The given name, or "Plán z 1. 12. 2026" after the day the plan was made. */
    private static String savedName(TrainingPlan plan, String name) {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        LocalDate made = plan.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
        return "Plán z " + made.getDayOfMonth() + ". " + made.getMonthValue() + ". " + made.getYear();
    }

    /** Past weeks that have recorded workouts, the latest first. */
    private List<WeekSummary> weeks(long userId) {
        LocalDate from = weekOf(LocalDate.now().minusWeeks(WEEKS));
        Map<LocalDate, List<WorkoutSession>> byWeek = sessions
                .findAllByUserIdAndDoneOnGreaterThanEqualOrderByDoneOnDesc(userId, from).stream()
                .collect(Collectors.groupingBy(s -> weekOf(s.getDoneOn()), LinkedHashMap::new, Collectors.toList()));
        return byWeek.entrySet().stream()
                .map(e -> new WeekSummary(e.getKey(), e.getValue().size(), e.getValue().stream()
                        .sorted(Comparator.comparing(WorkoutSession::getDoneOn))
                        .map(WorkoutSession::getTitle).toList()))
                .toList();
    }

    private static LocalDate weekOf(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
