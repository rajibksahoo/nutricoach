package com.nutricoach.forms.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record SendFormRequest(
        @NotEmpty(message = "Choose at least one client")
        @Size(max = 500, message = "Send to at most 500 clients at a time")
        List<@NotNull(message = "Client is required") UUID> clientIds
) {}
