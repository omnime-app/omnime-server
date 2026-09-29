package com.jaeychoi.omnime.domain.admin.cost;

import java.time.LocalDate;

/** UTC 하루의 AI 비용(원)과 기간 첫날부터 그날까지 쌓인 비용. 매출 비율 선과 견줄 때 쌓인 쪽을 본다. */
public record DailyCost(LocalDate date, long costKrw, long cumulativeKrw) {}
