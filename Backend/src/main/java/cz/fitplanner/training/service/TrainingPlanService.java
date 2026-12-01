package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.CreatePlanRequest;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSettings;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The user's plan: one current plan. A new plan replaces it and deleting it removes it from sight, but the old plan
 * is never erased (status ARCHIVED), so that statistics built on it stay right. Neither works while a workout of the
 * plan is locked by ticks of this week (see {@link WorkoutLock}).
 */
@Service
@RequiredArgsConstructor
public class TrainingPlanService {

    static final String NO_PLAN = "Zatím nemáte žádný plán.";

    private final ProfileService profileService;
    private final ExerciseService exerciseService;
    private final TemplateCatalog templates;
    private final PlanGenerator generator;
    private final TrainingPlanRepository plans;
    private final PlanMapper mapper;
    private final WorkoutLock lock;

    @Transactional(readOnly = true)
    public PlanResponse current(long userId) {
        return mapper.toResponse(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NO_PLAN)));
    }

    /** Creates the plan and archives the current one. A plan that cannot be created leaves the current one alone. */
    @Transactional
    public PlanResponse create(long userId, CreatePlanRequest request) {
        List<TrainingPlan> current = plans.findAllByUserIdAndStatus(userId, PlanStatus.ACTIVE);
        lock.requirePlanUnlocked(userId, current);
        TrainingPlan plan = request.empty()
                ? new TrainingPlan()
                : generated(request.settings() != null ? request.settings() : profileSettings(userId));
        plan.setSource(request.empty() ? PlanSource.MANUAL : PlanSource.GENERATED);
        plan.setUserId(userId);
        current.forEach(p -> p.setStatus(PlanStatus.ARCHIVED));
        plan.setStatus(PlanStatus.ACTIVE);
        return mapper.toResponse(plans.save(plan));
    }

    /** Hides the current plan, it stays stored. */
    @Transactional
    public void delete(long userId) {
        List<TrainingPlan> current = plans.findAllByUserIdAndStatus(userId, PlanStatus.ACTIVE);
        if (current.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, NO_PLAN);
        }
        lock.requirePlanUnlocked(userId, current);
        current.forEach(p -> p.setStatus(PlanStatus.ARCHIVED));
    }

    private PlanSettings profileSettings(long userId) {
        Goals g = profileService.get(userId).goals();
        List<String> missing = new ArrayList<>();
        if (g.goal() == null) {
            missing.add("hlavní cíl");
        }
        if (g.level() == null) {
            missing.add("tréninkovou úroveň");
        }
        if (g.workoutsPerWeek() == null) {
            missing.add("počet tréninků týdně");
        }
        if (g.workoutMinutes() == null) {
            missing.add("délku tréninku");
        }
        if (!g.gymAccess() && g.equipmentIds().isEmpty()) {
            missing.add("vybavení");
        }
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Pro vytvoření plánu doplňte: " + String.join(", ", missing) + ".");
        }
        return new PlanSettings(g.goal(), g.level(), g.workoutsPerWeek(), g.workoutMinutes(), g.equipmentIds(),
                g.gymAccess());
    }

    private TrainingPlan generated(PlanSettings s) {
        if (!s.gymAccess() && s.equipmentIds().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vyberte alespoň jedno vybavení.");
        }
        Map<Integer, ExerciseSummary> catalog = exerciseService.summaries(templates.exerciseIds());
        if (catalog.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Katalog cviků se ještě načítá, zkuste to za chvíli.");
        }
        PlanGenerator.Plan generated = generator.generate(
                new PlanGenerator.Request(s.level(), s.goal(), s.workoutsPerWeek(), s.workoutMinutes(),
                        s.gymAccess(), s.equipmentIds()),
                catalog::containsKey);

        TrainingPlan plan = new TrainingPlan();
        plan.setLevel(s.level());
        plan.setGoal(s.goal());
        plan.setDaysPerWeek(s.workoutsPerWeek());
        plan.setWorkoutMinutes(s.workoutMinutes());
        plan.setSetup(generated.setup().key());
        for (PlanGenerator.Day d : generated.days()) {
            PlanDay day = new PlanDay();
            day.setPlan(plan);
            day.setDayIndex(d.index());
            day.setWeekday(d.weekday());
            day.setDayType(d.type());
            day.setName(d.type().title());
            day.setEstimatedMinutes(d.estimatedMinutes());
            int order = 0;
            for (PlanGenerator.Item i : d.items()) {
                PlanExercise exercise = new PlanExercise();
                exercise.setDay(day);
                exercise.setSortOrder(order++);
                exercise.setExerciseId(i.exerciseId());
                exercise.setRole(i.role());
                exercise.setSets(i.sets());
                exercise.setRepsMin(i.repsMin());
                exercise.setRepsMax(i.repsMax());
                exercise.setRestSeconds(i.restSeconds());
                exercise.setDurationSeconds(i.durationSeconds());
                day.getExercises().add(exercise);
            }
            plan.getDays().add(day);
        }
        return plan;
    }
}
