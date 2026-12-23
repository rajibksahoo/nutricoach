package com.nutricoach.forms.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.forms.dto.ClientFormsResponse;
import com.nutricoach.forms.dto.SetCheckInFormRequest;
import com.nutricoach.forms.service.ClientFormService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/clients/{clientId}")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Client forms", description = "One client's questionnaires and check-in form")
@SecurityRequirement(name = "bearerAuth")
public class ClientFormController {

    private final ClientFormService clientFormService;
    private final SecurityUtils securityUtils;

    @GetMapping("/forms")
    @Operation(summary = "Get a client's questionnaires with their answers", description = "Newest first")
    public ResponseEntity<ApiResponse<ClientFormsResponse>> getClientForms(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(
                clientFormService.getForCoach(clientId, securityUtils.getCurrentCoachId())));
    }

    @DeleteMapping("/forms/{clientFormId}")
    @Operation(summary = "Remove a questionnaire from a client")
    public ResponseEntity<ApiResponse<Void>> removeClientForm(
            @PathVariable UUID clientId, @PathVariable UUID clientFormId) {
        clientFormService.remove(clientFormId, clientId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Form removed", null));
    }

    @PutMapping("/check-in-form")
    @Operation(summary = "Choose a client's check-in form", description = "Send a null formId to go back to the usual one.")
    public ResponseEntity<ApiResponse<Void>> setCheckInForm(
            @PathVariable UUID clientId, @Valid @RequestBody SetCheckInFormRequest request) {
        clientFormService.setCheckInForm(clientId, securityUtils.getCurrentCoachId(), request.formId());
        return ResponseEntity.ok(ApiResponse.ok("Check-in form saved", null));
    }
}
