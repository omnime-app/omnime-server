package com.jaeychoi.omnime.domain.roster.rules;

/** 짝의 종류. */
public enum PairKind {
    /** 첫째가 근무하는 날·근무에 둘째도 함께 넣는다(신규 교육). */
    TOGETHER,
    /** 둘을 같은 날 같은 근무에 넣지 않는다(책임자 나누기). */
    APART
}
