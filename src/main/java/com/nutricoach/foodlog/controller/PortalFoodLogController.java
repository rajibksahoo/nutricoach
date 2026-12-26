package com.nutricoach.foodlog.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.foodlog.dto.*;
import com.nutricoach.foodlog.service.FoodLogService;
import com.nutricoach.foodlog.service.FoodPhotoService;
import com.nutricoach.foodlog.service.OpenFoodFactsClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Food log", description = "What a client eats, next to their plan")
public class PortalFoodLogController {

    private final FoodLogService foodLogService;
    private final FoodPhotoService photoService;
    private final OpenFoodFactsClient openFoodFacts;
    private final SecurityUtils securityUtils;

    @GetMapping("/food-log")
    @Operation(summary = "Get one day of my food")
    public ResponseEntity<ApiResponse<FoodDayResponse>> day(@RequestParam LocalDate date) {
        return ok(foodLogService.dayForClient(clientId(), coachId(), date));
    }

    @PostMapping("/food-log/planned")
    @Operation(summary = "Tick off planned foods", description = "Ones that are already ticked stay as they are")
    public ResponseEntity<ApiResponse<FoodDayResponse>> tick(@Valid @RequestBody TickPlannedRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Logged", foodLogService.tick(clientId(), coachId(), request)));
    }

    @PostMapping("/food-log")
    @Operation(summary = "Add food", description = "With insteadOf, in place of a planned food")
    public ResponseEntity<ApiResponse<FoodDayResponse>> add(@Valid @RequestBody AddFoodRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Logged", foodLogService.add(clientId(), coachId(), request)));
    }

    @PutMapping("/food-log/{id}/amount")
    @Operation(summary = "Change how much was eaten")
    public ResponseEntity<ApiResponse<FoodDayResponse>> changeAmount(
            @PathVariable UUID id, @Valid @RequestBody ChangeAmountRequest request) {
        return ok(foodLogService.changeAmount(id, clientId(), coachId(), request.times()));
    }

    @DeleteMapping("/food-log/{id}")
    @Operation(summary = "Remove a food from my log")
    public ResponseEntity<ApiResponse<FoodDayResponse>> remove(@PathVariable UUID id) {
        return ok(foodLogService.remove(id, clientId(), coachId()));
    }

    @GetMapping("/food-log/swaps")
    @Operation(summary = "What I can eat instead of a planned food")
    public ResponseEntity<ApiResponse<SwapOptionsResponse>> swaps(@RequestParam UUID mealItemId) {
        return ok(foodLogService.swaps(clientId(), coachId(), mealItemId));
    }

    @GetMapping("/foods")
    @Operation(summary = "Search foods and meals", description = "Without a query, what I logged lately")
    public ResponseEntity<ApiResponse<List<LoggableFoodResponse>>> foods(@RequestParam(required = false) String q) {
        return ok(foodLogService.foods(clientId(), coachId(), q));
    }

    @GetMapping("/foods/barcode/{barcode}")
    @Operation(summary = "Look up a packaged food", description = "From Open Food Facts, which must be credited")
    public ResponseEntity<ApiResponse<BarcodeProductResponse>> barcode(@PathVariable String barcode) {
        return ok(openFoodFacts.find(barcode));
    }

    @PutMapping("/food-log/photo-consent")
    @Operation(summary = "Agree to photos of my food being read by AI, or stop agreeing")
    public ResponseEntity<ApiResponse<Void>> consent(@RequestParam boolean agreed) {
        photoService.setConsent(clientId(), coachId(), agreed);
        return ok(null);
    }

    @PostMapping(value = "/food-log/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Read a photo of a plate", description = "Suggests foods to correct. Logs nothing and keeps no photo.")
    public ResponseEntity<ApiResponse<List<PhotoFoodResponse>>> photo(@RequestPart("photo") MultipartFile photo) throws IOException {
        return ok(photoService.read(clientId(), coachId(), photo.getBytes(), photo.getContentType()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) {
        return ResponseEntity.ok(ApiResponse.ok(data));
    }

    private UUID clientId() { return securityUtils.getCurrentClientId(); }

    private UUID coachId() { return securityUtils.getCurrentCoachIdFromToken(); }
}
