package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.view.ListTeamsBlockingWithdrawal;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlock;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlocker;

import lombok.RequiredArgsConstructor;

/**
 * 진행·끝난 모임에 모임장·멤버으로 있으면 탈퇴를 막는다(2026-10-03 상세 설계 9절). 삭제 대기 중인 모임은 막지 않는다.
 * {@code domain:user}는 모임을 모르므로 모임을 {@link WithdrawalBlock}으로 옮겨 담는 일을 {@code app:api}가 한다.
 */
@RequiredArgsConstructor
final class TeamWithdrawalBlocker implements WithdrawalBlocker {

    private final ListTeamsBlockingWithdrawal blockingTeams;

    @Override
    public List<WithdrawalBlock> blocksOf(UUID userId) {
        return blockingTeams.of(userId).stream()
                .map(blocking -> new WithdrawalBlock(
                        blocking.team().id(),
                        blocking.team().name(),
                        blocking.role().name(),
                        blocking.team().status().name(),
                        blocking.memberCount()))
                .toList();
    }
}
