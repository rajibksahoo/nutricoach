package com.nutricoach.foodlog.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.foodlog.dto.FoodDayResponse;
import com.nutricoach.foodlog.dto.FoodDaySummaryResponse;
import com.nutricoach.foodlog.service.FoodLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/clients/{clientId}/food-log")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Food journal", description = "What a client ate, next to their plan")
public class ClientFoodLogController {

    private final FoodLogService foodLogService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "List a client's latest days", description = "Newest first. Days without a plan or food are left out.")
    public ResponseEntity<ApiResponse<List<FoodDaySummaryResponse>>> summary(
            @PathVariable UUID clientId, @RequestParam(defaultValue = "14") int days) {
        return ResponseEntity.ok(ApiResponse.ok(foodLogService.summary(clientId, securityUtils.getCurrentCoachId(), days)));
    }

    @GetMapping("/{date}")
    @Operation(summary = "Get one day of a client's food")
    public ResponseEntity<ApiResponse<FoodDayResponse>> day(@PathVariable UUID clientId, @PathVariable LocalDate date) {
        return ResponseEntity.ok(ApiResponse.ok(foodLogService.dayForCoach(clientId, securityUtils.getCurrentCoachId(), date)));
    }
}
