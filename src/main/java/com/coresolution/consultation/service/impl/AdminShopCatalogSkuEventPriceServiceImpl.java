package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuEventPriceItem;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuEventPriceUpsertRequest;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.ShopCatalogSkuEventPriceConflictException;
import com.coresolution.consultation.repository.ShopCatalogSkuEventPriceRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.service.AdminShopCatalogSkuEventPriceService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.util.ShopCatalogSkuEventPricing;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 어드민 SKU 이벤트 가격 기간 CRUD 구현.
 * <p>정상가는 몰 판매 정상가({@link ShopCatalogOffer#unitPriceMinor()}) 기준이며
 * 유형별 계산·검증은 {@link ShopCatalogSkuEventPricing} 단일 규칙을 쓴다.</p>
 *
 * @author MindGarden
 * @since 2026-11-11
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminShopCatalogSkuEventPriceServiceImpl implements AdminShopCatalogSkuEventPriceService {

    private static final String SKU_ENTITY = "ShopCatalogSku";
    private static final String EVENT_PRICE_ENTITY = "ShopCatalogSkuEventPrice";

    private final ShopCatalogSkuRepository shopCatalogSkuRepository;
    private final ShopCatalogSkuEventPriceRepository shopCatalogSkuEventPriceRepository;
    private final ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;

    @Override
    @Transactional(readOnly = true)
    public List<ShopCatalogSkuEventPriceItem> list(String tenantId, Long skuId) {
        String tid = requireTenant(tenantId);
        ShopCatalogSku sku = requireSku(tid, skuId);
        long regular = resolveRegularPrice(tid, sku);
        List<ShopCatalogSkuEventPrice> rows = shopCatalogSkuEventPriceRepository
                .findByTenantIdAndSkuIdAndIsDeletedFalseOrderByStartDateAsc(tid, skuId);
        List<ShopCatalogSkuEventPriceItem> out = new ArrayList<>(rows.size());
        for (ShopCatalogSkuEventPrice row : rows) {
            out.add(toItem(row, regular));
        }
        return out;
    }

    @Override
    @Transactional
    public ShopCatalogSkuEventPriceItem create(
            String tenantId,
            Long skuId,
            ShopCatalogSkuEventPriceUpsertRequest request) {
        String tid = requireTenant(tenantId);
        ShopCatalogSku sku = requireSku(tid, skuId);
        long regular = resolveRegularPrice(tid, sku);
        long eventPrice = validateRequest(regular, request, null, tid, skuId);
        String type = ShopCatalogSkuEventPricing.normalizeType(request.discountType());
        ShopCatalogSkuEventPrice row = ShopCatalogSkuEventPrice.builder()
                .skuId(skuId)
                .eventPriceMinor(eventPrice)
                .discountType(type)
                .discountValue(storedDiscountValue(type, request.discountValue()))
                .startDate(request.startDate())
                .endDate(request.endDate())
                .build();
        row.setTenantId(tid);
        ShopCatalogSkuEventPrice saved = shopCatalogSkuEventPriceRepository.save(row);
        log.info("SKU 이벤트 가격 생성 tenantId={} skuId={} eventPriceId={} type={}",
                tid, skuId, saved.getId(), type);
        return toItem(saved, regular);
    }

    @Override
    @Transactional
    public ShopCatalogSkuEventPriceItem update(
            String tenantId,
            Long skuId,
            Long eventPriceId,
            ShopCatalogSkuEventPriceUpsertRequest request) {
        String tid = requireTenant(tenantId);
        ShopCatalogSku sku = requireSku(tid, skuId);
        ShopCatalogSkuEventPrice row = shopCatalogSkuEventPriceRepository
                .findByIdAndTenantIdAndSkuIdAndIsDeletedFalse(eventPriceId, tid, skuId)
                .orElseThrow(() -> new EntityNotFoundException(EVENT_PRICE_ENTITY, eventPriceId));
        long regular = resolveRegularPrice(tid, sku);
        long eventPrice = validateRequest(regular, request, eventPriceId, tid, skuId);
        String type = ShopCatalogSkuEventPricing.normalizeType(request.discountType());
        row.setEventPriceMinor(eventPrice);
        row.setDiscountType(type);
        row.setDiscountValue(storedDiscountValue(type, request.discountValue()));
        row.setStartDate(request.startDate());
        row.setEndDate(request.endDate());
        ShopCatalogSkuEventPrice saved = shopCatalogSkuEventPriceRepository.save(row);
        log.info("SKU 이벤트 가격 수정 tenantId={} skuId={} eventPriceId={} type={}",
                tid, skuId, eventPriceId, type);
        return toItem(saved, regular);
    }

    @Override
    @Transactional
    public void softDelete(String tenantId, Long skuId, Long eventPriceId) {
        String tid = requireTenant(tenantId);
        requireSku(tid, skuId);
        ShopCatalogSkuEventPrice row = shopCatalogSkuEventPriceRepository
                .findByIdAndTenantIdAndSkuIdAndIsDeletedFalse(eventPriceId, tid, skuId)
                .orElseThrow(() -> new EntityNotFoundException(EVENT_PRICE_ENTITY, eventPriceId));
        row.delete();
        shopCatalogSkuEventPriceRepository.save(row);
        log.info("SKU 이벤트 가격 soft-delete tenantId={} skuId={} eventPriceId={}", tid, skuId, eventPriceId);
    }

    /**
     * 시작≤종료·유형별 값·{@code 0 < 이벤트가 < 정상가}·동일 SKU 기간 비겹침을 검증한다.
     *
     * @param regularPriceMinor 몰 판매 정상가
     * @param request 요청
     * @param excludeId 수정 시 자기 자신 제외(생성 null)
     * @param tenantId 테넌트 ID
     * @param skuId SKU ID
     * @return 저장할 이벤트가(저장 시점 계산값)
     */
    long validateRequest(
            long regularPriceMinor,
            ShopCatalogSkuEventPriceUpsertRequest request,
            Long excludeId,
            String tenantId,
            Long skuId) {
        LocalDate start = request.startDate();
        LocalDate end = request.endDate();
        if (start == null || end == null) {
            throw new IllegalArgumentException(ShopCatalogSkuConstants.EVENT_DATE_RANGE_INVALID_MESSAGE);
        }
        if (start.isAfter(end)) {
            throw new IllegalArgumentException(ShopCatalogSkuConstants.EVENT_DATE_RANGE_INVALID_MESSAGE);
        }
        long eventPrice = ShopCatalogSkuEventPricing.validateAndCompute(
                request.discountType(), request.eventPriceMinor(), request.discountValue(), regularPriceMinor);
        List<ShopCatalogSkuEventPrice> overlaps = shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                tenantId, skuId, start, end, excludeId);
        if (overlaps != null && !overlaps.isEmpty()) {
            throw new ShopCatalogSkuEventPriceConflictException(
                    ShopCatalogSkuConstants.EVENT_PRICE_PERIOD_OVERLAP_MESSAGE);
        }
        return eventPrice;
    }

    private long resolveRegularPrice(String tenantId, ShopCatalogSku sku) {
        ShopCatalogOffer offer = StringUtils.hasText(sku.getSourcePackageCode())
                ? shopCatalogPackageOfferResolver.resolveLinked(tenantId, sku)
                : ShopCatalogOffer.unlinked(sku);
        return offer.unitPriceMinor();
    }

    private static Long storedDiscountValue(String normalizedType, Long discountValue) {
        if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED.equals(normalizedType)) {
            return null;
        }
        return discountValue;
    }

    private ShopCatalogSku requireSku(String tenantId, Long skuId) {
        return shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(skuId, tenantId)
                .orElseThrow(() -> new EntityNotFoundException(SKU_ENTITY, skuId));
    }

    private static String requireTenant(String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalArgumentException("tenantId가 필요합니다.");
        }
        return tenantId.trim();
    }

    private static ShopCatalogSkuEventPriceItem toItem(ShopCatalogSkuEventPrice row, long regularPriceMinor) {
        ShopCatalogSkuEventPricing.AppliedEventPrice applied =
                ShopCatalogSkuEventPricing.resolveApplied(row, regularPriceMinor);
        long stored = row.getEventPriceMinor() != null ? row.getEventPriceMinor() : 0L;
        String type = ShopCatalogSkuEventPricing.normalizeType(row.getDiscountType());
        return new ShopCatalogSkuEventPriceItem(
                row.getId(),
                applied != null ? applied.eventPriceMinor() : stored,
                row.getStartDate(),
                row.getEndDate(),
                row.getUpdatedAt(),
                type,
                storedDiscountValue(type, row.getDiscountValue()),
                applied != null);
    }
}
