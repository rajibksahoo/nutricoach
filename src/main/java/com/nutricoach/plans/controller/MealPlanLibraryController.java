package com.nutricoach.plans.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.plans.dto.*;
import com.nutricoach.plans.service.MealPlanLibraryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Meal Plan Library", description = "Reusable meal plans, and saving, copying and assigning whole plans")
public class MealPlanLibraryController {

    private final MealPlanLibraryService libraryService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/library/meal-plans")
    @Operation(summary = "List the coach's reusable meal plans")
    public ResponseEntity<ApiResponse<List<LibraryMealPlanResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(libraryService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/api/v1/library/meal-plans")
    @Operation(summary = "Create an empty reusable meal plan")
    public ResponseEntity<ApiResponse<MealPlanSummaryResponse>> create(
            @Valid @RequestBody CreateLibraryMealPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Meal plan created",
                libraryService.create(securityUtils.getCurrentCoachId(), request.name())));
    }

    @PostMapping("/api/v1/library/meal-plans/{planId}/assign")
    @Operation(summary = "Give clients their own copy of a library plan",
            description = "Each copy becomes that client's active plan; the plan it replaces is marked completed.")
    public ResponseEntity<ApiResponse<List<MealPlanSummaryResponse>>> assign(
            @PathVariable UUID planId, @Valid @RequestBody AssignMealPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Meal plan assigned",
                libraryService.assign(planId, securityUtils.getCurrentCoachId(), request.clientIds())));
    }

    @PutMapping("/api/v1/meal-plans/{planId}/content")
    @Operation(summary = "Save a whole meal plan", description = "Replaces the plan's name, notes, target, days, meals and food.")
    public ResponseEntity<ApiResponse<MealPlanSummaryResponse>> save(
            @PathVariable UUID planId, @Valid @RequestBody SaveMealPlanRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Meal plan saved",
                libraryService.save(planId, securityUtils.getCurrentCoachId(), request)));
    }

    @PostMapping("/api/v1/meal-plans/{planId}/copy-to-library")
    @Operation(summary = "Copy a plan into the library", description = "Works for library plans and for a client's plan.")
    public ResponseEntity<ApiResponse<MealPlanSummaryResponse>> copyToLibrary(@PathVariable UUID planId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Meal plan copied",
                libraryService.copyToLibrary(planId, securityUtils.getCurrentCoachId())));
    }
}
