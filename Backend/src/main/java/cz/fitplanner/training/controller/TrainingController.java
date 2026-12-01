package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.training.dto.TrainingDtos.AddExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.CreatePlanRequest;
import cz.fitplanner.training.dto.TrainingDtos.DayRequest;
import cz.fitplanner.training.dto.TrainingDtos.MoveExerciseRequest;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.UpdateExerciseRequest;
import cz.fitplanner.training.service.PlanEditService;
import cz.fitplanner.training.service.TrainingPlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The current plan of the logged-in user and its workouts and exercises. */
@RestController
@RequestMapping("/api/training/plan")
@RequiredArgsConstructor
public class TrainingController {

    private final TrainingPlanService planService;
    private final PlanEditService editService;

    /** 404 when the user has no plan. */
    @GetMapping
    public PlanResponse current(Authentication authentication) {
        return planService.current(CurrentUser.id(authentication));
    }

    /** Generates a plan from the given settings (or the profile), or creates an empty one. It replaces the current plan. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse create(Authentication authentication, @Valid @RequestBody CreatePlanRequest request) {
        return planService.create(CurrentUser.id(authentication), request);
    }

    /** Removes the plan from sight; it stays stored. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication) {
        planService.delete(CurrentUser.id(authentication));
    }

    @PostMapping("/days")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addDay(Authentication authentication, @Valid @RequestBody DayRequest request) {
        return editService.addDay(CurrentUser.id(authentication), request);
    }

    @PutMapping("/days/{dayId}")
    public PlanResponse updateDay(Authentication authentication, @PathVariable long dayId,
                                  @Valid @RequestBody DayRequest request) {
        return editService.updateDay(CurrentUser.id(authentication), dayId, request);
    }

    /** Removes the workout from sight; it stays stored. */
    @DeleteMapping("/days/{dayId}")
    public PlanResponse deleteDay(Authentication authentication, @PathVariable long dayId) {
        return editService.deleteDay(CurrentUser.id(authentication), dayId);
    }

    @PostMapping("/days/{dayId}/exercises")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addExercise(Authentication authentication, @PathVariable long dayId,
                                    @Valid @RequestBody AddExerciseRequest request) {
        return editService.addExercise(CurrentUser.id(authentication), dayId, request);
    }

    @PutMapping("/days/{dayId}/exercises/{itemId}")
    public PlanResponse updateExercise(Authentication authentication, @PathVariable long dayId,
                                       @PathVariable long itemId, @Valid @RequestBody UpdateExerciseRequest request) {
        return editService.updateExercise(CurrentUser.id(authentication), dayId, itemId, request);
    }

    /** Removes the exercise from sight; it stays stored. */
    @DeleteMapping("/days/{dayId}/exercises/{itemId}")
    public PlanResponse deleteExercise(Authentication authentication, @PathVariable long dayId,
                                       @PathVariable long itemId) {
        return editService.deleteExercise(CurrentUser.id(authentication), dayId, itemId);
    }

    @PostMapping("/days/{dayId}/exercises/{itemId}/move")
    public PlanResponse moveExercise(Authentication authentication, @PathVariable long dayId,
                                     @PathVariable long itemId, @Valid @RequestBody MoveExerciseRequest request) {
        return editService.moveExercise(CurrentUser.id(authentication), dayId, itemId, request.direction());
    }
}
