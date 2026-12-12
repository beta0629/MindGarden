-- 테넌트별 소셜 로그인(OAuth) 웹 클라이언트 자격 증명
-- - scope_type=TENANT: tenant_id 필수, scope_key=tenant_id
-- - scope_type=PLATFORM: 플랫폼 기본 행. tenant_id NULL, scope_key 는 서비스 상수(SocialOAuthScope.PLATFORM_SCOPE_KEY)
-- - client_secret_encrypted: PersonalDataEncryptionUtil v2(AES-GCM, {keyId}:v2::) 암호문만 저장. 평문·해시 저장 금지
-- - 값 시드 없음: 행 입력은 운영 포털(OPS) API 로만 한다
-- @since 2026-12-12

CREATE TABLE IF NOT EXISTS tenant_social_oauth_configs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    scope_type VARCHAR(20) NOT NULL COMMENT 'TENANT | PLATFORM',
    scope_key VARCHAR(64) NOT NULL COMMENT 'TENANT=tenant_id, PLATFORM=플랫폼 상수 키 (유니크 보장용)',
    tenant_id VARCHAR(36) NULL COMMENT 'TENANT 행만 값. PLATFORM 행은 NULL',
    provider VARCHAR(20) NOT NULL COMMENT 'KAKAO | NAVER | GOOGLE | APPLE',
    client_id VARCHAR(255) NOT NULL COMMENT '공급자 client id (공개값)',
    client_secret_encrypted TEXT NULL COMMENT '암호문만 (Apple 은 p8 키)',
    apple_team_id VARCHAR(64) NULL COMMENT 'Apple 전용',
    apple_key_id VARCHAR(64) NULL COMMENT 'Apple 전용',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by VARCHAR(100) NULL COMMENT '마지막 변경 OPS 사용자',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at DATETIME(6) NULL,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE KEY uk_tsoc_scope_provider (scope_type, scope_key, provider),
    INDEX idx_tsoc_tenant_provider (tenant_id, provider, is_deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='테넌트별 소셜 OAuth 웹 클라이언트 자격 증명';

-- 변경 이력 (값·해시·길이 저장 금지: 변경 항목 이름만)
CREATE TABLE IF NOT EXISTS tenant_social_oauth_config_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    config_id BIGINT NOT NULL,
    scope_type VARCHAR(20) NOT NULL,
    tenant_id VARCHAR(36) NULL,
    provider VARCHAR(20) NOT NULL,
    has_secret BOOLEAN NOT NULL COMMENT '변경 후 secret 저장 여부(값·해시·길이 미저장)',
    changed_by VARCHAR(100) NOT NULL,
    changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_tsoch_config (config_id, changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='소셜 OAuth 자격 증명 변경 이력 — 누가·언제·어느 테넌트·어느 공급자·hasSecret 만';

-- 공용 앱 소셜 가입 서명 토큰 1회용 사용 기록 (다중 인스턴스 공유). jti 만 저장, 만료 후 정리
CREATE TABLE IF NOT EXISTS social_signup_tenant_token_uses (
    jti VARCHAR(64) NOT NULL PRIMARY KEY COMMENT '토큰 1회용 식별자',
    expires_at DATETIME(6) NOT NULL COMMENT '토큰 만료(발급+900초+시계오차) — 이후 삭제 가능',
    used_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_ssttu_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='소셜 가입 테넌트 토큰 사용 기록(재사용 차단)';
