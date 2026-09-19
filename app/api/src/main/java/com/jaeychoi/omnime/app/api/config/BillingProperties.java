package com.jaeychoi.omnime.app.api.config;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;

/**
 * 파는 상품과 환불 정책({@code application-billing.yml}). App Store 검증 설정은 인프라가 따로 읽는다.
 *
 * @param products 상품 ID → 켜 주는 것. 비어 있으면 파는 것이 없다
 */
@ConfigurationProperties(prefix = "billing")
public record BillingProperties(Map<String, Entitlement> products, RefundPolicy refundPolicy) {

    public BillingProperties {
        products = products == null ? Map.of() : products;
    }

    ProductCatalog toCatalog() {
        return new ProductCatalog(products);
    }
}
