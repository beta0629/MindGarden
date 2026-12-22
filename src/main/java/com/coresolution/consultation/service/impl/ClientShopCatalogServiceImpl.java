package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.ShopCatalogSkuResponse;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.service.ClientShopCatalogService;
import com.coresolution.consultation.service.ClientShopConsultantMappingService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.service.ShopCatalogSkuEventPriceResolver;
import com.coresolution.consultation.util.ShopCatalogClientVisibility;
import com.coresolution.consultation.util.ShopCatalogSkuEventPricing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 카탈로그 조회 구현.
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Service
@RequiredArgsConstructor
public class ClientShopCatalogServiceImpl implements ClientShopCatalogService {

    private static final String ENTITY_NAME = "ShopCatalogSku";

    private final ShopCatalogSkuRepository shopCatalogSkuRepository;
    private final ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;
    private final ClientShopConsultantMappingService clientShopConsultantMappingService;
    private final CommonCodeRepository commonCodeRepository;
    private final ShopCatalogSkuEventPriceResolver shopCatalogSkuEventPriceResolver;

    @Override
    @Transactional(readOnly = true)
    public List<ShopCatalogSkuResponse> listVisibleSkus(String tenantId) {
        return listVisible(tenantId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShopCatalogSkuResponse> listVisibleSkus(String tenantId, Long clientUserId) {
        return listVisible(tenantId, clientUserId);
    }

    @Override
    @Transactional(readOnly = true)
    public ShopCatalogSkuResponse getVisibleSkuByCode(String tenantId, String skuCode) {
        return requireVisible(tenantId, skuCode, null);
    }

    @Override
    @Transactional(readOnly = true)
    public ShopCatalogSkuResponse getVisibleSkuByCode(String tenantId, String skuCode, Long clientUserId) {
        return requireVisible(tenantId, skuCode, clientUserId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isVisibleForClientMappings(
            String tenantId, ShopCatalogSku sku, List<ConsultantClientMapping> activeMappings) {
        if (sku == null || activeMappings == null || activeMappings.isEmpty()) {
            return false;
        }
        ClientCatalogScope scope = new ClientCatalogScope(activeMappings, loadSpecialtyAliases(tenantId));
        return scope.visible(sku, resolveOffer(tenantId, sku));
    }

    private List<ShopCatalogSkuResponse> listVisible(String tenantId, Long clientUserId) {
        ClientCatalogScope scope = scopeFor(tenantId, clientUserId);
        List<ShopCatalogSku> rows = shopCatalogSkuRepository.findCatalogForTenant(tenantId);
        List<Long> skuIds = new ArrayList<>(rows.size());
        for (ShopCatalogSku sku : rows) {
            skuIds.add(sku.getId());
        }
        Map<Long, ShopCatalogSkuEventPrice> activeEvents =
                shopCatalogSkuEventPriceResolver.loadActiveBySkuId(tenantId, skuIds);
        List<ShopCatalogSkuResponse> out = new ArrayList<>();
        for (ShopCatalogSku sku : rows) {
            ShopCatalogSkuResponse response = toVisibleResponse(tenantId, sku, scope, activeEvent(activeEvents, sku));
            if (response != null) {
                out.add(response);
            }
        }
        return out;
    }

    private ShopCatalogSkuResponse requireVisible(String tenantId, String skuCode, Long clientUserId) {
        if (!StringUtils.hasText(skuCode)) {
            throw new IllegalArgumentException("skuCode가 필요합니다.");
        }
        String code = skuCode.trim();
        ShopCatalogSku row = shopCatalogSkuRepository
                .findVisibleByTenantAndSkuCode(tenantId, code)
                .orElseThrow(() -> new EntityNotFoundException(ENTITY_NAME, code));
        Map<Long, ShopCatalogSkuEventPrice> activeEvents = row.getId() != null
                ? shopCatalogSkuEventPriceResolver.loadActiveBySkuId(tenantId, List.of(row.getId()))
                : Map.of();
        ShopCatalogSkuResponse response = toVisibleResponse(
                tenantId, row, scopeFor(tenantId, clientUserId), activeEvent(activeEvents, row));
        if (response == null) {
            throw new EntityNotFoundException(ENTITY_NAME, code);
        }
        return response;
    }

    /**
     * 노출 가능한 SKU 응답. 이벤트 전용 SKU 는 적용 가능한 활성 이벤트가 없으면 제외한다.
     *
     * @param tenantId 테넌트 ID
     * @param sku 카탈로그 SKU
     * @param scope 내담자 범위 (게스트 null)
     * @param activeEvent 오늘 활성 이벤트 행 (없으면 null)
     * @return 응답 또는 null(비노출)
     */
    private ShopCatalogSkuResponse toVisibleResponse(
            String tenantId, ShopCatalogSku sku, ClientCatalogScope scope, ShopCatalogSkuEventPrice activeEvent) {
        ShopCatalogOffer offer = resolveOffer(tenantId, sku);
        if (offer.linked() && !offer.sellable()) {
            return null;
        }
        if (scope != null && !scope.visible(sku, offer)) {
            return null;
        }
        long listPrice = offer.unitPriceMinor();
        ShopCatalogSkuEventPricing.AppliedEventPrice applied =
                ShopCatalogSkuEventPricing.resolveApplied(activeEvent, listPrice);
        if (!ShopCatalogSkuEventPricing.isPurchasable(sku, applied)) {
            return null;
        }
        int sessionCount = offer.sessionCount();
        return ShopCatalogSkuResponse.builder()
                .skuCode(sku.getSkuCode())
                .title(offer.title())
                .descriptionText(sku.getDescriptionText())
                .unitPriceMinor(ShopCatalogSkuEventPricing.unitPriceMinor(applied, listPrice))
                .listPriceMinor(listPrice)
                .eventPriceMinor(applied != null ? applied.eventPriceMinor() : null)
                .eventDiscountType(applied != null ? applied.discountType() : null)
                .eventDiscountValue(applied != null ? applied.discountValue() : null)
                .eventEndDate(applied != null ? applied.endDate() : null)
                .currency(sku.getCurrency())
                .catalogCategory(resolveCatalogCategory(sku))
                .thumbnailUrl(sku.getThumbnailUrl())
                .sessionCount(sessionCount)
                .packageType(ShopSessionCountConstants.resolvePackageType(sessionCount))
                .fieldCode(sku.getFieldCode())
                .validityMonths(sku.getValidityMonths())
                .build();
    }

    /**
     * 게스트 조회는 null. 로그인 내담자는 활성 매핑과 분야 표시명을 싣는다.
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 내담자 ID. null 이면 게스트
     * @return 필터 범위. 게스트면 null
     */
    private ClientCatalogScope scopeFor(String tenantId, Long clientUserId) {
        if (clientUserId == null) {
            return null;
        }
        List<ConsultantClientMapping> mappings =
                clientShopConsultantMappingService.listActiveMappings(tenantId, clientUserId);
        return new ClientCatalogScope(mappings, loadSpecialtyAliases(tenantId));
    }

    private Map<String, List<String>> loadSpecialtyAliases(String tenantId) {
        Map<String, List<String>> aliases = new HashMap<>();
        List<CommonCode> rows = commonCodeRepository.findTenantCodesByGroup(
                tenantId, ShopCatalogSkuConstants.FIELD_CODE_GROUP_CONSULTATION);
        if (rows == null) {
            return aliases;
        }
        for (CommonCode row : rows) {
            if (row == null || Boolean.TRUE.equals(row.getIsDeleted()) || !StringUtils.hasText(row.getCodeValue())) {
                continue;
            }
            List<String> names = new ArrayList<>();
            addAlias(names, row.getKoreanName());
            addAlias(names, row.getCodeLabel());
            aliases.put(row.getCodeValue().trim(), names);
        }
        return aliases;
    }

    private static void addAlias(List<String> names, String value) {
        if (StringUtils.hasText(value)) {
            names.add(value.trim());
        }
    }

    private static final class ClientCatalogScope {
        private final List<ConsultantClientMapping> mappings;
        private final Map<String, List<String>> specialtyAliases;

        private ClientCatalogScope(
                List<ConsultantClientMapping> mappings,
                Map<String, List<String>> specialtyAliases) {
            this.mappings = mappings;
            this.specialtyAliases = specialtyAliases;
        }

        private boolean visible(ShopCatalogSku sku, ShopCatalogOffer offer) {
            if (ShopCatalogCategory.ASSESSMENT.equals(resolveCatalogCategory(sku))) {
                return true;
            }
            String fieldCode = sku.getFieldCode();
            List<String> aliases = List.of();
            if (StringUtils.hasText(fieldCode)) {
                aliases = specialtyAliases.getOrDefault(fieldCode.trim(), List.of());
            }
            return ShopCatalogClientVisibility.isConsultationVisible(
                    fieldCode, packageCandidates(sku, offer), aliases, mappings, sku.getConsultantId());
        }
    }

    private static List<String> packageCandidates(ShopCatalogSku sku, ShopCatalogOffer offer) {
        List<String> candidates = new ArrayList<>();
        if (offer != null) {
            addAlias(candidates, offer.title());
        }
        addAlias(candidates, sku.getTitle());
        addAlias(candidates, sku.getSourcePackageCode());
        return candidates;
    }

    private static ShopCatalogSkuEventPrice activeEvent(
            Map<Long, ShopCatalogSkuEventPrice> activeEvents, ShopCatalogSku sku) {
        if (activeEvents == null || sku == null || sku.getId() == null) {
            return null;
        }
        return activeEvents.get(sku.getId());
    }

    private ShopCatalogOffer resolveOffer(String tenantId, ShopCatalogSku sku) {
        if (sku == null || !StringUtils.hasText(sku.getSourcePackageCode())) {
            return ShopCatalogOffer.unlinked(sku);
        }
        return shopCatalogPackageOfferResolver.resolveLinked(tenantId, sku);
    }

    private static String resolveCatalogCategory(ShopCatalogSku s) {
        if (s.getCatalogCategory() != null && !s.getCatalogCategory().isBlank()) {
            String normalized = s.getCatalogCategory().trim().toUpperCase();
            if (ShopCatalogCategory.ASSESSMENT.equals(normalized)) {
                return ShopCatalogCategory.ASSESSMENT;
            }
            return ShopCatalogCategory.CONSULTATION;
        }
        String code = s.getSkuCode();
        if (code != null) {
            String upper = code.toUpperCase();
            if (upper.startsWith("ASSESS_") || upper.startsWith("TEST_") || upper.contains("_ASSESS")) {
                return ShopCatalogCategory.ASSESSMENT;
            }
        }
        return ShopCatalogCategory.CONSULTATION;
    }
}
