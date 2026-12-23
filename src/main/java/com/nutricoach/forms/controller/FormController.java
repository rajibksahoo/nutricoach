package com.nutricoach.forms.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.forms.dto.FormResponse;
import com.nutricoach.forms.dto.SaveFormRequest;
import com.nutricoach.forms.dto.SendFormRequest;
import com.nutricoach.forms.dto.SendFormResponse;
import com.nutricoach.forms.service.ClientFormService;
import com.nutricoach.forms.service.FormService;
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
@RequestMapping("/api/v1/forms")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Forms", description = "The coach's questionnaires and check-in forms")
@SecurityRequirement(name = "bearerAuth")
public class FormController {

    private final FormService formService;
    private final ClientFormService clientFormService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "List my forms")
    public ResponseEntity<ApiResponse<List<FormResponse>>> listForms() {
        return ResponseEntity.ok(ApiResponse.ok(formService.list(securityUtils.getCurrentCoachId())));
    }

    @GetMapping("/{formId}")
    @Operation(summary = "Get a form")
    public ResponseEntity<ApiResponse<FormResponse>> getForm(@PathVariable UUID formId) {
        return ResponseEntity.ok(ApiResponse.ok(formService.get(formId, securityUtils.getCurrentCoachId())));
    }

    @PostMapping
    @Operation(summary = "Create a form")
    public ResponseEntity<ApiResponse<FormResponse>> createForm(@Valid @RequestBody SaveFormRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Form created",
                formService.create(securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/{formId}")
    @Operation(summary = "Replace a form", description = "Questionnaires already sent to clients keep their questions.")
    public ResponseEntity<ApiResponse<FormResponse>> updateForm(
            @PathVariable UUID formId, @Valid @RequestBody SaveFormRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Form saved",
                formService.update(formId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/{formId}")
    @Operation(summary = "Delete a form", description = "Soft delete. Clients keep what they were sent.")
    public ResponseEntity<ApiResponse<Void>> deleteForm(@PathVariable UUID formId) {
        formService.delete(formId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Form deleted", null));
    }

    @PostMapping("/{formId}/send")
    @Operation(summary = "Send a questionnaire to clients",
            description = "Clients who still have this form waiting are skipped.")
    public ResponseEntity<ApiResponse<SendFormResponse>> sendForm(
            @PathVariable UUID formId, @Valid @RequestBody SendFormRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Form sent",
                clientFormService.send(formId, securityUtils.getCurrentCoachId(), request.clientIds())));
    }
}
