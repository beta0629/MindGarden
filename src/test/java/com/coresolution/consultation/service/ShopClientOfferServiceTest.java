package com.coresolution.consultation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopClientOfferConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.shop.offer.ShopClientOfferCreateRequest;
import com.coresolution.consultation.dto.shop.offer.ShopClientOfferResponse;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopClientOffer;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopClientOfferPaidLookupRepository;
import com.coresolution.consultation.repository.ShopClientOfferRepository;
import com.coresolution.consultation.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("ShopClientOfferService — 서버 금액 확정·본인·기록")
class ShopClientOfferServiceTest {

    private static final String TENANT = "tenant-offer";
    private static final Long CLIENT = 7L;
    private static final Long ADMIN = 1L;

    @Mock
    private ShopClientOfferRepository offerRepository;
    @Mock
    private ShopClientOfferPaidLookupRepository paidLookupRepository;
    @Mock
    private ShopCatalogSkuRepository skuRepository;
    @Mock
    private ShopCatalogPackageOfferResolver packageOfferResolver;
    @Mock
    private ClientShopCatalogService clientShopCatalogService;
    @Mock
    private ClientShopConsultantMappingService consultantMappingService;
    @Mock
    private UserRepository userRepository;

    private ShopClientOfferService service;

    @BeforeEach
    void setUp() {
        service = new ShopClientOfferService(offerRepository, paidLookupRepository, skuRepository,
                packageOfferResolver, clientShopCatalogService, consultantMappingService, userRepository);
    }

    private static User client() {
        User u = new User();
        u.setId(CLIENT);
        u.setTenantId(TENANT);
        u.setRole(UserRole.CLIENT);
        return u;
    }

    private static ShopCatalogSku source(String category) {
        ShopCatalogSku s = new ShopCatalogSku();
        s.setId(5L);
        s.setTenantId(TENANT);
        s.setSkuCode("SRC-1");
        s.setTitle("기본 10회기");
        s.setUnitPriceMinor(100000L);
        s.setSessionCount(10);
        s.setCatalogVisible(true);
        s.setActive(true);
        s.setCatalogCategory(category);
        s.setFieldCode("GENERAL");
        s.setConsultantId(9L);
        s.setSourcePackageCode(null);
        return s;
    }

