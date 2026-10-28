package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.TeamRoute;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.RoomNameLookup;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 메신저 실행이 어느 모임의 방에서 왔는지 — 작업 행의 방으로만 본다(모델이 정하지 않는다). 새 일정 제안이 해석 길의 모임 연동처럼 그 모임의
 * 함께 보는 제안이 된다. 방 이름을 못 읽어도 제안은 그대로다 — 출처 칸이 빌 뿐이다.
 */
@Slf4j
@RequiredArgsConstructor
public final class MessengerRooms {
    private final InterpretationJobRepository jobs;
    private final RoomNameLookup names;

    Optional<TeamRoute> teamRouteOf(ToolContext context) {
        if (context.principal().channel() != AgentChannel.MESSENGER) {
            return Optional.empty();
        }
        Optional<InterpretationJob> job = context.requestId()
                .flatMap(id -> jobs.findByIdAndUserId(id, context.principal().userId()));
        Optional<RoomOrigin> room = job.map(InterpretationJob::roomOrigin)
                .filter(RoomOrigin::fromTeam)
                .filter(origin -> context.principal()
                        .connectionId()
                        .filter(origin.connectionId()::equals)
                        .isPresent());
        if (room.isEmpty()) {
            return Optional.empty();
        }
        String roomName;
        try {
            roomName = names.nameOf(room.get().connectionId(), room.get().externalRoomId())
                    .orElse(null);
        } catch (RuntimeException unavailable) {
            log.warn(
                    "room name for agent job {} skipped: {}",
                    context.requestId().orElse(null),
                    unavailable.toString());
            roomName = null;
        }
        return Optional.of(new TeamRoute(
                room.get().teamId(), job.get().inputSource(), room.get().externalRoomId(), roomName));
    }
}
