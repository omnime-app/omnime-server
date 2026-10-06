package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.TeamDuplicateLookup;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleQueries;

import lombok.RequiredArgsConstructor;

/**
 * 모임 연동의 재공지를 그 모임의 모임 일정에서 찾는다. 개인 해석의 중복 보기({@code DetectDuplicateSchedule})와 같은 창 — 같은 방에서
 * 온 모임 일정이 말한 때 앞뒤 {@code window} 안에 시작하면 중복으로 본다.
 */
@RequiredArgsConstructor
final class TeamScheduleDuplicates implements TeamDuplicateLookup {

    private final TeamScheduleQueries queries;
    private final Duration window;

    @Override
    public boolean alreadyInTeam(UUID teamId, InterpretationOrigin origin, OffsetDateTime startAt) {
        if (origin.platform() == null || origin.room() == null || origin.room().isBlank() || startAt == null) {
            return false;
        }
        return queries.hasFromRoom(
                teamId, origin.platform(), origin.room(), startAt.minus(window), startAt.plus(window));
    }
}
