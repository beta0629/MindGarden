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
 * 소셜 OAuth 자격 증명 변경 이력. 누가(changed_by)·언제(changed_at)·어느 테넌트·어느 공급자·hasSecret 만 저장한다.
 * 값·해시·길이·변경 항목 값은 저장하지 않는다.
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

    @Column(name = "has_secret", nullable = false)
    private Boolean hasSecret = Boolean.FALSE;

    @Column(name = "changed_by", length = 100, nullable = false)
    private String changedBy;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;
}
