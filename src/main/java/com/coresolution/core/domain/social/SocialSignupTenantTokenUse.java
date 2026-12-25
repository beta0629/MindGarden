package com.coresolution.core.domain.social;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 소셜 가입 서명 토큰 1회용 사용 기록. jti(PK) 중복 삽입 실패로 재사용을 막는다(다중 인스턴스 공유).
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Entity
@Table(name = "social_signup_tenant_token_uses")
@Getter
@Setter
public class SocialSignupTenantTokenUse {

    @Id
    @Column(name = "jti", length = 64, nullable = false, updatable = false)
    private String jti;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "used_at", nullable = false)
    private LocalDateTime usedAt;
}
