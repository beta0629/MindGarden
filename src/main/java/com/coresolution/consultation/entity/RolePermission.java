package com.coresolution.consultation.entity;

import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 역할-권한 매핑 엔티티.
 *
 * <p>baseline = {@code tenant_id IS NULL}, override = non-null {@code tenant_id}.
 * DB 유니크는 generated {@code tenant_scope_key = IFNULL(tenant_id,'')} +
 * (role_name, permission_code).</p>
 *
 * @author MindGarden
 * @since 2024-12-19
 */
@Entity
@Table(name = "role_permissions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_role_permissions_tenant_scope",
                columnNames = {"tenant_scope_key", "role_name", "permission_code"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RolePermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 테넌트 ID. NULL = 전역 베이스라인, non-null = 테넌트 오버라이드.
     */
    @Column(name = "tenant_id", length = 100)
    private String tenantId;

    /**
     * MySQL generated STORED: {@code IFNULL(tenant_id,'')}. 읽기 전용.
     */
    @Column(name = "tenant_scope_key", length = 100, insertable = false, updatable = false)
    private String tenantScopeKey;

    @Column(name = "role_name", nullable = false, length = 50)
    private String roleName;

    @Column(name = "permission_code", nullable = false, length = 100)
    private String permissionCode;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "granted_by", length = 100)
    private String grantedBy;

    @Column(name = "granted_at")
    private LocalDateTime grantedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * 베이스라인(전역) 권한 부여.
     *
     * @param roleName 역할명
     * @param permissionCode 권한 코드
     * @param grantedBy 부여자
     * @return 새 엔티티
     */
    public static RolePermission grant(String roleName, String permissionCode, String grantedBy) {
        return grant(null, roleName, permissionCode, grantedBy);
    }

    /**
     * 테넌트 스코프 권한 부여. {@code tenantId == null} 이면 베이스라인.
     *
     * @param tenantId 테넌트 ID (null = baseline)
     * @param roleName 역할명
     * @param permissionCode 권한 코드
     * @param grantedBy 부여자
     * @return 새 엔티티
     */
    public static RolePermission grant(String tenantId, String roleName, String permissionCode,
            String grantedBy) {
        return RolePermission.builder()
                .tenantId(tenantId)
                .roleName(roleName)
                .permissionCode(permissionCode)
                .isActive(true)
                .grantedBy(grantedBy)
                .grantedAt(LocalDateTime.now())
                .build();
    }
}
