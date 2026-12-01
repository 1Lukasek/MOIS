package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.entity.DayType;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.PlanExercise;
import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import cz.fitplanner.training.repository.TrainingPlanRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class TrainingPlanServiceTest {

    private final ProfileService profiles = mock(ProfileService.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TemplateCatalog templates = new TemplateCatalog();
    private final TrainingPlanService service =
            new TrainingPlanService(profiles, exercises, templates, new PlanGenerator(templates), plans);

    @Test
    void generatesPlanFromProfileAndArchivesThePreviousOne() {
        when(profiles.get(5L)).thenReturn(profile(new Goals(Goal.MUSCLE_GAIN, ExperienceLevel.INTERMEDIATE, 4, null,
                60, Set.of(), true)));
        when(exercises.summaries(any())).thenReturn(catalog());
        TrainingPlan old = new TrainingPlan();
        old.setUserId(5L);
        when(plans.findAllByUserIdAndStatus(5L, PlanStatus.ACTIVE)).thenReturn(List.of(old));
        when(plans.save(any())).thenAnswer(inv -> {
            TrainingPlan p = inv.getArgument(0);
            p.setId(9L);
            return p;
        });

        PlanResponse response = service.generate(5L);

        assertEquals(PlanStatus.ARCHIVED, old.getStatus());
        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(saved.capture());
        TrainingPlan plan = saved.getValue();
        assertEquals(PlanStatus.ACTIVE, plan.getStatus());
        assertEquals(5L, plan.getUserId());
        assertEquals(ExperienceLevel.INTERMEDIATE, plan.getLevel());
        assertEquals(Goal.MUSCLE_GAIN, plan.getGoal());
        assertEquals(4, plan.getDaysPerWeek());
        assertEquals(60, plan.getWorkoutMinutes());
        assertEquals("GYM", plan.getSetup());
        assertEquals(4, plan.getDays().size());
        assertEquals(plan, plan.getDays().getFirst().getPlan());
        PlanExercise first = plan.getDays().getFirst().getExercises().getFirst();
        assertEquals(73, first.getExerciseId());
        assertEquals(ExerciseRole.MAIN, first.getRole());
        assertEquals(plan.getDays().getFirst(), first.getDay());

        assertEquals(9L, response.id());
        assertEquals("Posilovna", response.setupTitle());
        DayResponse firstDay = response.days().getFirst();
        assertEquals(DayType.CHEST_TRICEPS, firstDay.type());
        assertEquals("Hrudník & triceps", firstDay.title());
        assertEquals("Cvik 73", firstDay.exercises().getFirst().name());
        assertEquals(List.of("Prsní svaly"), firstDay.exercises().getFirst().muscles());
    }

    @Test
    void incompleteProfileIsRejectedWithWhatIsMissing() {
        when(profiles.get(5L)).thenReturn(profile(new Goals(null, null, null, null, null, Set.of(), false)));

        ApiException ex = assertThrows(ApiException.class, () -> service.generate(5L));

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, ex.getStatus());
        assertEquals("Pro vytvoření plánu doplňte: hlavní cíl, tréninkovou úroveň, počet tréninků týdně, délku tréninku, "
                + "vybavení.", ex.getMessage());
        verify(plans, never()).save(any());
    }

    @Test
    void emptyExerciseCatalogMeansTryLater() {
        when(profiles.get(5L)).thenReturn(profile(new Goals(Goal.FITNESS, ExperienceLevel.BEGINNER, 3, null, 45,
                Set.of(7), false)));
        when(exercises.summaries(any())).thenReturn(Map.of());

        ApiException ex = assertThrows(ApiException.class, () -> service.generate(5L));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verify(plans, never()).save(any());
    }

    @Test
    void activePlanIsNotFoundBeforeTheFirstGeneration() {
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDesc(5L, PlanStatus.ACTIVE)).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () -> service.active(5L));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void activePlanShowsPlaceholderForExercisesRemovedFromTheCatalog() {
        TrainingPlan plan = new TrainingPlan();
        plan.setId(3L);
        plan.setSetup("RETIRED");
        PlanDay day = new PlanDay();
        day.setPlan(plan);
        day.setDayType(DayType.CARDIO);
        PlanExercise gone = new PlanExercise();
        gone.setDay(day);
        gone.setExerciseId(999_999);
        gone.setRole(ExerciseRole.CARDIO);
        gone.setSets(1);
        gone.setDurationSeconds(600);
        day.getExercises().add(gone);
        plan.getDays().add(day);
        when(plans.findFirstByUserIdAndStatusOrderByCreatedAtDesc(5L, PlanStatus.ACTIVE)).thenReturn(Optional.of(plan));
        when(exercises.summaries(any())).thenReturn(Map.of());

        PlanResponse response = service.active(5L);

        assertEquals("RETIRED", response.setupTitle());
        assertEquals(TrainingPlanService.MISSING_EXERCISE, response.days().getFirst().exercises().getFirst().name());
        assertTrue(response.days().getFirst().exercises().getFirst().muscles().isEmpty());
    }

    private static ProfileResponse profile(Goals goals) {
        return new ProfileResponse(null, goals, null);
    }

    /** Every template exercise exists, named "Cvik <id>", chest for all. */
    private Map<Integer, ExerciseSummary> catalog() {
        Map<Integer, ExerciseSummary> result = new HashMap<>();
        for (int id : templates.exerciseIds()) {
            result.put(id, new ExerciseSummary(id, "Cvik " + id, null, List.of(new Named(4, "Prsní svaly")), List.of(),
                    List.of()));
        }
        return result;
    }
}
