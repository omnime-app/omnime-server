package com.jaeychoi.omnime.domain.billing.purchase;

/**
 * 거래가 난 곳. TestFlight와 개발 빌드의 구매는 샌드박스이고 <b>운영 서버로 온다.</b>
 *
 * <p>샌드박스 거래도 권한을 켠다 — 테스터가 실제 흐름을 볼 수 있어야 한다. 대신 기록해 두어 관리
 * 콘솔에서 가른다.
 */
public enum StoreEnvironment {
    PRODUCTION,
    SANDBOX
}
