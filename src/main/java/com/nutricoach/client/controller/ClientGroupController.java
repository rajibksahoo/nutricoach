package com.nutricoach.client.controller;

import com.nutricoach.client.dto.ClientGroupResponse;
import com.nutricoach.client.dto.SaveClientGroupRequest;
import com.nutricoach.client.dto.SetClientGroupsRequest;
import com.nutricoach.client.service.ClientGroupService;
import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Client groups", description = "The coach's own groups of clients. Clients never see them.")
@SecurityRequirement(name = "bearerAuth")
public class ClientGroupController {

    private final ClientGroupService groupService;
    private final SecurityUtils securityUtils;

    @GetMapping("/client-groups")
    @Operation(summary = "List my groups", description = "By name, each with the ids of the clients in it")
    public ResponseEntity<ApiResponse<List<ClientGroupResponse>>> listGroups() {
        return ResponseEntity.ok(ApiResponse.ok(groupService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/client-groups")
    @Operation(summary = "Create a group")
    public ResponseEntity<ApiResponse<ClientGroupResponse>> createGroup(@Valid @RequestBody SaveClientGroupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Group saved",
                groupService.create(securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/client-groups/{groupId}")
    @Operation(summary = "Change a group's name and members")
    public ResponseEntity<ApiResponse<ClientGroupResponse>> updateGroup(
            @PathVariable UUID groupId, @Valid @RequestBody SaveClientGroupRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Group saved",
                groupService.update(groupId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/client-groups/{groupId}")
    @Operation(summary = "Remove a group", description = "The clients in it stay")
    public ResponseEntity<ApiResponse<Void>> deleteGroup(@PathVariable UUID groupId) {
        groupService.delete(groupId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Group removed", null));
    }

    @PutMapping("/clients/{clientId}/groups")
    @Operation(summary = "Choose which groups a client is in", description = "Returns all groups")
    public ResponseEntity<ApiResponse<List<ClientGroupResponse>>> setClientGroups(
            @PathVariable UUID clientId, @Valid @RequestBody SetClientGroupsRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Groups saved",
                groupService.setGroupsOf(clientId, securityUtils.getCurrentCoachId(), request.groupIds())));
    }
}
