package com.coresolution.consultation.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 패키지 회기 상담사 배분 (Flyway V20261216_201).
 *
 * <p>원 패키지 매핑 행은 바꾸지 않고 배분만 추가한다. {@code updatedAt} 은 배분 저장 시각이며
 * 상담사별 사용 회기는 그 이후 생성된 점유·완료 일정으로 파생한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Entity
@Table(
    name = "package_session_allocations",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_psa_tenant_mapping_consultant",
        columnNames = {"tenant_id", "mapping_id", "consultant_id"}),
    indexes = {
        @Index(name = "idx_psa_tenant_consultant", columnList = "tenant_id, consultant_id, is_deleted"),
        @Index(name = "idx_psa_tenant_mapping", columnList = "tenant_id, mapping_id, is_deleted")
    }
)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PackageSessionAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Column(name = "mapping_id", nullable = false)
    private Long mappingId;

    @Column(name = "consultant_id", nullable = false)
    private Long consultantId;

    @Column(name = "assigned_sessions", nullable = false)
    private Integer assignedSessions;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Builder.Default
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = Boolean.FALSE;
}
