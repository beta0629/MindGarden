package com.coresolution.core.domain.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 테넌트별·플랫폼 기본 소셜 OAuth 웹 클라이언트 자격 증명.
 *
 * <p>플랫폼 기본 행은 tenant_id 가 NULL 이어야 하므로 {@code AuditableTenantBase}(현재 테넌트 자동 주입 리스너)를
 * 상속하지 않는다. tenant_id 는 서비스가 명시적으로만 설정한다.</p>
 *
 * <p>{@link #clientSecretEncrypted} 는 암호문만 담는다. {@code toString} 에 포함하지 않는다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Entity
@Table(name = "tenant_social_oauth_configs",
        uniqueConstraints = @UniqueConstraint(name = "uk_tsoc_scope_provider",
                columnNames = {"scope_type", "scope_key", "provider"}),
        indexes = @Index(name = "idx_tsoc_tenant_provider", columnList = "tenant_id,provider,is_deleted"))
@Getter
@Setter
public class TenantSocialOAuthConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", length = 20, nullable = false)
    private SocialOAuthScope scopeType;

    @Column(name = "scope_key", length = 64, nullable = false)
    private String scopeKey;

    @Column(name = "tenant_id", length = 36)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", length = 20, nullable = false)
    private SocialOAuthProvider provider;

    @Column(name = "client_id", length = 255, nullable = false)
    private String clientId;

    @Column(name = "client_secret_encrypted", columnDefinition = "TEXT")
    private String clientSecretEncrypted;

    @Column(name = "apple_team_id", length = 64)
    private String appleTeamId;

    @Column(name = "apple_key_id", length = 64)
    private String appleKeyId;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = Boolean.TRUE;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = Boolean.FALSE;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Override
    public String toString() {
        return "TenantSocialOAuthConfig{id=" + id + ", scopeType=" + scopeType + ", tenantId=" + tenantId
                + ", provider=" + provider + ", enabled=" + enabled + "}";
    }
}
