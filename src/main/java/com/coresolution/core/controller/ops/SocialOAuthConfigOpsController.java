package com.coresolution.core.controller.ops;

import com.coresolution.core.constant.OpsTenantConstants;
import com.coresolution.core.constant.SocialOAuthSetupMessages;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.dto.social.SocialOAuthConfigResponse;
import com.coresolution.core.dto.social.SocialOAuthConfigUpsertRequest;
import com.coresolution.core.service.social.TenantSocialOAuthConfigService;
import com.coresolution.core.util.OpsPermissionUtils;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운영 포털 — 소셜 OAuth 자격 증명 관리 (OPS + HQ 전용). 응답은 hasSecret 만 담는다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/ops/social-oauth-configs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('OPS')")
public class SocialOAuthConfigOpsController extends BaseApiController {

    private static final String HQ_GUARD_DENY_MESSAGE = "소셜 OAuth 자격 증명은 본사(Ops) 테넌트만 관리할 수 있습니다.";

    private final TenantSocialOAuthConfigService configService;
    private final OpsTenantConstants opsTenantConstants;

    @GetMapping("/platform")
    public ResponseEntity<?> listPlatform() {
        requireOpsAndHq();
        List<SocialOAuthConfigResponse> data = configService.listPlatformDefaults();
        return success(data);
    }

    @PutMapping("/platform/{provider}")
    public ResponseEntity<?> upsertPlatform(@PathVariable String provider,
            @Valid @RequestBody SocialOAuthConfigUpsertRequest request) {
        requireOpsAndHq();
        SocialOAuthProvider p = parseProvider(provider);
        if (p == null) {
            return badRequest(SocialOAuthSetupMessages.MSG_UNSUPPORTED_PROVIDER, "UNSUPPORTED_PROVIDER");
        }
        try {
            return updated(configService.upsertPlatformDefault(p, request, currentUserId()));
        } catch (IllegalArgumentException e) {
            return badRequest(e.getMessage(), "INVALID_SOCIAL_OAUTH_CONFIG");
        }
    }

    @GetMapping("/tenants/{tenantId}")
    public ResponseEntity<?> listTenant(@PathVariable String tenantId) {
        requireOpsAndHq();
        return success(configService.listForTenant(tenantId));
    }

    @PutMapping("/tenants/{tenantId}/{provider}")
    public ResponseEntity<?> upsertTenant(@PathVariable String tenantId, @PathVariable String provider,
            @Valid @RequestBody SocialOAuthConfigUpsertRequest request) {
        requireOpsAndHq();
        SocialOAuthProvider p = parseProvider(provider);
        if (p == null) {
            return badRequest(SocialOAuthSetupMessages.MSG_UNSUPPORTED_PROVIDER, "UNSUPPORTED_PROVIDER");
        }
        try {
            return updated(configService.upsertTenant(tenantId, p, request, currentUserId()));
        } catch (IllegalArgumentException e) {
            return badRequest(e.getMessage(), "INVALID_SOCIAL_OAUTH_CONFIG");
        }
    }

    static SocialOAuthProvider parseProvider(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return SocialOAuthProvider.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void requireOpsAndHq() {
        OpsPermissionUtils.requireOps();
        String currentTenant = TenantContextHolder.getTenantId();
        if (currentTenant != null && !currentTenant.isBlank() && !opsTenantConstants.isHqTenant(currentTenant)) {
            throw new AccessDeniedException(HQ_GUARD_DENY_MESSAGE);
        }
    }

    private static String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            throw new AccessDeniedException(HQ_GUARD_DENY_MESSAGE);
        }
        return auth.getName();
    }
}
