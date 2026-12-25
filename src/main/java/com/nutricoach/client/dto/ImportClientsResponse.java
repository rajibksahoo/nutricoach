package com.nutricoach.client.dto;

import com.nutricoach.client.entity.Client;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

/** @param slotsLeft how many clients the plan had room for before this list, or -1 when unlimited */
public record ImportClientsResponse(int slotsLeft, List<Row> rows) {

    /**
     * One row of the list, in the order it was sent.
     *
     * @param problem  why the row cannot be added, or null when it can
     * @param note     something left out of a row that can still be added
     * @param clientId the new client, once the list has been imported
     */
    @Schema(name = "ImportedClientRow") // the API spec merges types with the same simple name
    public record Row(String name, String phone, String email, Client.Goal goal, List<String> groups,
                      String problem, String note, UUID clientId) {}
}
