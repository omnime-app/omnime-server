package com.jaeychoi.omnime.domain.admin.withdrawal;

/** 기간 안에서 한 사유를 고른 탈퇴 수. */
public record WithdrawalReasonCount(String reason, long count) {}
