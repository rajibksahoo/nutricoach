package com.nutricoach.client.service;

import com.nutricoach.client.dto.ClientGroupResponse;
import com.nutricoach.client.dto.SaveClientGroupRequest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.entity.ClientGroup;
import com.nutricoach.client.repository.ClientGroupRepository;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ClientGroupService {

    private final ClientGroupRepository groupRepository;
    private final ClientRepository clientRepository;

    @Transactional(readOnly = true)
    public List<ClientGroupResponse> list(UUID coachId) {
        Set<UUID> mine = clientIds(coachId);
        return groupRepository.findByCoachIdAndDeletedAtIsNullOrderByNameAsc(coachId).stream()
                .map(group -> toResponse(group, mine)).toList();
    }

    @Transactional
    public ClientGroupResponse create(UUID coachId, SaveClientGroupRequest request) {
        return save(ClientGroup.builder().coachId(coachId).build(), request);
    }

    @Transactional
    public ClientGroupResponse update(UUID id, UUID coachId, SaveClientGroupRequest request) {
        return save(require(id, coachId), request);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        require(id, coachId).setDeletedAt(Instant.now());
    }

    /** Puts one client in exactly these groups, and in no other. */
    @Transactional
    public List<ClientGroupResponse> setGroupsOf(UUID clientId, UUID coachId, Set<UUID> groupIds) {
        if (!clientIds(coachId).contains(clientId)) throw NutriCoachException.notFound("Client not found");
        List<ClientGroup> groups = groupRepository.findByCoachIdAndDeletedAtIsNullOrderByNameAsc(coachId);
        if (!groups.stream().map(ClientGroup::getId).collect(Collectors.toSet()).containsAll(groupIds)) {
            throw NutriCoachException.notFound("Group not found");
        }
        for (ClientGroup group : groups) {
            if (groupIds.contains(group.getId())) group.getClientIds().add(clientId);
            else group.getClientIds().remove(clientId);
        }
        return list(coachId);
    }

    /** Adds clients to the group with this name, making the group if it is new. */
    @Transactional
    public void addToNamed(UUID coachId, String name, Collection<UUID> clientIds) {
        groupRepository.findByCoachIdAndNameIgnoreCaseAndDeletedAtIsNull(coachId, name)
                .orElseGet(() -> groupRepository.save(ClientGroup.builder().coachId(coachId).name(name).build()))
                .getClientIds().addAll(clientIds);
    }

    private ClientGroupResponse save(ClientGroup group, SaveClientGroupRequest request) {
        String name = request.name().strip();
        groupRepository.findByCoachIdAndNameIgnoreCaseAndDeletedAtIsNull(group.getCoachId(), name)
                .filter(other -> !other.getId().equals(group.getId()))
                .ifPresent(other -> {
                    throw NutriCoachException.conflict("You already have a group called " + other.getName());
                });
        Set<UUID> mine = clientIds(group.getCoachId());
        if (!mine.containsAll(request.clientIds())) throw NutriCoachException.notFound("Client not found");
        group.setName(name);
        group.setClientIds(new HashSet<>(request.clientIds()));
        return toResponse(groupRepository.save(group), mine);
    }

    private ClientGroup require(UUID id, UUID coachId) {
        return groupRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Group not found"));
    }

    private Set<UUID> clientIds(UUID coachId) {
        return clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .map(Client::getId).collect(Collectors.toSet());
    }

    private static ClientGroupResponse toResponse(ClientGroup group, Set<UUID> mine) {
        return new ClientGroupResponse(group.getId(), group.getName(),
                group.getClientIds().stream().filter(mine::contains).sorted().toList());
    }
}
