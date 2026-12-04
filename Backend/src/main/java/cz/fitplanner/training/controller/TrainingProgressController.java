package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.training.dto.TrainingDtos.LastSets;
import cz.fitplanner.training.dto.TrainingDtos.LogSetsRequest;
import cz.fitplanner.training.dto.TrainingDtos.MarkDoneRequest;
import cz.fitplanner.training.dto.TrainingDtos.ProgressResponse;
import cz.fitplanner.training.dto.TrainingDtos.RateRequest;
import cz.fitplanner.training.service.TrainingProgressService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Exercises ticked off on a day, their logged sets, the record of that day and the progress of that week. */
@RestController
@RequestMapping("/api/training/progress")
@RequiredArgsConstructor
public class TrainingProgressController {

    private final TrainingProgressService progressService;

    @GetMapping
    public ProgressResponse progress(Authentication authentication,
                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return progressService.progress(CurrentUser.id(authentication), date);
    }

    /** Ticks (done = true) or unticks the plan exercise on the given date. */
    @PutMapping("/{itemId}")
    public ProgressResponse mark(Authentication authentication, @PathVariable long itemId,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                 @Valid @RequestBody MarkDoneRequest request) {
        return progressService.mark(CurrentUser.id(authentication), date, itemId, request.done());
    }

    /** Logs the sets (reps and weight) of the plan exercise on the given date and how hard they were; it also ticks it. */
    @PutMapping("/{itemId}/sets")
    public ProgressResponse logSets(Authentication authentication, @PathVariable long itemId,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                    @Valid @RequestBody LogSetsRequest request) {
        return progressService.logSets(CurrentUser.id(authentication), date, itemId, request.sets(), request.effort());
    }

    /** How hard the timed plan exercise was on the given date, null to take it back; it also ticks it. */
    @PutMapping("/{itemId}/effort")
    public ProgressResponse rate(Authentication authentication, @PathVariable long itemId,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                 @RequestBody RateRequest request) {
        return progressService.rate(CurrentUser.id(authentication), date, itemId, request.effort());
    }

    /**
     * What the user did in the wger exercise the last time before the given day, to start from. With sets and repsMin
     * (what is planned now) also what to try this time.
     */
    @GetMapping("/last-sets")
    public LastSets lastSets(Authentication authentication, @RequestParam int exerciseId,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate before,
                             @RequestParam(required = false) Integer sets,
                             @RequestParam(required = false) Integer repsMin,
                             @RequestParam(required = false) Integer repsMax) {
        return progressService.lastSets(CurrentUser.id(authentication), exerciseId, before, sets, repsMin, repsMax);
    }

    /** Takes back every tick of the day: its record is removed and the workout is unlocked. */
    @DeleteMapping
    public ProgressResponse clear(Authentication authentication,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return progressService.clear(CurrentUser.id(authentication), date);
    }
}
