package com.nutricoach.messaging.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;

/** What new clients get, both as saved and as sent by the coach. Saving replaces the whole series. */
public record WelcomeSeries(
        boolean on,

        @NotNull(message = "Messages are required")
        @Size(max = 20, message = "A series has at most 20 messages")
        List<@NotNull @Valid Step> messages) {

    @Schema(name = "WelcomeStep") // the API spec merges types with the same simple name
    public record Step(
            /** Days after the client first signs in. 0 goes out right away, whatever the time says. */
            @Min(value = 0, message = "The day must be between 0 and 90")
            @Max(value = 90, message = "The day must be between 0 and 90")
            int day,

            @NotNull(message = "Choose a time")
            @JsonFormat(pattern = "HH:mm")
            LocalTime time,

            @NotBlank(message = "Write a message")
            @Size(max = 2000, message = "Message must be 2000 characters or fewer")
            String content) {}
}
