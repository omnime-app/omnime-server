package com.jaeychoi.omnime.domain.admin.metrics;

/** 이름 하나에 개수 하나. 상태 분포·사유 분포처럼 축이 하나인 집계가 전부 이 모양이다. */
public record LabelCount(String label, long count) {}
