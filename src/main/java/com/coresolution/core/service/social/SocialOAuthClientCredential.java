package com.coresolution.core.service.social;

/**
 * 웹 OAuth authorize·토큰 교환에 쓸 client 자격 증명(복호화 결과). 메모리 안에서만 쓰고 저장·로그·응답에 넣지 않는다.
 *
 * @param clientId     공급자 client id
 * @param clientSecret 복호화된 client secret
 * @param source       값의 출처
 * @author CoreSolution
 * @since 2026-12-12
 */
public record SocialOAuthClientCredential(String clientId, String clientSecret, Source source) {

    /** 자격 증명 출처. */
    public enum Source {
        /** 요청 테넌트 전용 행. */
        TENANT,
        /** 플랫폼 기본 행(tenant_id NULL). */
        PLATFORM_DEFAULT,
        /**
         * 서버 env(@Value) — 전환기 한정. 운영 안정화(1~2주) 후 제거 예정.
         * @deprecated DB 이관 완료 후 env 폴백 경로와 함께 삭제한다.
         */
        @Deprecated
        ENV_FALLBACK
    }

    /** secret 이 로그에 섞이지 않도록 toString 에서 제외한다. */
    @Override
    public String toString() {
        return "SocialOAuthClientCredential{source=" + source + ", clientIdPresent=" + (clientId != null) + "}";
    }
}
