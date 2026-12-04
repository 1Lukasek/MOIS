package cz.fitplanner.training.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.training.dto.TrainingDtos.TrainingStatistics;
import cz.fitplanner.training.service.TrainingStatisticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the user has done over time, from the workout records. */
@RestController
@RequestMapping("/api/training/statistics")
@RequiredArgsConstructor
public class TrainingStatisticsController {

    private final TrainingStatisticsService statistics;

    @GetMapping
    public TrainingStatistics get(Authentication authentication) {
        return statistics.of(CurrentUser.id(authentication));
    }
}
