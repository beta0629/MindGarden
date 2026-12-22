package com.coresolution.consultation.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.constant.ShopCheckoutConstants;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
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
import com.coresolution.consultation.service.ClientShopCartService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.service.ShopCatalogSkuEventPriceResolver;
import com.coresolution.consultation.service.ShopOrderableSkuService;
import com.coresolution.consultation.util.ShopCatalogSkuEventPricing;
import org.springframework.util.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

/**
 * 장바구니 구현.
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Service
@RequiredArgsConstructor
public class ClientShopCartServiceImpl implements ClientShopCartService {

    private final ShopCartRepository shopCartRepository;
    private final ShopCartLineRepository shopCartLineRepository;
    private final ShopOrderableSkuService shopOrderableSkuService;
    private final ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;
    private final ShopCatalogSkuEventPriceResolver shopCatalogSkuEventPriceResolver;

    @Override
    @Transactional(readOnly = true)
    public ShopCartResponse getCart(String tenantId, Long clientId) {
        Optional<ShopCart> cartOpt = shopCartRepository.findByTenantIdAndClientId(tenantId, clientId);
        if (cartOpt.isEmpty()) {
            return ShopCartResponse.builder().lines(List.of()).subtotalMinor(0L).build();
        }
        List<ShopCartLine> lines = shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cartOpt.get().getId());
        List<ShopCatalogSku> skus = new ArrayList<>(lines.size());
        for (ShopCartLine line : lines) {
            skus.add(line.getSku());
        }
        Map<Long, ShopCatalogSkuEventPrice> activeEvents = loadActiveEvents(tenantId, skus);
        List<ShopCartLineResponse> dtos = new ArrayList<>();
        long subtotal = 0L;
        for (ShopCartLine line : lines) {
            ShopCatalogSku sku = line.getSku();
            ShopCatalogOffer offer = resolveOffer(tenantId, sku);
            if (offer.linked() && !offer.sellable()) {
                continue;
            }
            long listPrice = offer.unitPriceMinor();
            ShopCatalogSkuEventPricing.AppliedEventPrice applied =
                    ShopCatalogSkuEventPricing.resolveApplied(activeEvent(activeEvents, sku), listPrice);
            if (!ShopCatalogSkuEventPricing.isPurchasable(sku, applied)) {
                continue;
            }
            long unit = ShopCatalogSkuEventPricing.unitPriceMinor(applied, listPrice);
            long lineTotal = unit * line.getQuantity();
            subtotal += lineTotal;
            int sessionCount = offer.sessionCount();
            dtos.add(ShopCartLineResponse.builder()
                    .skuCode(sku.getSkuCode())
                    .title(offer.title())
                    .quantity(line.getQuantity())
                    .unitPriceMinor(unit)
                    .lineTotalMinor(lineTotal)
                    .listPriceMinor(listPrice)
                    .eventPriceMinor(applied != null ? applied.eventPriceMinor() : null)
                    .eventDiscountType(applied != null ? applied.discountType() : null)
                    .eventDiscountValue(applied != null ? applied.discountValue() : null)
                    .sessionCount(sessionCount)
                    .packageType(ShopSessionCountConstants.resolvePackageType(sessionCount))
                    .build());
        }
        return ShopCartResponse.builder().lines(dtos).subtotalMinor(subtotal).build();
    }

    @Override
    @Transactional
    public void replaceCart(String tenantId, Long clientId, ShopCartReplaceRequest request) {
        Map<String, Integer> merged = new LinkedHashMap<>();
        for (ShopCartLineRequest line : request.getLines()) {
            String code = line.getSkuCode().trim();
            if (code.isEmpty()) {
                throw new IllegalArgumentException("skuCode가 비어 있습니다.");
            }
            merged.merge(code, line.getQuantity(), Integer::sum);
        }
        if (merged.size() > ShopCheckoutConstants.MAX_CART_LINES) {
            throw new IllegalArgumentException("장바구니 라인 수가 상한을 초과했습니다.");
        }
        for (Map.Entry<String, Integer> e : merged.entrySet()) {
            if (e.getValue() == null || e.getValue() < 1 || e.getValue() > ShopCheckoutConstants.MAX_LINE_QUANTITY) {
                throw new IllegalArgumentException("수량이 유효하지 않습니다.");
            }
        }

        ShopCart cart = shopCartRepository.findByTenantIdAndClientId(tenantId, clientId).orElseGet(() -> {
            ShopCart c = ShopCart.builder().clientId(clientId).build();
            c.setTenantId(tenantId);
            return shopCartRepository.save(c);
        });

        shopCartLineRepository.hardDeleteByCartId(cart.getId());
        shopCartLineRepository.flush();

        List<ShopCatalogSku> skus = new ArrayList<>(merged.size());
        for (Map.Entry<String, Integer> e : merged.entrySet()) {
            skus.add(shopOrderableSkuService
                    .findOrderableForClient(tenantId, e.getKey(), clientId)
                    .orElseThrow(() -> new IllegalArgumentException("유효하지 않은 상품 코드입니다: " + e.getKey())));
        }
        Map<Long, ShopCatalogSkuEventPrice> activeEvents = loadActiveEvents(tenantId, skus);
        int index = 0;
        for (Map.Entry<String, Integer> e : merged.entrySet()) {
            ShopCatalogSku sku = skus.get(index++);
            ShopCatalogOffer offer = resolveOffer(tenantId, sku);
            if (!offer.sellable()) {
                throw new IllegalArgumentException(
                        ShopCatalogSkuConstants.PACKAGE_NOT_SELLABLE_MESSAGE);
            }
            ShopCatalogSkuEventPricing.AppliedEventPrice applied = ShopCatalogSkuEventPricing.resolveApplied(
                    activeEvent(activeEvents, sku), offer.unitPriceMinor());
            if (!ShopCatalogSkuEventPricing.isPurchasable(sku, applied)) {
                throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.EVENT_ONLY_NOT_ACTIVE_MESSAGE);
            }
            ShopCartLine cl = ShopCartLine.builder()
                    .cart(cart)
                    .sku(sku)
                    .quantity(e.getValue())
                    .build();
            cl.setTenantId(tenantId);
            shopCartLineRepository.save(cl);
        }
    }

    private Map<Long, ShopCatalogSkuEventPrice> loadActiveEvents(String tenantId, List<ShopCatalogSku> skus) {
        List<Long> ids = new ArrayList<>(skus.size());
        for (ShopCatalogSku sku : skus) {
            if (sku != null && sku.getId() != null) {
                ids.add(sku.getId());
            }
        }
        return shopCatalogSkuEventPriceResolver.loadActiveBySkuId(tenantId, ids);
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
}
