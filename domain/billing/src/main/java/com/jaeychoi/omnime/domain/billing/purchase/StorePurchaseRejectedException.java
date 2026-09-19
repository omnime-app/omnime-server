package com.jaeychoi.omnime.domain.billing.purchase;

import com.jaeychoi.omnime.support.common.DomainException;

/** 거래를 받지 않는다. 무엇 때문인지는 {@link #reason()}이 가른다 — 앱이 할 일이 다르다. */
public class StorePurchaseRejectedException extends DomainException {

    private final Reason reason;

    public StorePurchaseRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public StorePurchaseRejectedException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        /** 서명이 Apple 것이 아니거나 우리 앱의 거래가 아니다. */
        INVALID_TRANSACTION,
        /** 가족 공유로 받은 구매. 이 서비스는 개인 구매만 받는다. */
        FAMILY_SHARED,
        /** 우리가 파는 상품이 아니다. */
        UNKNOWN_PRODUCT,
        /** 다른 Omnime 계정이 산 것이다. 같은 Apple ID로 다른 계정에 로그인한 경우다. */
        OTHER_ACCOUNT
    }
}
