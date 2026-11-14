package com.jaeychoi.omnime.domain.team.lifecycle;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.team.LockedTeam;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 모임을 움직이는 세 가지 일. 정기 작업이 차례로 부른다(2026-10-03 상세 설계 7절).
 *
 * <ol>
 *   <li><b>곧 끝남 알림</b> — 진행 중이고 끝나는 날까지 {@code endingNoticeLead}(3일)보다 덜 남은 모임의 멤버 모두에게. 끝나는
 *       날마다 한 번이고, 끝나는 날을 바꾸면 다시 간다.
 *   <li><b>끝나는 날</b> — 끝나면이 보관이면 끝남, 삭제면 삭제 대기(7일 뒤 완전 삭제)로. 기다리던 가입 신청은 거절로 닫고 신청자에게
 *       알린다. 삭제 대기면 모임 일정을 캘린더에서 뺀다. <b>"삭제됐어요" 알림은 보내지 않는다</b> — 3일 전 알림이 "이후 모임과 일정이
 *       삭제돼요"라고 이미 말했다(10/03 사용자).
 *   <li><b>완전 삭제</b> — 삭제 대기의 7일이 지난 모임의 일정을 지움 표시하고 모임을 지움 표시로 남긴다(재설계 PR-D — 행은 지우지 않는다).
 *       <b>운영자가 숨긴 모임도 정리한다</b>(설계 8절 — 전에는 숨김이 풀릴 때까지 정리되지 않았다).
 * </ol>
 *
 * <p><b>모임마다 따로 잠그고 다시 읽는다.</b> 찾을 때는 잠그지 않으므로 그 사이 모임장이 끝나는 날을 바꾸거나 되살렸을 수 있다 — 잠근
 * 뒤 조건이 맞지 않으면 건너뛴다. 잠금은 {@link Teams#lockedIfFree}({@code SKIP LOCKED})라 남(다른 서버의 같은 작업, 모임장의 요청)이
 * 잡고 있는 모임은 기다리지 않고 이번 회차에서 건너뛴다 — 회차 잠금 없이 여러 대가 함께 돌아도 서로 줄 서지 않는다. 모임 하나가 실패해도 그 모임만 되돌아가고 나머지는 계속한다. 로그에는 모임 id만 남긴다(이름은
 * 사용자가 쓴 글이다).
 */
@Slf4j
@RequiredArgsConstructor
public class AdvanceTeamLifecycle {

    private final Teams teams;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final TeamIntegrations integrations;
    private final Duration endingNoticeLead;
    private final Clock clock;

    /** @return 곧 끝남을 알린 모임 수 */
    public int noticeEnding(int limit) {
        Instant now = clock.instant();
        return each(
                "ending notice",
                teams.endingNoticeDue(now, endingNoticeLead, limit),
                teamId -> locked(teamId, locked -> {
                    Team team = locked.team();
                    if (!team.endingSoonAt(now, endingNoticeLead) || !locked.markEndingNoticed(team.endsAt())) {
                        return false;
                    }
                    events.ending(team, memberIds(locked));
                    return true;
                }));
    }

    /** @return 끝남 또는 삭제 대기로 보낸 모임 수 */
    public int endDue(int limit) {
        Instant now = clock.instant();
        return each(
                "end",
                teams.endDue(now, limit),
                teamId -> locked(teamId, locked -> {
                    if (!locked.team().endReachedAt(now)) {
                        return false;
                    }
                    List<TeamJoinRequest> declined = locked.pendingRequests();
                    Team ended = locked.team().ended(now);
                    locked.save(ended);
                    locked.declinePendingRequests(null, now);
                    if (ended.isPendingDelete()) {
                        schedules.hide(teamId);
                    } else {
                        schedules.archived(teamId);
                    }
                    // 끝나면 보관이든 삭제 대기든 연동은 해제한다 — 되살려도 연동은 없다(10/05 정함).
                    integrations.ended(teamId);
                    declined.forEach(request -> events.joinDeclined(ended, request));
                    return true;
                }));
    }

    /** @return 완전히 지운 모임 수 */
    public int purgeDue(int limit) {
        Instant now = clock.instant();
        return each("purge", teams.purgeDue(now, limit), teamId -> teams.lockedIfFreeEvenIfHidden(teamId, locked -> {
                    if (!locked.team().purgeDueAt(now)) {
                        return false;
                    }
                    schedules.purge(teamId);
                    integrations.purged(teamId);
                    locked.purge(now);
                    return true;
                })
                .orElse(false));
    }

    private boolean locked(UUID teamId, Predicate<LockedTeam> work) {
        return teams.lockedIfFree(teamId, work::test).orElse(false);
    }

    /**
     * 모임 하나의 실패가 나머지를 막지 않는다. 그 모임의 트랜잭션은 되돌아가고 다음 회차에 다시 집힌다. 힙이나 스택이 무너진
     * 상태에서 더 도는 것은 의미가 없으므로 {@link VirtualMachineError}만 그대로 올린다.
     */
    private static int each(String step, List<UUID> teamIds, Predicate<UUID> work) {
        int done = 0;
        for (UUID teamId : teamIds) {
            try {
                if (work.test(teamId)) {
                    done++;
                }
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                log.warn("team lifecycle {} failed: teamId={} reason={}", step, teamId, failure.toString(), failure);
            }
        }
        return done;
    }

    private static List<UUID> memberIds(LockedTeam locked) {
        return locked.members().stream().map(TeamMember::userId).toList();
    }
}
