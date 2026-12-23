package com.nutricoach.forms.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.forms.dto.ClientFormResponse;
import com.nutricoach.forms.dto.SubmitFormRequest;
import com.nutricoach.forms.service.ClientFormService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal/forms")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Forms", description = "Questionnaires the coach sent")
public class PortalFormController {

    private final ClientFormService clientFormService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "Get my forms", description = "Newest first, filled in or not")
    public ResponseEntity<ApiResponse<List<ClientFormResponse>>> getMyForms() {
        return ResponseEntity.ok(ApiResponse.ok(clientFormService.list(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @GetMapping("/{clientFormId}")
    @Operation(summary = "Get one of my forms")
    public ResponseEntity<ApiResponse<ClientFormResponse>> getMyForm(@PathVariable UUID clientFormId) {
        return ResponseEntity.ok(ApiResponse.ok(clientFormService.get(clientFormId,
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @PutMapping("/{clientFormId}/answers")
    @Operation(summary = "Fill in a form", description = "Once only")
    public ResponseEntity<ApiResponse<ClientFormResponse>> submitMyForm(
            @PathVariable UUID clientFormId, @Valid @RequestBody SubmitFormRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Form submitted", clientFormService.submit(clientFormId,
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken(), request.answers())));
    }
}
