package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.service.TrainingPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/training")
@RequiredArgsConstructor
public class TrainingController {

    private final TrainingPlanService trainingPlanService;

    /** The active plan, 404 if the user has none yet. */
    @GetMapping("/plan")
    public PlanResponse active(Authentication authentication) {
        return trainingPlanService.active(CurrentUser.id(authentication));
    }

    /** Generates a new plan from the user's profile; the previous one is archived. */
    @PostMapping("/plan")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse generate(Authentication authentication) {
        return trainingPlanService.generate(CurrentUser.id(authentication));
    }
}
