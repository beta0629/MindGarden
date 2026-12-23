package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.dto.publicapi.PublicConsultationProductResponse;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.repository.ShopCatalogSkuEventPriceRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.util.PublicTestProductFilter;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link PublicTenantConsultationProductServiceImpl} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-11-11
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicTenantConsultationProductServiceImpl")
class PublicTenantConsultationProductServiceImplTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String SLUG = "mindgarden";
    private static final String TENANT_ID = "tenant-home-1";
    private static final String FIXTURE_TITLE = "첫 마음산책(검사 1종 + 상담 30분)";
    private static final String FIXTURE_SKU = "HOME-EVENT-001";
    private static final Long FIXTURE_SKU_ID = 99L;

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private ShopCatalogSkuRepository shopCatalogSkuRepository;

    @Mock
    private ShopCatalogSkuEventPriceRepository shopCatalogSkuEventPriceRepository;

    private PublicTenantConsultationProductServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PublicTenantConsultationProductServiceImpl(
                tenantRepository,
                shopCatalogSkuRepository,
                shopCatalogSkuEventPriceRepository);
    }

    @Test
    @DisplayName("event-only SKU — 자식 테이블 기간 안이면 이벤트 필드와 함께 포함")
    void eventOnly_insidePeriod_includedWithEventFields() {
        stubActiveTenant();
        ShopCatalogSku sku = eventOnlyFixture();
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(sku));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of(eventPrice(FIXTURE_SKU_ID, 45000L,
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31))));
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        List<PublicConsultationProductResponse> items = service.listByTenantSlug(SLUG);

        assertThat(items).hasSize(1);
        PublicConsultationProductResponse item = items.get(0);
        assertThat(item.skuCode()).isEqualTo(FIXTURE_SKU);
        assertThat(item.name()).isEqualTo(FIXTURE_TITLE);
        assertThat(item.price()).isEqualTo(60000L);
        assertThat(item.eventPrice()).isEqualTo(45000L);
        assertThat(item.eventStartDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(item.eventEndDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(item.sessionMinutes()).isEqualTo(30);
        assertThat(item.displayOrder()).isEqualTo(1);
    }

    @Test
    @DisplayName("event-only SKU — 기간 후면 제외")
    void eventOnly_afterPeriod_excluded() {
        stubActiveTenant();
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID))
                .thenReturn(List.of(eventOnlyFixture()));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2027, 1, 1))))
                .thenReturn(List.of());
        service.useClock(fixedKst("2027-01-01T00:00:00Z"));

        assertThat(service.listByTenantSlug(SLUG)).isEmpty();
    }

    @Test
    @DisplayName("event-only SKU — 기간 전이면 제외")
    void eventOnly_beforePeriod_excluded() {
        stubActiveTenant();
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID))
                .thenReturn(List.of(eventOnlyFixture()));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 10, 31))))
                .thenReturn(List.of());
        // 2026-10-31 KST = 2026-10-30T15:00:00Z
        service.useClock(fixedKst("2026-10-30T15:00:00Z"));

        assertThat(service.listByTenantSlug(SLUG)).isEmpty();
    }

    @Test
    @DisplayName("일반 SKU — 종료된 이벤트는 정상가만, 이벤트 필드는 null")
    void normalSku_endedEvent_listsAtNormalPrice() {
        stubActiveTenant();
        ShopCatalogSku sku = baseSku("NORMAL-001", "일반 상담", 80000L);
        sku.setEventOnly(false);
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(sku));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of());
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        List<PublicConsultationProductResponse> items = service.listByTenantSlug(SLUG);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).price()).isEqualTo(80000L);
        assertThat(items.get(0).eventPrice()).isNull();
        assertThat(items.get(0).eventStartDate()).isNull();
        assertThat(items.get(0).eventEndDate()).isNull();
    }

    @Test
    @DisplayName("다중 기간 — 오늘 활성 기간만 이벤트 필드로 노출")
    void multiplePeriods_selectsActiveTodayOnly() {
        stubActiveTenant();
        ShopCatalogSku sku = baseSku("MULTI-001", "다중 기간", 90000L);
        sku.setEventOnly(false);
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(sku));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of(eventPrice(FIXTURE_SKU_ID, 70000L,
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))));
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        List<PublicConsultationProductResponse> items = service.listByTenantSlug(SLUG);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).eventPrice()).isEqualTo(70000L);
        assertThat(items.get(0).eventStartDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(items.get(0).eventEndDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Long>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(shopCatalogSkuEventPriceRepository).findActiveOnDateForSkuIds(
                eq(TENANT_ID), idsCaptor.capture(), eq(LocalDate.of(2026, 11, 11)));
        assertThat(idsCaptor.getValue()).containsExactly(FIXTURE_SKU_ID);
    }

    @Test
    @DisplayName("RATE·AMOUNT 이벤트 — SSOT 로 정상가 기준 이벤트가 계산")
    void rateAndAmountEvents_computedFromRegularPrice() {
        stubActiveTenant();
        ShopCatalogSku rateSku = baseSku("RATE-001", "율 할인", 59999L);
        ShopCatalogSku amountSku = baseSku("AMOUNT-001", "금액 할인", 80000L);
        amountSku.setId(100L);
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(rateSku, amountSku));
        ShopCatalogSkuEventPrice rate = eventPrice(FIXTURE_SKU_ID, 1L,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        rate.setDiscountType(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE);
        rate.setDiscountValue(25L);
        ShopCatalogSkuEventPrice amount = eventPrice(100L, 1L,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        amount.setDiscountType(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT);
        amount.setDiscountValue(15000L);
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of(rate, amount));
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        List<PublicConsultationProductResponse> items = service.listByTenantSlug(SLUG);

        assertThat(items).hasSize(2);
        assertThat(items.get(0).eventPrice()).isEqualTo(44999L);
        assertThat(items.get(1).eventPrice()).isEqualTo(65000L);
    }

    @Test
    @DisplayName("event-only SKU — 활성이지만 정상가 이상이 되는 이벤트는 미적용으로 보고 제외")
    void eventOnly_invalidActiveEvent_excluded() {
        stubActiveTenant();
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(eventOnlyFixture()));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of(eventPrice(FIXTURE_SKU_ID, 60000L,
                        LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31))));
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        assertThat(service.listByTenantSlug(SLUG)).isEmpty();
    }

    @Test
    @DisplayName("비노출·비활성·테스트 SKU 제외 — findCatalog 결과 중 테스트 라벨만 추가 필터")
    void excludesTestLabeledSku() {
        stubActiveTenant();
        ShopCatalogSku testSku = baseSku(PublicTestProductFilter.BLOCKED_PUBLIC_SKU, "테스트 상품", 1000L);
        testSku.setId(1L);
        ShopCatalogSku ok = baseSku("OK-001", "정상 상품", 20000L);
        ok.setId(2L);
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of(testSku, ok));
        when(shopCatalogSkuEventPriceRepository.findActiveOnDateForSkuIds(
                eq(TENANT_ID), any(), eq(LocalDate.of(2026, 11, 11))))
                .thenReturn(List.of());
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        List<PublicConsultationProductResponse> items = service.listByTenantSlug(SLUG);

        assertThat(items).extracting(PublicConsultationProductResponse::skuCode).containsExactly("OK-001");
    }

    @Test
    @DisplayName("다른 테넌트 SKU는 조회하지 않음 — 슬러그 테넌트만 findCatalog")
    void otherTenantNeverQueried() {
        stubActiveTenant();
        when(shopCatalogSkuRepository.findCatalogForTenant(TENANT_ID)).thenReturn(List.of());
        service.useClock(fixedKst("2026-11-11T12:00:00Z"));

        service.listByTenantSlug(SLUG);

        verify(shopCatalogSkuRepository).findCatalogForTenant(eq(TENANT_ID));
        verify(shopCatalogSkuRepository, never()).findCatalogForTenant(eq("other-tenant"));
        verify(shopCatalogSkuEventPriceRepository, never())
                .findActiveOnDateForSkuIds(any(), any(), any());
    }

    @Test
    @DisplayName("테넌트 없음·비활성 → 빈 목록")
    void missingOrInactiveTenant_returnsEmpty() {
        when(tenantRepository.findBySubdomainIgnoreCase(SLUG)).thenReturn(Optional.empty());
        assertThat(service.listByTenantSlug(SLUG)).isEmpty();
        verify(shopCatalogSkuRepository, never()).findCatalogForTenant(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("응답 레코드에 id 필드 없음")
    void responseHasNoIdAccessor() {
        assertThat(PublicConsultationProductResponse.class.getRecordComponents())
                .extracting(rc -> rc.getName())
                .doesNotContain("id", "consultantId", "tenantId");
    }

    private void stubActiveTenant() {
        Tenant tenant = new Tenant();
        tenant.setTenantId(TENANT_ID);
        tenant.setSubdomain(SLUG);
        tenant.setStatus(Tenant.TenantStatus.ACTIVE);
        when(tenantRepository.findBySubdomainIgnoreCase(SLUG)).thenReturn(Optional.of(tenant));
    }

    private static ShopCatalogSku eventOnlyFixture() {
        ShopCatalogSku sku = baseSku(FIXTURE_SKU, FIXTURE_TITLE, 60000L);
        sku.setEventOnly(true);
        sku.setSessionMinutes(30);
        return sku;
    }

    private static ShopCatalogSkuEventPrice eventPrice(
            Long skuId,
            long priceMinor,
            LocalDate start,
            LocalDate end) {
        ShopCatalogSkuEventPrice row = new ShopCatalogSkuEventPrice();
        row.setId(7L);
        row.setTenantId(TENANT_ID);
        row.setSkuId(skuId);
        row.setEventPriceMinor(priceMinor);
        row.setStartDate(start);
        row.setEndDate(end);
        row.setIsDeleted(false);
        return row;
    }

    private static ShopCatalogSku baseSku(String code, String title, long price) {
        ShopCatalogSku sku = new ShopCatalogSku();
        sku.setId(FIXTURE_SKU_ID);
        sku.setTenantId(TENANT_ID);
        sku.setSkuCode(code);
        sku.setTitle(title);
        sku.setUnitPriceMinor(price);
        sku.setActive(true);
        sku.setCatalogVisible(true);
        sku.setSortOrder(1);
        sku.setSessionCount(1);
        sku.setUpdatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        return sku;
    }

    private static Clock fixedKst(String instant) {
        return Clock.fixed(Instant.parse(instant), KST);
    }
}
