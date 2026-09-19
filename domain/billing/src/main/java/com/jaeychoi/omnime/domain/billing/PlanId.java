package com.jaeychoi.omnime.domain.billing;

import java.util.Locale;

/**
 * 요금제. 한 사람은 언제나 이 중 하나에 있다.
 *
 * <p><b>닫혀 있다.</b> 요금제가 늘면 한도 값만이 아니라 앱의 화면과 파는 상품이 함께 바뀐다 — 설정 한 줄로
 * 새 요금제가 생기는 일은 없어야 한다. 상한 숫자는 반대로 설정이다({@link PlanCatalog}).
 */
public enum PlanId {
    FREE,
    PLUS;

    /** 응답과 설정에 쓰는 이름. 소문자다. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
