package com.nutricoach.payments.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.payments.dto.PackageResponse;
import com.nutricoach.payments.dto.SavePackageRequest;
import com.nutricoach.payments.service.PackageService;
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
@RequestMapping("/api/v1/packages")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Packages", description = "What the coach sells to clients")
@SecurityRequirement(name = "bearerAuth")
public class PackageController {

    private final PackageService packageService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "List my packages")
    public ResponseEntity<ApiResponse<List<PackageResponse>>> listPackages() {
        return ResponseEntity.ok(ApiResponse.ok(packageService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping
    @Operation(summary = "Add a package")
    public ResponseEntity<ApiResponse<PackageResponse>> createPackage(@Valid @RequestBody SavePackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Package added",
                packageService.create(securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/{packageId}")
    @Operation(summary = "Change a package", description = "Payments made from it stay as they are")
    public ResponseEntity<ApiResponse<PackageResponse>> updatePackage(
            @PathVariable UUID packageId, @Valid @RequestBody SavePackageRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Package saved",
                packageService.update(packageId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/{packageId}")
    @Operation(summary = "Remove a package", description = "Payments made from it stay as they are")
    public ResponseEntity<ApiResponse<Void>> deletePackage(@PathVariable UUID packageId) {
        packageService.delete(packageId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Package removed", null));
    }
}
