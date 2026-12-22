package com.coresolution.consultation.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.dto.shop.ShopCartLineRequest;
import com.coresolution.consultation.dto.shop.ShopCartLineResponse;
import com.coresolution.consultation.dto.shop.ShopCartReplaceRequest;
import com.coresolution.consultation.dto.shop.ShopCartResponse;
import com.coresolution.consultation.entity.ShopCart;
import com.coresolution.consultation.entity.ShopCartLine;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.repository.ShopCartLineRepository;
import com.coresolution.consultation.repository.ShopCartRepository;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.service.ShopCatalogSkuEventPriceResolver;
import com.coresolution.consultation.service.ShopOrderableSkuService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ClientShopCartServiceImpl} 이벤트 가격 연동 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-23
 */
@ExtendWith(MockitoExtension.class)
class ClientShopCartServiceImplTest {

    private static final String TENANT = "tenant-cart";
    private static final Long CLIENT_ID = 7L;

    @Mock
    private ShopCartRepository shopCartRepository;

    @Mock
    private ShopCartLineRepository shopCartLineRepository;

    @Mock
    private ShopOrderableSkuService shopOrderableSkuService;

    @Mock
    private ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;

    @Mock
    private ShopCatalogSkuEventPriceResolver shopCatalogSkuEventPriceResolver;

    @InjectMocks
    private ClientShopCartServiceImpl service;

    @Test
    @DisplayName("getCart — 활성 RATE 이벤트면 라인 단가·합계는 이벤트가, listPrice 는 정상가")
    void getCart_activeRateEvent_usesEventUnitPrice() {
        ShopCart cart = cart();
        ShopCartLine line = ShopCartLine.builder().cart(cart).sku(sku(10L, "SKU-RATE", false)).quantity(2).build();
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any()))
                .thenReturn(Map.of(10L, event(10L, ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE, 20L)));

        ShopCartResponse response = service.getCart(TENANT, CLIENT_ID);

        ShopCartLineResponse dto = response.getLines().get(0);
        assertEquals(48_000L, dto.getUnitPriceMinor());
        assertEquals(96_000L, dto.getLineTotalMinor());
        assertEquals(60_000L, dto.getListPriceMinor());
        assertEquals(Long.valueOf(48_000L), dto.getEventPriceMinor());
        assertEquals(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE, dto.getEventDiscountType());
        assertEquals(Long.valueOf(20L), dto.getEventDiscountValue());
        assertEquals(96_000L, response.getSubtotalMinor());
    }

    @Test
    @DisplayName("getCart — 이벤트 없는 일반 SKU 는 정상가, 이벤트 전용 SKU 는 라인에서 제외")
    void getCart_eventOnlyWithoutEvent_skippedAndRegularKept() {
        ShopCart cart = cart();
        ShopCartLine regular = ShopCartLine.builder().cart(cart).sku(sku(10L, "SKU-REG", false)).quantity(1).build();
        ShopCartLine eventOnly = ShopCartLine.builder().cart(cart).sku(sku(11L, "SKU-EVT", true)).quantity(1).build();
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(regular, eventOnly));
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any())).thenReturn(Map.of());

        ShopCartResponse response = service.getCart(TENANT, CLIENT_ID);

        assertEquals(1, response.getLines().size());
        ShopCartLineResponse dto = response.getLines().get(0);
        assertEquals("SKU-REG", dto.getSkuCode());
        assertEquals(60_000L, dto.getUnitPriceMinor());
        assertEquals(60_000L, dto.getListPriceMinor());
        assertNull(dto.getEventPriceMinor());
        assertEquals(60_000L, response.getSubtotalMinor());
    }

    @Test
    @DisplayName("replaceCart — 이벤트 전용 SKU 는 활성 이벤트가 없으면 담기 거부")
    void replaceCart_eventOnlyWithoutEvent_rejected() {
        ShopCart cart = cart();
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopOrderableSkuService.findOrderableForClient(TENANT, "SKU-EVT", CLIENT_ID))
                .thenReturn(Optional.of(sku(11L, "SKU-EVT", true)));
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any())).thenReturn(Map.of());
        ShopCartReplaceRequest request = ShopCartReplaceRequest.builder()
                .lines(List.of(ShopCartLineRequest.builder().skuCode("SKU-EVT").quantity(1).build()))
                .build();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.replaceCart(TENANT, CLIENT_ID, request));

        assertEquals(ShopCatalogSkuEventPriceConstants.EVENT_ONLY_NOT_ACTIVE_MESSAGE, ex.getMessage());
        verify(shopCartLineRepository, never()).save(any());
    }

    @Test
    @DisplayName("replaceCart — 이벤트 전용 SKU 도 활성 이벤트가 있으면 담기 허용")
    void replaceCart_eventOnlyWithActiveEvent_saved() {
        ShopCart cart = cart();
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopOrderableSkuService.findOrderableForClient(TENANT, "SKU-EVT", CLIENT_ID))
                .thenReturn(Optional.of(sku(11L, "SKU-EVT", true)));
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any()))
                .thenReturn(Map.of(11L, event(11L, ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT, 5_000L)));
        ShopCartReplaceRequest request = ShopCartReplaceRequest.builder()
                .lines(List.of(ShopCartLineRequest.builder().skuCode("SKU-EVT").quantity(1).build()))
                .build();

        service.replaceCart(TENANT, CLIENT_ID, request);

        verify(shopCartLineRepository).save(any(ShopCartLine.class));
    }

    private static ShopCart cart() {
        ShopCart cart = ShopCart.builder().clientId(CLIENT_ID).build();
        cart.setId(1L);
        cart.setTenantId(TENANT);
        return cart;
    }

    private static ShopCatalogSku sku(Long id, String code, boolean eventOnly) {
        ShopCatalogSku sku = ShopCatalogSku.builder()
                .skuCode(code)
                .title("상품 " + code)
                .unitPriceMinor(60_000L)
                .sessionCount(4)
                .catalogCategory(ShopCatalogCategory.CONSULTATION)
                .build();
        sku.setId(id);
        sku.setTenantId(TENANT);
        sku.setEventOnly(eventOnly);
        return sku;
    }

    private static ShopCatalogSkuEventPrice event(Long skuId, String discountType, Long discountValue) {
        ShopCatalogSkuEventPrice row = ShopCatalogSkuEventPrice.builder()
                .skuId(skuId)
                .eventPriceMinor(1L)
                .discountType(discountType)
                .discountValue(discountValue)
                .startDate(LocalDate.of(2026, 12, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .build();
        row.setTenantId(TENANT);
        return row;
    }
}
