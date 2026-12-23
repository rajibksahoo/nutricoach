package com.nutricoach.progress.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.progress.dto.ClientPhotoResponse;
import com.nutricoach.progress.dto.ClientPhotoUploadRequest;
import com.nutricoach.progress.dto.PhotoUploadResponse;
import com.nutricoach.progress.service.ProgressService;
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
@RequestMapping("/api/v1/portal/progress/photos")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Progress photos", description = "A client's own progress photos")
public class ClientProgressPhotoController {

    private final ProgressService progressService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "Get my progress photos", description = "Newest first, each with a pre-signed download URL (valid 60 min)")
    public ResponseEntity<ApiResponse<List<ClientPhotoResponse>>> getMyPhotos() {
        return ResponseEntity.ok(ApiResponse.ok(progressService.getPhotos(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @PostMapping
    @Operation(summary = "Add a progress photo",
            description = "Returns a pre-signed URL to PUT the image to. Delete the photo again if that upload fails.")
    public ResponseEntity<ApiResponse<PhotoUploadResponse>> startMyPhotoUpload(
            @Valid @RequestBody ClientPhotoUploadRequest request) {
        PhotoUploadResponse upload = progressService.startPhotoUpload(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Photo record created — upload to the provided URL", upload));
    }

    @DeleteMapping("/{photoId}")
    @Operation(summary = "Delete one of my progress photos")
    public ResponseEntity<ApiResponse<Void>> deleteMyPhoto(@PathVariable UUID photoId) {
        progressService.deletePhoto(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken(), photoId);
        return ResponseEntity.ok(ApiResponse.ok("Photo deleted", null));
    }
}
