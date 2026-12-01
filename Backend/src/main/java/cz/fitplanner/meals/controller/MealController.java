package cz.fitplanner.meals.controller;

import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.meals.dto.MealDtos.ApplyMealPlanRequest;
import cz.fitplanner.meals.dto.MealDtos.CreateMealRequest;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.service.MealPlanGenerator;
import cz.fitplanner.meals.service.MealService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meals")
@RequiredArgsConstructor
public class MealController {

    private final MealService mealService;
    private final MealPlanGenerator mealPlanGenerator;

    @GetMapping("/presets")
    public List<MealPlanGenerator.PresetSummary> presets() {
        return mealPlanGenerator.presets();
    }

    @GetMapping("/plan")
    public MealPlanGenerator.Plan plan(
            Authentication authentication,
            @RequestParam String preset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer mealsPerDay) {
        return mealService.generatePlan(CurrentUser.id(authentication), preset,
                date == null ? LocalDate.now() : date, mealsPerDay);
    }

    @PostMapping("/plan")
    @ResponseStatus(HttpStatus.CREATED)
    public List<MealResponse> applyPlan(
            Authentication authentication,
            @Valid @RequestBody ApplyMealPlanRequest request) {
        return mealService.applyGeneratedPlan(CurrentUser.id(authentication), request);
    }

    @GetMapping
    public List<MealResponse> forDate(
            Authentication authentication,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return mealService.forDate(CurrentUser.id(authentication), date);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MealResponse create(Authentication authentication, @Valid @RequestBody CreateMealRequest request) {
        return mealService.create(CurrentUser.id(authentication), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable long id) {
        mealService.delete(CurrentUser.id(authentication), id);
    }
}