    private void stubBase(ShopCatalogSku src) {
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT)).thenReturn(Optional.of(client()));
        when(skuRepository.findActiveByTenantAndSkuCode(TENANT, "SRC-1")).thenReturn(Optional.of(src));
    }

    /** 저장까지 가는 테스트만 호출한다(거부 경로에서 쓰지 않는 스텁을 두지 않기 위함). */
    private void stubSkuSave() {
        when(skuRepository.save(any(ShopCatalogSku.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void stubSaves() {
        stubSkuSave();
        when(offerRepository.save(any(ShopClientOffer.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    @DisplayName("생성 — 서버가 원가에서 최종가를 계산하고 숨김 SKU·기록을 남긴다")
    void create_serverConfirmsPrice() {
        ShopCatalogSku src = source(ShopCatalogCategory.CONSULTATION);
        stubBase(src);
        stubSaves();
        when(consultantMappingService.listActiveMappings(TENANT, CLIENT)).thenReturn(List.of());
        when(clientShopCatalogService.isVisibleForClientMappings(any(), any(), anyList())).thenReturn(true);

        ShopClientOfferResponse res = service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_RATE, 20L));

        assertEquals(100000L, res.originalPriceMinor());
        assertEquals(80000L, res.finalPriceMinor());
        assertTrue(res.offerSkuCode().startsWith(ShopClientOfferConstants.SKU_CODE_PREFIX));
        ArgumentCaptor<ShopCatalogSku> sku = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(skuRepository).save(sku.capture());
        assertEquals(80000L, sku.getValue().getUnitPriceMinor());
        assertFalse(sku.getValue().getCatalogVisible());
        assertEquals(null, sku.getValue().getSourcePackageCode());
        assertEquals(9L, sku.getValue().getConsultantId());
        ArgumentCaptor<ShopClientOffer> row = ArgumentCaptor.forClass(ShopClientOffer.class);
        verify(offerRepository).save(row.capture());
        assertEquals(ADMIN, row.getValue().getCreatedByUserId());
        assertEquals(ShopClientOfferConstants.DISCOUNT_TYPE_RATE, row.getValue().getDiscountType());
        assertEquals(20L, row.getValue().getDiscountValue());
    }

    @Test
    @DisplayName("생성 — 월 정액 상품은 전용 SKU 로 복제하지 않고 거절한다")
    void create_monthlySubscription_rejected() {
        ShopCatalogSku src = source(ShopCatalogCategory.CONSULTATION);
        src.setSourcePackageCode("PACKAGE_010");
        stubBase(src);
        when(packageOfferResolver.isMonthlySubscription(TENANT, "PACKAGE_010")).thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                        CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_NONE, null)));

        assertEquals(MonthlySubscriptionMessages.MSG_ONLINE_PURCHASE_NOT_ALLOWED, ex.getMessage());
        verify(skuRepository, never()).save(any());
        verify(offerRepository, never()).save(any());
    }

    @Test
    @DisplayName("생성 — 할인 없음(정가 그대로): 정가로 확정, 값은 0으로 기록, 원본 몰 상품 가격은 그대로")
    void create_noDiscount() {
        ShopCatalogSku src = source(ShopCatalogCategory.CONSULTATION);
        long srcPrice = src.getUnitPriceMinor() == null ? 0L : src.getUnitPriceMinor();
        stubBase(src);
        stubSaves();
        when(consultantMappingService.listActiveMappings(TENANT, CLIENT)).thenReturn(List.of());
        when(clientShopCatalogService.isVisibleForClientMappings(any(), any(), anyList())).thenReturn(true);

        ShopClientOfferResponse res = service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_NONE, null));

        assertEquals(100000L, res.finalPriceMinor());
        ArgumentCaptor<ShopClientOffer> row = ArgumentCaptor.forClass(ShopClientOffer.class);
        verify(offerRepository).save(row.capture());
        assertEquals(0L, row.getValue().getDiscountValue());
        assertEquals(srcPrice, src.getUnitPriceMinor() == null ? 0L : src.getUnitPriceMinor());
    }

    @Test
    @DisplayName("생성 — 직접 입력 판매 금액: 정가 이하로 확정하고 그 금액을 기록")
    void create_directPrice() {
        ShopCatalogSku src = source(ShopCatalogCategory.CONSULTATION);
        stubBase(src);
        stubSaves();
        when(consultantMappingService.listActiveMappings(TENANT, CLIENT)).thenReturn(List.of());
        when(clientShopCatalogService.isVisibleForClientMappings(any(), any(), anyList())).thenReturn(true);

        ShopClientOfferResponse res = service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_PRICE, 70000L));

        assertEquals(70000L, res.finalPriceMinor());
        ArgumentCaptor<ShopClientOffer> row = ArgumentCaptor.forClass(ShopClientOffer.class);
        verify(offerRepository).save(row.capture());
        assertEquals(70000L, row.getValue().getDiscountValue());
    }

    @Test
    @DisplayName("생성 — 내담자 배정과 맞지 않으면 저장하지 않는다")
    void create_notEligible() {
        ShopCatalogSku src = source(ShopCatalogCategory.CONSULTATION);
        stubBase(src);
        when(consultantMappingService.listActiveMappings(TENANT, CLIENT)).thenReturn(List.of());
        when(clientShopCatalogService.isVisibleForClientMappings(any(), any(), anyList())).thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                        CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_AMOUNT, 1000L)));
        assertEquals(ShopClientOfferConstants.MSG_CLIENT_NOT_ELIGIBLE, ex.getMessage());
        verify(skuRepository, never()).save(any(ShopCatalogSku.class));
        verify(offerRepository, never()).save(any(ShopClientOffer.class));
    }

    @Test
    @DisplayName("생성 — 다른 테넌트·내담자 아님이면 거부")
    void create_clientNotFound() {
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, ADMIN, new ShopClientOfferCreateRequest(
                        CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_AMOUNT, 1000L)));
        verify(offerRepository, never()).save(any(ShopClientOffer.class));
    }

    @Test
    @DisplayName("내담자 목록 — 본인 지정만 조회한다(내담자 ID 로만 조회)")
    void listForClient_scopedToClient() {
        when(offerRepository.findByTenantIdAndClientIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, CLIENT, ShopClientOfferConstants.STATUS_ACTIVE)).thenReturn(List.of());
        assertTrue(service.listForClient(TENANT, CLIENT, true).isEmpty());
        verify(offerRepository, never()).findByTenantIdAndClientIdAndIsDeletedFalseOrderByIdDesc(any(), any());
    }

    @Test
    @DisplayName("전용 SKU 주문 가능 — 활성 지정·미결제만 true, 타 내담자·취소·결제 완료는 false")
    void isActiveOfferForClient_cases() {
        String code = ShopClientOfferConstants.SKU_CODE_PREFIX + "X1";
        String active = ShopClientOfferConstants.STATUS_ACTIVE;
        when(offerRepository.existsByTenantIdAndClientIdAndOfferSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, code, active)).thenReturn(true);
        when(offerRepository.existsByTenantIdAndClientIdAndOfferSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, 99L, code, active)).thenReturn(false);
        when(paidLookupRepository.findSkuCodesByClientAndStatus(
                TENANT, CLIENT, com.coresolution.consultation.constant.ShopClientOrderStatus.PAID,
                java.util.Set.of(code))).thenReturn(List.of());
        assertTrue(service.isActiveOfferForClient(TENANT, CLIENT, code));
        assertFalse(service.isActiveOfferForClient(TENANT, 99L, code));
        assertFalse(service.isActiveOfferForClient(TENANT, null, code));

        String canceled = ShopClientOfferConstants.SKU_CODE_PREFIX + "X2";
        when(offerRepository.existsByTenantIdAndClientIdAndOfferSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, canceled, active)).thenReturn(false);
        assertFalse(service.isActiveOfferForClient(TENANT, CLIENT, canceled));

        String paid = ShopClientOfferConstants.SKU_CODE_PREFIX + "X3";
        when(offerRepository.existsByTenantIdAndClientIdAndOfferSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, paid, active)).thenReturn(true);
        when(paidLookupRepository.findSkuCodesByClientAndStatus(
                TENANT, CLIENT, com.coresolution.consultation.constant.ShopClientOrderStatus.PAID,
                java.util.Set.of(paid))).thenReturn(List.of(paid));
        assertFalse(service.isActiveOfferForClient(TENANT, CLIENT, paid));
    }

    private static ShopClientOffer existing(Long id, Long clientId, String sourceSku, String offerSku) {
        ShopClientOffer o = new ShopClientOffer();
        o.setId(id);
        o.setClientId(clientId);
        o.setSourceSkuCode(sourceSku);
        o.setOfferSkuCode(offerSku);
        o.setStatus(ShopClientOfferConstants.STATUS_ACTIVE);
        return o;
    }

    private ShopClientOfferCreateRequest request() {
        return new ShopClientOfferCreateRequest(
                CLIENT, "SRC-1", ShopClientOfferConstants.DISCOUNT_TYPE_AMOUNT, 1000L);
    }

    private void stubCreatable() {
        stubBase(source(ShopCatalogCategory.CONSULTATION));
        when(consultantMappingService.listActiveMappings(TENANT, CLIENT)).thenReturn(List.of());
        when(clientShopCatalogService.isVisibleForClientMappings(any(), any(), anyList())).thenReturn(true);
    }

    @Test
    @DisplayName("중복 — 결제 대기(ACTIVE·미결제) 지정이 있으면 400 메시지로 차단하고 저장하지 않는다")
    void create_blocksPendingDuplicate() {
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT)).thenReturn(Optional.of(client()));
        when(skuRepository.findActiveByTenantAndSkuCode(TENANT, "SRC-1"))
                .thenReturn(Optional.of(source(ShopCatalogCategory.CONSULTATION)));
        when(offerRepository.findByTenantIdAndClientIdAndSourceSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, "SRC-1", ShopClientOfferConstants.STATUS_ACTIVE))
                .thenReturn(List.of(existing(1L, CLIENT, "SRC-1", "OFFER_A")));
        when(paidLookupRepository.findSkuCodesByClientAndStatus(any(), any(), any(), any())).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(TENANT, ADMIN, request()));
        assertEquals(ShopClientOfferConstants.MSG_OFFER_ALREADY_PENDING, ex.getMessage());
        verify(skuRepository, never()).save(any(ShopCatalogSku.class));
        verify(offerRepository, never()).save(any(ShopClientOffer.class));
    }

    @Test
    @DisplayName("중복 — 기존 지정이 결제 완료면 재지정 가능")
    void create_allowedWhenPreviousPaid() {
        stubCreatable();
        stubSaves();
        when(offerRepository.findByTenantIdAndClientIdAndSourceSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, "SRC-1", ShopClientOfferConstants.STATUS_ACTIVE))
                .thenReturn(List.of(existing(1L, CLIENT, "SRC-1", "OFFER_A")));
        when(paidLookupRepository.findSkuCodesByClientAndStatus(any(), any(), any(), any()))
                .thenReturn(List.of("OFFER_A"));

        assertEquals(ShopClientOfferConstants.STATUS_ACTIVE, service.create(TENANT, ADMIN, request()).status());
    }

    @Test
    @DisplayName("중복 — 취소된 지정은 ACTIVE 조회에 없어 재지정 가능, 다른 내담자·다른 상품도 가능")
    void create_allowedWhenNoActiveForSameClientAndSku() {
        stubCreatable();
        stubSaves();
        // 취소·다른 내담자·다른 상품은 (내담자, 원본 상품, ACTIVE) 조회에 잡히지 않는다
        assertEquals(CLIENT, service.create(TENANT, ADMIN, request()).clientId());
        verify(offerRepository).findByTenantIdAndClientIdAndSourceSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, "SRC-1", ShopClientOfferConstants.STATUS_ACTIVE);
    }

    @Test
    @DisplayName("경합 — 내담자 잠금이 모든 조회보다 먼저 호출된다")
    void create_locksClientBeforeAnyRead() {
        stubCreatable();
        stubSaves();
        service.create(TENANT, ADMIN, request());
        InOrder order = inOrder(offerRepository, userRepository);
        order.verify(offerRepository).lockClientRow(TENANT, CLIENT);
        order.verify(userRepository).findByTenantIdAndId(TENANT, CLIENT);
        order.verify(offerRepository)
                .findByTenantIdAndClientIdAndSourceSkuCodeAndStatusAndIsDeletedFalse(
                        TENANT, CLIENT, "SRC-1", ShopClientOfferConstants.STATUS_ACTIVE);
    }

    @Test
    @DisplayName("경합 — 직렬화된 두 번째 지정은 첫 지정을 보고 차단된다")
    void create_secondSerializedCallBlocked() {
        stubCreatable();
        stubSkuSave();
        List<ShopClientOffer> store = new ArrayList<>();
        when(offerRepository.save(any(ShopClientOffer.class))).thenAnswer(i -> {
            ShopClientOffer saved = i.getArgument(0);
            saved.setId((long) store.size() + 1);
            store.add(saved);
            return saved;
        });
        when(offerRepository.findByTenantIdAndClientIdAndSourceSkuCodeAndStatusAndIsDeletedFalse(
                TENANT, CLIENT, "SRC-1", ShopClientOfferConstants.STATUS_ACTIVE)).thenAnswer(i -> List.copyOf(store));
        when(paidLookupRepository.findSkuCodesByClientAndStatus(any(), any(), any(), any())).thenReturn(List.of());

        service.create(TENANT, ADMIN, request());
        assertThrows(IllegalArgumentException.class, () -> service.create(TENANT, ADMIN, request()));
        assertEquals(1, store.size());
    }
}
