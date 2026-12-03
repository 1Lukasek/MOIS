package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.common.PageResponse;
import cz.fitplanner.training.dto.TrainingDtos.HistoryEntry;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutRecord;
import cz.fitplanner.training.service.TrainingHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The workouts the user has done, newest first. */
@RestController
@RequestMapping("/api/training/history")
@RequiredArgsConstructor
public class TrainingHistoryController {

    private final TrainingHistoryService history;

    @GetMapping
    public PageResponse<HistoryEntry> list(Authentication authentication,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return history.list(CurrentUser.id(authentication), page, size);
    }

    /** The workout as it was planned that day, with what was ticked off. */
    @GetMapping("/{id}")
    public WorkoutRecord get(Authentication authentication, @PathVariable long id) {
        return history.get(CurrentUser.id(authentication), id);
    }

    /** Removes the record, like taking back all of its ticks. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable long id) {
        history.delete(CurrentUser.id(authentication), id);
    }
}
