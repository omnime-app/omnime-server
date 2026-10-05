package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 그 사람이 남긴 기다리는 가입 신청을 취소한다. 남겨 두면 모임장의 신청 목록에 떠나간 사람이 남고, 받는 순간 탈퇴한 사람이
 * 멤버이 된다. 멤버으로 있는 모임은 이 정리까지 오지 않는다 — {@link TeamWithdrawalBlocker}가 탈퇴를 먼저 막는다.
 */
@RequiredArgsConstructor
final class TeamWithdrawalTeardown implements WithdrawalTeardown {

    private final CancelJoinRequest cancelJoinRequest;

    @Override
    public void tearDown(UUID userId) {
        cancelJoinRequest.cancelAllBy(userId);
    }
}
