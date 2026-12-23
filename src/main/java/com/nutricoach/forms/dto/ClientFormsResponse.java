package com.nutricoach.forms.dto;

import java.util.List;
import java.util.UUID;

/** @param checkInFormId the check-in form chosen for this client; missing when they use the coach's usual one */
public record ClientFormsResponse(UUID checkInFormId, List<ClientFormResponse> forms) {}
