package com.coresolution.core.dto.social;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * OPS 소셜 OAuth 자격 증명 upsert 요청. clientSecret 은 입력 전용(응답·로그에 포함하지 않음).
 * clientSecret 이 비어 있으면 기존 암호문을 유지한다(최초 생성 시에는 필수).
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Getter
@Setter
public class SocialOAuthConfigUpsertRequest {

    @NotBlank
    @Size(max = 255)
    private String clientId;

    @Size(max = 8192)
    private String clientSecret;

    private Boolean enabled;

    @Override
    public String toString() {
        return "SocialOAuthConfigUpsertRequest{clientIdPresent=" + (clientId != null) + ", enabled=" + enabled + "}";
    }
}
