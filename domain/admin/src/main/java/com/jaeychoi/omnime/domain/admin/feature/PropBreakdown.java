package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

/** 이벤트 하나를 속성 {@code prop}의 값으로 나눈 것. 그 속성이 없는 이벤트는 세지 않는다. 건수가 많은 순이다. */
public record PropBreakdown(String prop, List<PropValueCount> values) {

    public PropBreakdown {
        values = List.copyOf(values);
    }
}
