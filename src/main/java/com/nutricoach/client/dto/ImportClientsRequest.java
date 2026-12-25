package com.nutricoach.client.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Rows as the coach had them in a spreadsheet. A bad row is reported, not refused. */
public record ImportClientsRequest(
        @NotEmpty(message = "There are no clients in the list")
        @Size(max = 500, message = "Import at most 500 clients at a time")
        List<@NotNull @Valid Row> rows
) {
    /** @param groups group names separated by commas or semicolons */
    @Schema(name = "ImportClientRow") // the API spec merges types with the same simple name
    public record Row(
            @Size(max = 500) String name,
            @Size(max = 500) String phone,
            @Size(max = 500) String email,
            @Size(max = 500) String goal,
            @Size(max = 500) String groups
    ) {}
}
