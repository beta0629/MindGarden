package com.coresolution.consultation.integration.oauth;

/**
 * 네이티브 소셜 토큰이 우리 앱에 발급된 것으로 확인되지 않을 때.
 * 메시지에는 공급자와 사유 코드만 담고 토큰 값은 담지 않는다.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
public class NativeSocialTokenRejectedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String provider;
    private final String reason;

    public NativeSocialTokenRejectedException(String provider, String reason) {
        super(provider + " native token rejected: " + reason);
        this.provider = provider;
        this.reason = reason;
    }

    public String getProvider() {
        return provider;
    }

    public String getReason() {
        return reason;
    }
}
