package com.coresolution.consultation.service;

import com.coresolution.consultation.constant.SystemTimeConstants;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.repository.ShopCatalogSkuEventPriceRepository;
import com.coresolution.consultation.util.ShopCatalogSkuEventPricing;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 몰(카탈로그·장바구니·체크아웃) 공통 — Asia/Seoul 오늘(당일 포함) 활성 SKU 이벤트 행 배치 조회.
 * <p>가격 계산은 {@link ShopCatalogSkuEventPricing#resolveApplied} 가 담당한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-23
 */
@Service
@RequiredArgsConstructor
public class ShopCatalogSkuEventPriceResolver {

    private final ShopCatalogSkuEventPriceRepository shopCatalogSkuEventPriceRepository;

    private Clock clock = Clock.system(SystemTimeConstants.ZONE);

    /**
     * 테스트용 고정 Clock.
     *
     * @param clock 고정 시각 (null 이면 시스템 KST)
     */
    void useClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.system(SystemTimeConstants.ZONE);
    }

    /**
     * @return Asia/Seoul 기준 오늘
     */
    public LocalDate today() {
        return LocalDate.now(clock.withZone(SystemTimeConstants.ZONE));
    }

    /**
     * 오늘 활성 이벤트 행을 SKU id 기준으로 조회한다.
     *
     * @param tenantId 테넌트 ID
     * @param skuIds SKU ID (null 원소 무시)
     * @return skuId → 활성 행 (없으면 빈 맵)
     */
    @Transactional(readOnly = true)
    public Map<Long, ShopCatalogSkuEventPrice> loadActiveBySkuId(String tenantId, Collection<Long> skuIds) {
        if (!StringUtils.hasText(tenantId) || skuIds == null || skuIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : skuIds) {
            if (id != null) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<ShopCatalogSkuEventPrice> rows = shopCatalogSkuEventPriceRepository
                .findActiveOnDateForSkuIds(tenantId.trim(), ids, today());
        return ShopCatalogSkuEventPricing.indexBySkuId(rows);
    }
}
