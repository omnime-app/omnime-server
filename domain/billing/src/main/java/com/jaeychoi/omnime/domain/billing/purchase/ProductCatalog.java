package com.jaeychoi.omnime.domain.billing.purchase;

import java.util.Map;
import java.util.Optional;

/**
 * 파는 상품과 각각이 켜 주는 것. 설정에서 온다 — App Store Connect에 상품을 만든 뒤 여기 적는다.
 *
 * <p><b>비어 있으면 파는 것이 없다.</b> 따로 끄는 스위치를 두지 않는 이유다 — 상품이 없으면 검증할 거래가
 * 생길 수 없고, 앱은 {@link #purchasable()}이 거짓이면 결제 화면을 그리지 않는다.
 */
public final class ProductCatalog {

    private final Map<String, Entitlement> products;

    public ProductCatalog(Map<String, Entitlement> products) {
        this.products = Map.copyOf(products);
    }

    public Optional<Entitlement> entitlementOf(String productId) {
        return Optional.ofNullable(products.get(productId));
    }

    public Map<String, Entitlement> products() {
        return products;
    }

    public boolean purchasable() {
        return !products.isEmpty();
    }
}
