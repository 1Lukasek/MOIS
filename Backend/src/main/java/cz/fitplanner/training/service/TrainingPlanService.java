package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import cz.fitplanner.training.service.TemplateCatalog.Setup;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TrainingPlanService {

    static final String MISSING_EXERCISE = "Cvik už není v katalogu";

    private final ProfileService profileService;
    private final ExerciseService exerciseService;
    private final TemplateCatalog templates;
    private final PlanGenerator generator;
    private final TrainingPlanRepository plans;

    /** Generates a plan from the user's profile and makes it the active one; the previous plan is archived. */
    @Transactional
    public PlanResponse generate(long userId) {
        Goals goals = profileService.get(userId).goals();
        requireComplete(goals);

        Map<Integer, ExerciseSummary> catalog = exerciseService.summaries(templates.exerciseIds());
        if (catalog.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Katalog cviků se ještě načítá, zkuste to za chvíli.");
        }
        PlanGenerator.Plan generated = generator.generate(
                new PlanGenerator.Request(goals.level(), goals.goal(), goals.workoutsPerWeek(),
                        goals.workoutMinutes(), goals.gymAccess(), goals.equipmentIds()),
                catalog::containsKey);

        plans.findAllByUserIdAndStatus(userId, PlanStatus.ACTIVE).forEach(p -> p.setStatus(PlanStatus.ARCHIVED));
        TrainingPlan saved = plans.save(toEntity(userId, goals, generated));
        return toResponse(saved, catalog);
    }

    @Transactional(readOnly = true)
    public PlanResponse active(long userId) {
        TrainingPlan plan = plans.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, PlanStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Tréninkový plán zatím nebyl vytvořen."));
        Set<Integer> ids = new HashSet<>();
        plan.getDays().forEach(d -> d.getExercises().forEach(e -> ids.add(e.getExerciseId())));
        return toResponse(plan, exerciseService.summaries(ids));
    }

    private static void requireComplete(Goals g) {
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
    }

    private static TrainingPlan toEntity(long userId, Goals goals, PlanGenerator.Plan generated) {
        TrainingPlan plan = new TrainingPlan();
        plan.setUserId(userId);
        plan.setLevel(goals.level());
        plan.setGoal(goals.goal());
        plan.setDaysPerWeek(goals.workoutsPerWeek());
        plan.setWorkoutMinutes(goals.workoutMinutes());
        plan.setSetup(generated.setup().key());
        for (PlanGenerator.Day d : generated.days()) {
            PlanDay day = new PlanDay();
            day.setPlan(plan);
            day.setDayIndex(d.index());
            day.setWeekday(d.weekday());
            day.setDayType(d.type());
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

    private PlanResponse toResponse(TrainingPlan plan, Map<Integer, ExerciseSummary> catalog) {
        List<DayResponse> days = plan.getDays().stream()
                .map(d -> new DayResponse(d.getDayIndex(), d.getWeekday(), d.getDayType(), d.getDayType().title(),
                        d.getEstimatedMinutes(),
                        d.getExercises().stream().map(e -> toItem(e, catalog.get(e.getExerciseId()))).toList()))
                .toList();
        String setupTitle = templates.setups().stream()
                .filter(s -> s.key().equals(plan.getSetup())).map(Setup::title).findFirst()
                .orElse(plan.getSetup());
        return new PlanResponse(plan.getId(), plan.getCreatedAt(), plan.getLevel(), plan.getGoal(),
                plan.getDaysPerWeek(), plan.getWorkoutMinutes(), plan.getSetup(), setupTitle, days);
    }

    private static ExerciseItem toItem(PlanExercise e, ExerciseSummary summary) {
        return new ExerciseItem(e.getExerciseId(),
                summary == null ? MISSING_EXERCISE : summary.name(),
                summary == null ? List.of() : summary.muscles().stream().map(Named::name).toList(),
                e.getRole(), e.getSets(), e.getRepsMin(), e.getRepsMax(), e.getRestSeconds(), e.getDurationSeconds());
    }
}
