package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.training.dto.TrainingDtos.LibraryResponse;
import cz.fitplanner.training.dto.TrainingDtos.PlanSummary;
import cz.fitplanner.training.dto.TrainingDtos.SavePlanRequest;
import cz.fitplanner.training.service.PlanLibraryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Saved plans, followed plans and past weeks: what can start a new plan. */
@RestController
@RequestMapping("/api/training/library")
@RequiredArgsConstructor
public class PlanLibraryController {

    private final PlanLibraryService library;

    @GetMapping
    public LibraryResponse library(Authentication authentication) {
        return library.library(CurrentUser.id(authentication));
    }

    /** Saves a copy of the current plan for later. The name is optional. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlanSummary save(Authentication authentication, @Valid @RequestBody SavePlanRequest request) {
        return library.save(CurrentUser.id(authentication), request.name());
    }

    /** Removes a saved or followed plan from the lists; it stays stored. */
    @DeleteMapping("/{planId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(Authentication authentication, @PathVariable long planId) {
        library.remove(CurrentUser.id(authentication), planId);
    }
}
