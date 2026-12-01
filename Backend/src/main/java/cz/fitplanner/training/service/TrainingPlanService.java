package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.CreatePlanRequest;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSettings;
import cz.fitplanner.training.dto.TrainingDtos.PreviousPlan;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanSource;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The user's plan: one current plan. A new plan replaces it, and the old one ends (it goes to the history), is saved
 * as well, or is deleted, as the user chooses. Deleting the plan removes it for good from the user's view. Nothing is
 * erased, so that statistics built on it stay right; what was done under a plan lives on as workout records.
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
    private final PlanLibraryService library;

    @Transactional(readOnly = true)
    public PlanResponse current(long userId) {
        return mapper.toResponse(plans.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, PlanStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NO_PLAN)));
    }

    /**
     * Creates the new plan and retires the current one. A plan that cannot be created leaves the current one alone.
     * The new plan is a copy of a saved or finished plan, or rebuilt from a past week, or empty, or generated.
     */
    @Transactional
    public PlanResponse create(long userId, CreatePlanRequest request) {
        List<TrainingPlan> current = plans.findAllByUserIdAndStatus(userId, PlanStatus.ACTIVE);
        TrainingPlan plan;
        if (request.fromPlanId() != null) {
            plan = library.copyOf(userId, request.fromPlanId());
        } else if (request.fromWeek() != null) {
            plan = library.fromWeek(userId, request.fromWeek());
        } else {
            plan = request.empty()
                    ? new TrainingPlan()
                    : generated(request.settings() != null ? request.settings() : profileSettings(userId));
            plan.setSource(request.empty() ? PlanSource.MANUAL : PlanSource.GENERATED);
        }
        plan.setUserId(userId);
        retire(current, request.previous(), request.savedName());
        plan.setStatus(PlanStatus.ACTIVE);
        return mapper.toResponse(plans.save(plan));
    }

    /** Removes the current plan for good from the user's view; it stays stored. */
    @Transactional
    public void delete(long userId) {
        List<TrainingPlan> current = plans.findAllByUserIdAndStatus(userId, PlanStatus.ACTIVE);
        if (current.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, NO_PLAN);
        }
        retire(current, PreviousPlan.DELETE, null);
    }

    /** The plan stops being the current one: it ends (default), ends and is saved too, or is deleted. */
    private void retire(List<TrainingPlan> current, PreviousPlan previous, String savedName) {
        PreviousPlan how = previous == null ? PreviousPlan.FINISH : previous;
        Instant now = Instant.now();
        for (TrainingPlan plan : current) {
            if (how == PreviousPlan.SAVE) {
                library.keepCopy(plan, savedName);
            }
            plan.setStatus(PlanStatus.ARCHIVED);
            plan.setEndedAt(now);
            if (how == PreviousPlan.DELETE) {
                plan.setDeletedAt(now);
            }
        }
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
