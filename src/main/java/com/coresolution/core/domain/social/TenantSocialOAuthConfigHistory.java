package com.coresolution.core.domain.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 소셜 OAuth 자격 증명 변경 이력. 값·해시·길이는 저장하지 않고 변경 항목 이름만 남긴다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Entity
@Table(name = "tenant_social_oauth_config_history")
@Getter
@Setter
public class TenantSocialOAuthConfigHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "config_id", nullable = false)
    private Long configId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", length = 20, nullable = false)
    private SocialOAuthScope scopeType;

    @Column(name = "tenant_id", length = 36)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", length = 20, nullable = false)
    private SocialOAuthProvider provider;

    @Column(name = "action", length = 20, nullable = false)
    private String action;

    @Column(name = "changed_fields", length = 255, nullable = false)
    private String changedFields;

    @Column(name = "changed_by", length = 100, nullable = false)
    private String changedBy;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;
}
