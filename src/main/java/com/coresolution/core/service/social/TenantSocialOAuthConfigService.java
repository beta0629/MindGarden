package com.coresolution.core.service.social;

import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.domain.social.SocialOAuthScope;
import com.coresolution.core.domain.social.TenantSocialOAuthConfig;
import com.coresolution.core.domain.social.TenantSocialOAuthConfigHistory;
import com.coresolution.core.dto.social.SocialOAuthConfigResponse;
import com.coresolution.core.dto.social.SocialOAuthConfigUpsertRequest;
import com.coresolution.core.repository.TenantRepository;
import com.coresolution.core.repository.TenantSocialOAuthConfigHistoryRepository;
import com.coresolution.core.repository.TenantSocialOAuthConfigRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 소셜 OAuth 자격 증명 관리(OPS 전용 쓰기). secret 은 PersonalDataEncryptionUtil v2(AES-GCM) 로만 저장하고,
 * 응답은 hasSecret 만, 이력은 변경 항목 이름만 남긴다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantSocialOAuthConfigService {

    static final String ACTION_CREATE = "CREATE";
    static final String ACTION_UPDATE = "UPDATE";
    static final String FIELD_CLIENT_ID = "clientId";
    static final String FIELD_CLIENT_SECRET = "clientSecret";
    static final String FIELD_ENABLED = "enabled";
    private static final String FIELD_SEPARATOR = ",";

    private final TenantSocialOAuthConfigRepository repository;
    private final TenantSocialOAuthConfigHistoryRepository historyRepository;
    private final TenantRepository tenantRepository;
    private final PersonalDataEncryptionUtil encryptionUtil;

    /**
     * 테넌트 전용 행 목록(값 미포함).
     */
    @Transactional(readOnly = true)
    public List<SocialOAuthConfigResponse> listForTenant(String tenantId) {
        requireText(tenantId);
        return repository.findByScopeTypeAndScopeKeyAndIsDeletedFalse(SocialOAuthScope.TENANT, tenantId.trim())
                .stream().filter(row -> tenantId.trim().equals(row.getTenantId())).map(this::toResponse).toList();
    }

    /**
     * 플랫폼 기본 행 목록(값 미포함).
     */
    @Transactional(readOnly = true)
    public List<SocialOAuthConfigResponse> listPlatformDefaults() {
        return repository.findByScopeTypeAndScopeKeyAndIsDeletedFalse(
                SocialOAuthScope.PLATFORM, SocialOAuthScope.PLATFORM_SCOPE_KEY).stream()
                .map(this::toResponse).toList();
    }

    /**
     * 테넌트 전용 행 단건(값 미포함).
     */
    @Transactional(readOnly = true)
    public Optional<SocialOAuthConfigResponse> findForTenant(String tenantId, SocialOAuthProvider provider) {
        requireText(tenantId);
        return repository.findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                SocialOAuthScope.TENANT, tenantId.trim(), provider)
                .filter(row -> tenantId.trim().equals(row.getTenantId()))
                .map(this::toResponse);
    }

    /**
     * 테넌트 전용 행 upsert. 테넌트가 존재해야 한다.
     */
    @Transactional
    public SocialOAuthConfigResponse upsertTenant(String tenantId, SocialOAuthProvider provider,
            SocialOAuthConfigUpsertRequest request, String changedBy) {
        requireText(tenantId);
        String tid = tenantId.trim();
        if (tenantRepository.findByTenantIdAndIsDeletedFalse(tid).isEmpty()) {
            throw new IllegalArgumentException("존재하지 않는 테넌트입니다.");
        }
        return upsert(SocialOAuthScope.TENANT, tid, tid, provider, request, changedBy);
    }

    /**
     * 플랫폼 기본 행 upsert (tenant_id NULL).
     */
    @Transactional
    public SocialOAuthConfigResponse upsertPlatformDefault(SocialOAuthProvider provider,
            SocialOAuthConfigUpsertRequest request, String changedBy) {
        return upsert(SocialOAuthScope.PLATFORM, SocialOAuthScope.PLATFORM_SCOPE_KEY, null, provider, request,
                changedBy);
    }

    private SocialOAuthConfigResponse upsert(SocialOAuthScope scope, String scopeKey, String tenantId,
            SocialOAuthProvider provider, SocialOAuthConfigUpsertRequest request, String changedBy) {
        if (provider == null || !provider.isWebResolverEnabled()) {
            throw new IllegalArgumentException("아직 테넌트별 자격 증명을 지원하지 않는 공급자입니다.");
        }
        if (request == null || !StringUtils.hasText(request.getClientId())) {
            throw new IllegalArgumentException("clientId 는 필수입니다.");
        }
        requireText(changedBy);
        Optional<TenantSocialOAuthConfig> existing = repository
                .findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(scope, scopeKey, provider);
        boolean creating = existing.isEmpty();
        TenantSocialOAuthConfig row = existing.orElseGet(TenantSocialOAuthConfig::new);
        List<String> changed = new ArrayList<>();
        if (creating) {
            if (!StringUtils.hasText(request.getClientSecret())) {
                throw new IllegalArgumentException("최초 등록 시 clientSecret 은 필수입니다.");
            }
            row.setScopeType(scope);
            row.setScopeKey(scopeKey);
            row.setTenantId(tenantId);
            row.setProvider(provider);
        }
        String clientId = request.getClientId().trim();
        if (!clientId.equals(row.getClientId())) {
            row.setClientId(clientId);
            changed.add(FIELD_CLIENT_ID);
        }
        if (StringUtils.hasText(request.getClientSecret())) {
            row.setClientSecretEncrypted(encryptionUtil.encryptWithRandomIv(request.getClientSecret().trim()));
            changed.add(FIELD_CLIENT_SECRET);
        }
        boolean enabled = request.getEnabled() == null ? (creating || Boolean.TRUE.equals(row.getEnabled()))
                : request.getEnabled();
        if (creating || !Boolean.valueOf(enabled).equals(row.getEnabled())) {
            row.setEnabled(enabled);
            changed.add(FIELD_ENABLED);
        }
        row.setUpdatedBy(changedBy);
        TenantSocialOAuthConfig saved = repository.save(row);
        if (!changed.isEmpty()) {
            TenantSocialOAuthConfigHistory history = new TenantSocialOAuthConfigHistory();
            history.setConfigId(saved.getId());
            history.setScopeType(scope);
            history.setTenantId(tenantId);
            history.setProvider(provider);
            history.setAction(creating ? ACTION_CREATE : ACTION_UPDATE);
            history.setChangedFields(String.join(FIELD_SEPARATOR, changed));
            history.setChangedBy(changedBy);
            historyRepository.save(history);
        }
        log.info("소셜 OAuth 자격 증명 저장: scope={}, tenantId={}, provider={}, changedFields={}",
                scope, tenantId, provider, changed);
        return toResponse(saved);
    }

    private SocialOAuthConfigResponse toResponse(TenantSocialOAuthConfig row) {
        return new SocialOAuthConfigResponse(row.getScopeType(), row.getTenantId(), row.getProvider(),
                row.getClientId(), StringUtils.hasText(row.getClientSecretEncrypted()),
                Boolean.TRUE.equals(row.getEnabled()), row.getUpdatedAt());
    }

    private static void requireText(String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("필수 값이 비어 있습니다.");
        }
    }
}
