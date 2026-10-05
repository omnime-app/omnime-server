package com.jaeychoi.omnime.domain.integration.team;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.domain.integration.poll.PolledRoomRepository;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;

/**
 * 모임 수명이 연동에 미치는 일(2026-10-05 서버 설계 11절). 모임 쪽 유스케이스가 <b>이미 잡은 모임 잠금 안에서</b> 부르고, 여기서는
 * DB만 바꾼다.
 *
 * <ul>
 *   <li>모임장 넘기기·종료·완전 삭제 → 그 모임의 연동 모두에 해제 요청. 적힌 순간부터 받지 않고 한도·목록에서 빠진다. 제공자 쪽
 *       구독 해제·토큰 폐기·줄 지우기는 커밋 뒤에 한 번 바로 하고, 놓친 것은 해제 작업이 1분마다 줍는다
 *   <li>되살리기 → 받는 조건(모임 ACTIVE)이 저절로 다시 맞는다. 주기 읽기 상태만 지워 멈춘 동안의 글을 가져오지 않는다 — "처음
 *       보는 방" 규칙(integration-polling.md)
 *   <li>삭제 대기·혼자 남은 모임장 나가기는 부르지 않는다 — 모임 상태만으로 멈춘다
 * </ul>
 */
@RequiredArgsConstructor
public class DetachTeamIntegrations {

    private final IntegrationConnectionRepository connections;
    private final PolledRoomRepository polledRooms;
    private final DisconnectIntegration disconnect;
    private final AfterCommit afterCommit;
    private final Clock clock;

    public void ownerChanged(UUID teamId) {
        requestDisconnect(teamId, IntegrationDisconnectReason.OWNER_CHANGED);
    }

    public void ended(UUID teamId) {
        requestDisconnect(teamId, IntegrationDisconnectReason.TEAM_ENDED);
    }

    public void purged(UUID teamId) {
        requestDisconnect(teamId, IntegrationDisconnectReason.TEAM_PURGED);
    }

    public void restored(UUID teamId) {
        for (IntegrationConnection connection : connections.findLiveByTeamId(teamId)) {
            polledRooms.retainOnly(connection.id(), Set.of());
        }
    }

    private void requestDisconnect(UUID teamId, IntegrationDisconnectReason reason) {
        List<UUID> requested = connections.requestDisconnectByTeamId(teamId, reason, clock.instant());
        if (!requested.isEmpty()) {
            // 커밋이 되돌아가면 해제도 없다. 여기서 실패해도 해제 작업이 다시 줍는다 — completeRequested가 줄마다 삼킨다.
            afterCommit.run(() -> requested.forEach(disconnect::completeRequested));
        }
    }
}
