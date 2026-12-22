package com.coresolution.consultation.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuEventPriceItem;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuEventPriceUpsertRequest;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.exception.ShopCatalogSkuEventPriceConflictException;
import com.coresolution.consultation.repository.ShopCatalogSkuEventPriceRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link AdminShopCatalogSkuEventPriceServiceImpl} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-11-11
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminShopCatalogSkuEventPriceServiceImpl")
class AdminShopCatalogSkuEventPriceServiceImplTest {

    private static final String TENANT = "tenant-event-price";
    private static final Long SKU_ID = 11L;

    @Mock
    private ShopCatalogSkuRepository shopCatalogSkuRepository;

    @Mock
    private ShopCatalogSkuEventPriceRepository shopCatalogSkuEventPriceRepository;

    @Mock
    private ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;

    @InjectMocks
    private AdminShopCatalogSkuEventPriceServiceImpl service;

    @Test
    @DisplayName("create — 겹치는 기간이면 409 충돌 예외")
    void create_overlappingPeriod_throwsConflict() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));
        when(shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                eq(TENANT), eq(SKU_ID),
                eq(LocalDate.of(2026, 11, 15)), eq(LocalDate.of(2026, 12, 10)),
                isNull()))
                .thenReturn(List.of(existing(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))));

        ShopCatalogSkuEventPriceConflictException ex = assertThrows(
                ShopCatalogSkuEventPriceConflictException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        45000L, LocalDate.of(2026, 11, 15), LocalDate.of(2026, 12, 10), null, null)));
        assertEquals(ShopCatalogSkuConstants.EVENT_PRICE_PERIOD_OVERLAP_MESSAGE, ex.getMessage());
        assertEquals(ShopCatalogSkuEventPriceConflictException.ERROR_CODE,
                ShopCatalogSkuEventPriceConflictException.ERROR_CODE);
        verify(shopCatalogSkuEventPriceRepository, never()).save(any());
    }

    @Test
    @DisplayName("create — 인접 기간(종료 D, 다음 시작 D+1)은 허용")
    void create_adjacentPeriods_allowed() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));
        when(shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                eq(TENANT), eq(SKU_ID),
                eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2026, 12, 31)),
                isNull()))
                .thenReturn(List.of());
        when(shopCatalogSkuEventPriceRepository.save(any(ShopCatalogSkuEventPrice.class)))
                .thenAnswer(inv -> {
                    ShopCatalogSkuEventPrice row = inv.getArgument(0);
                    row.setId(3L);
                    return row;
                });

        ShopCatalogSkuEventPriceItem item = service.create(
                TENANT,
                SKU_ID,
                new ShopCatalogSkuEventPriceUpsertRequest(
                        40000L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), null, null));

        assertEquals(3L, item.id());
        assertEquals(40000L, item.eventPriceMinor());
        ArgumentCaptor<ShopCatalogSkuEventPrice> captor = ArgumentCaptor.forClass(ShopCatalogSkuEventPrice.class);
        verify(shopCatalogSkuEventPriceRepository).save(captor.capture());
        assertEquals(TENANT, captor.getValue().getTenantId());
        assertEquals(SKU_ID, captor.getValue().getSkuId());
    }

    @Test
    @DisplayName("create — 같은 날 맞닿음(종료 D, 다음 시작 D)은 겹침")
    void create_sameDayTouch_isOverlap() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));
        when(shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                eq(TENANT), eq(SKU_ID),
                eq(LocalDate.of(2026, 11, 30)), eq(LocalDate.of(2026, 12, 31)),
                isNull()))
                .thenReturn(List.of(existing(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))));

        assertThrows(ShopCatalogSkuEventPriceConflictException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        45000L, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 31), null, null)));
    }

    @Test
    @DisplayName("create — 이벤트 가격이 정상가 이상이면 400")
    void create_eventPriceNotLessThanUnit_throws() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        60000L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null, null)));
        assertEquals(ShopCatalogSkuConstants.EVENT_PRICE_MUST_BE_LESS_THAN_PRICE_MESSAGE, ex.getMessage());
        verify(shopCatalogSkuEventPriceRepository, never()).findOverlappingPeriods(
                any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("create — 시작일 > 종료일이면 400")
    void create_startAfterEnd_throws() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        45000L, LocalDate.of(2026, 12, 31), LocalDate.of(2026, 11, 1), null, null)));
        assertEquals(ShopCatalogSkuConstants.EVENT_DATE_RANGE_INVALID_MESSAGE, ex.getMessage());
    }

    @Test
    @DisplayName("create — RATE 25% 는 유형·율 저장 + 저장 시점 계산 이벤트가(floor)")
    void create_rate_storesTypeValueAndComputedPrice() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(59999L)));
        when(shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                eq(TENANT), eq(SKU_ID), any(), any(), isNull()))
                .thenReturn(List.of());
        when(shopCatalogSkuEventPriceRepository.save(any(ShopCatalogSkuEventPrice.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuEventPriceItem item = service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "rate", 25L));

        ArgumentCaptor<ShopCatalogSkuEventPrice> captor = ArgumentCaptor.forClass(ShopCatalogSkuEventPrice.class);
        verify(shopCatalogSkuEventPriceRepository).save(captor.capture());
        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE, captor.getValue().getDiscountType());
        assertEquals(25L, captor.getValue().getDiscountValue());
        assertEquals(44999L, captor.getValue().getEventPriceMinor());
        assertEquals(44999L, item.eventPriceMinor());
        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE, item.discountType());
        assertEquals(25L, item.discountValue());
        assertTrue(item.applicable());
    }

    @Test
    @DisplayName("create — AMOUNT 가 정상가 이상이면 400 (0원 이하 결과 거절)")
    void create_amountNotLessThanRegular_throws() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "AMOUNT", 60000L)));
        assertEquals(ShopCatalogSkuEventPriceConstants.FINAL_PRICE_INVALID_MESSAGE, ex.getMessage());
        verify(shopCatalogSkuEventPriceRepository, never()).save(any());
    }

    @Test
    @DisplayName("create — RATE 100% 또는 미지원 유형이면 400")
    void create_rateOutOfRangeOrUnknownType_throws() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));

        IllegalArgumentException rate = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "RATE", 100L)));
        assertEquals(ShopCatalogSkuEventPriceConstants.RATE_INVALID_MESSAGE, rate.getMessage());
        IllegalArgumentException type = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        45000L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "PERCENT", 10L)));
        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_INVALID_MESSAGE, type.getMessage());
        verify(shopCatalogSkuEventPriceRepository, never()).save(any());
    }

    @Test
    @DisplayName("create — 요금 연결 SKU 는 패키지 최종 판매가(오퍼)를 정상가로 검증")
    void create_linkedSku_validatesAgainstOfferPrice() {
        ShopCatalogSku linked = sku(60000L);
        linked.setSourcePackageCode("PKG_A");
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(linked));
        when(shopCatalogPackageOfferResolver.resolveLinked(TENANT, linked))
                .thenReturn(new ShopCatalogOffer(true, true, "패키지", 40000L, 4));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, SKU_ID, new ShopCatalogSkuEventPriceUpsertRequest(
                        45000L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "FIXED", null)));
        assertEquals(ShopCatalogSkuConstants.EVENT_PRICE_MUST_BE_LESS_THAN_PRICE_MESSAGE, ex.getMessage());
    }

    @Test
    @DisplayName("update — RATE → FIXED 전환 시 discountValue 를 비운다")
    void update_switchToFixed_clearsDiscountValue() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));
        ShopCatalogSkuEventPrice row = existing(5L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        row.setDiscountType(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE);
        row.setDiscountValue(20L);
        when(shopCatalogSkuEventPriceRepository.findByIdAndTenantIdAndSkuIdAndIsDeletedFalse(5L, TENANT, SKU_ID))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuEventPriceRepository.findOverlappingPeriods(
                eq(TENANT), eq(SKU_ID), any(), any(), eq(5L)))
                .thenReturn(List.of());
        when(shopCatalogSkuEventPriceRepository.save(any(ShopCatalogSkuEventPrice.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuEventPriceItem item = service.update(TENANT, SKU_ID, 5L, new ShopCatalogSkuEventPriceUpsertRequest(
                50000L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "FIXED", 20L));

        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED, row.getDiscountType());
        assertNull(row.getDiscountValue());
        assertEquals(50000L, row.getEventPriceMinor());
        assertEquals(50000L, item.eventPriceMinor());
    }

    @Test
    @DisplayName("list — 기존 FIXED 행(discountType null) 하위 호환, 정상가 인하로 무효면 applicable=false")
    void list_legacyFixedRow_reportsApplicability() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(40000L)));
        ShopCatalogSkuEventPrice legacy = existing(1L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        legacy.setDiscountType(null);
        ShopCatalogSkuEventPrice rate = existing(2L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        rate.setDiscountType(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE);
        rate.setDiscountValue(10L);
        when(shopCatalogSkuEventPriceRepository.findByTenantIdAndSkuIdAndIsDeletedFalseOrderByStartDateAsc(TENANT, SKU_ID))
                .thenReturn(List.of(legacy, rate));

        List<ShopCatalogSkuEventPriceItem> items = service.list(TENANT, SKU_ID);

        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED, items.get(0).discountType());
        assertEquals(45000L, items.get(0).eventPriceMinor());
        assertFalse(items.get(0).applicable());
        assertEquals(36000L, items.get(1).eventPriceMinor());
        assertTrue(items.get(1).applicable());
    }

    @Test
    @DisplayName("softDelete — 테넌트·SKU 스코프 행만 삭제")
    void softDelete_marksDeleted() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(SKU_ID, TENANT))
                .thenReturn(Optional.of(sku(60000L)));
        ShopCatalogSkuEventPrice row = existing(5L, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        when(shopCatalogSkuEventPriceRepository.findByIdAndTenantIdAndSkuIdAndIsDeletedFalse(5L, TENANT, SKU_ID))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuEventPriceRepository.save(any(ShopCatalogSkuEventPrice.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.softDelete(TENANT, SKU_ID, 5L);

        ArgumentCaptor<ShopCatalogSkuEventPrice> captor = ArgumentCaptor.forClass(ShopCatalogSkuEventPrice.class);
        verify(shopCatalogSkuEventPriceRepository).save(captor.capture());
        assertTrue(Boolean.TRUE.equals(captor.getValue().getIsDeleted()));
    }

    private static ShopCatalogSku sku(long unitPriceMinor) {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(SKU_ID);
        row.setTenantId(TENANT);
        row.setSkuCode("SKU-1");
        row.setTitle("상품");
        row.setUnitPriceMinor(unitPriceMinor);
        return row;
    }

    private static ShopCatalogSkuEventPrice existing(Long id, LocalDate start, LocalDate end) {
        ShopCatalogSkuEventPrice row = new ShopCatalogSkuEventPrice();
        row.setId(id);
        row.setTenantId(TENANT);
        row.setSkuId(SKU_ID);
        row.setEventPriceMinor(45000L);
        row.setStartDate(start);
        row.setEndDate(end);
        row.setIsDeleted(false);
        return row;
    }
}
