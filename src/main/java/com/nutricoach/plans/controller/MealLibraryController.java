package com.nutricoach.plans.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.plans.dto.LibraryMealResponse;
import com.nutricoach.plans.dto.SaveLibraryMealRequest;
import com.nutricoach.plans.service.MealLibraryService;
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
@RequestMapping("/api/v1/library/meals")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Meal Library", description = "Whole dishes with ingredients and a recipe")
@SecurityRequirement(name = "bearerAuth")
public class MealLibraryController {

    private final MealLibraryService mealLibraryService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "List meals", description = "Built-in meals plus the coach's own, with ingredients and recipe")
    public ResponseEntity<ApiResponse<List<LibraryMealResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(mealLibraryService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping
    @Operation(summary = "Add one of the coach's own meals")
    public ResponseEntity<ApiResponse<LibraryMealResponse>> create(@Valid @RequestBody SaveLibraryMealRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Meal added",
                mealLibraryService.create(securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update one of the coach's own meals", description = "Plans already using it are not changed")
    public ResponseEntity<ApiResponse<LibraryMealResponse>> update(
            @PathVariable UUID id, @Valid @RequestBody SaveLibraryMealRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Meal updated",
                mealLibraryService.update(id, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove one of the coach's own meals (soft delete)")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        mealLibraryService.delete(id, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Meal removed", null));
    }
}
