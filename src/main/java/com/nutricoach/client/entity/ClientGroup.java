package com.nutricoach.client.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A coach's own way of sorting clients, such as "Morning batch". Clients never see it. */
@Entity
@Table(name = "client_groups")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientGroup extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(nullable = false, length = 60)
    private String name;

    /** May still hold clients who were deleted since; readers leave those out. */
    @Builder.Default
    @ElementCollection
    @CollectionTable(name = "client_group_members", joinColumns = @JoinColumn(name = "group_id"))
    @Column(name = "client_id", nullable = false)
    private Set<UUID> clientIds = new HashSet<>();

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
