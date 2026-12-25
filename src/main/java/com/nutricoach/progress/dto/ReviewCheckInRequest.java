package com.nutricoach.progress.dto;

import jakarta.validation.constraints.Size;

/** @param reply shown to the client, who is told about it. Left out when there is nothing to say */
public record ReviewCheckInRequest(
        @Size(max = 1000, message = "Reply must be under 1000 characters")
        String reply
) {}
