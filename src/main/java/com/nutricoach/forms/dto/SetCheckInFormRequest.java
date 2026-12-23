package com.nutricoach.forms.dto;

import java.util.UUID;

/** @param formId null to go back to the coach's usual check-in form */
public record SetCheckInFormRequest(UUID formId) {}
