package com.coresolution.consultation.security;

/**
 * 엔드포인트 권한 선언 스캐너 enforce 모드 플래그 이름.
 *
 * <p>시스템 프로퍼티 또는 동명 환경변수({@code MINDGARDEN_SECURITY_ENDPOINT_PERMISSION_ENFORCE})가
 * {@code true} 이면 {@code NONE}/{@code HARDCODED_ROLE} 잔여 시 테스트가 실패한다.
 * 기본(미설정)은 REPORT 모드 — 리포트만 출력하고 빌드는 통과한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class EndpointPermissionEnforceFlag {

    /**
     * JVM 시스템 프로퍼티 키.
     * 예: {@code -Dmindgarden.security.endpoint-permission.enforce=true}
     */
    public static final String SYSTEM_PROPERTY =
            "mindgarden.security.endpoint-permission.enforce";

    /**
     * 환경변수 키 (점 → 밑줄, 대문자).
     */
    public static final String ENV_VARIABLE =
            "MINDGARDEN_SECURITY_ENDPOINT_PERMISSION_ENFORCE";

    private EndpointPermissionEnforceFlag() {
    }

    /**
     * enforce 모드 여부. 시스템 프로퍼티를 우선하고, 없으면 환경변수를 본다.
     *
     * @return {@code true} 이면 NONE/HARDCODED_ROLE 잔여 시 fail
     */
    public static boolean isEnforceEnabled() {
        String fromProp = System.getProperty(SYSTEM_PROPERTY);
        if (fromProp != null && !fromProp.isBlank()) {
            return Boolean.parseBoolean(fromProp.trim());
        }
        String fromEnv = System.getenv(ENV_VARIABLE);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return Boolean.parseBoolean(fromEnv.trim());
        }
        return false;
    }
}
