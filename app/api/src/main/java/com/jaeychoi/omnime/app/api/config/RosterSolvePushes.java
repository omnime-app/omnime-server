package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveEvents;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 계산이 끝났다는 알림 — 모임장에게(화면 4절, 서버 설계 6절). 갈래는 {@link NotificationCategory#TEAM}, 제목은 모임 이름이다({@link
 * RosterRequestPushes}와 같다).
 *
 * <ul>
 *   <li>찾음 — "카페팀 12월 근무표 5개가 준비됐어요."
 *   <li>만들 수 없음(증명됨) — "카페팀 12월 근무표를 규칙대로 만들 수 없어요."
 *   <li>시간 초과 — "카페팀 12월 근무표를 시간 안에 찾지 못했어요."
 *   <li>신청 때문에 부족 — "카페팀 12월 근무표에 부족한 칸이 있어요."
 * </ul>
 *
 * <p>열쇠는 {@link NotificationKey#rosterRun}(계산 하나에 한 통) — 재전송 큐는 없다. 커밋된 뒤에만 보낸다. 실패(계산이 터짐)는 알리지 않는다 —
 * 화면이 다음에 읽을 때 실패를 본다. 근무표·모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class RosterSolvePushes implements RosterSolveEvents {

    private final SendPushNotification push;
    private final TeamDirectory teams;
    private final AfterCommit afterCommit;

    @Override
    public void finished(Roster roster, RosterSolveRun run, int candidateCount) {
        if (run.outcome() == null) {
            return;
        }
        Optional<UUID> owner = teams.membersOf(roster.teamId()).stream()
                .filter(member -> member.role() == TeamMemberRole.OWNER)
                .map(TeamMembership::userId)
                .findFirst();
        if (owner.isEmpty()) {
            return;
        }
        PushNotification notice = notice(roster, run, candidateCount, teamNameOf(roster));
        NotificationKey key = NotificationKey.rosterRun(roster.id(), run.id());
        afterCommit.run(() -> {
            try {
                push.send(owner.get(), NotificationCategory.TEAM, key, notice);
            } catch (RuntimeException failed) {
                log.warn("roster run push failed: roster={} run={}: {}", roster.id(), run.id(), failed.toString());
            }
        });
    }

    static PushNotification notice(Roster roster, RosterSolveRun run, int candidateCount, String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        String lead = team.isBlank() ? "" : team.title() + " ";
        String body =
                switch (run.outcome()) {
                    case FOUND -> lead + roster.title() + " " + candidateCount + "개가 준비됐어요";
                    case PROVEN_IMPOSSIBLE -> lead
                            + new QuotedTitle(roster.title()).unquotedWithObjectParticle()
                            + " 규칙대로 만들 수 없어요";
                    case TIMED_OUT -> lead
                            + new QuotedTitle(roster.title()).unquotedWithObjectParticle()
                            + " 시간 안에 찾지 못했어요";
                    case SHORTAGE -> lead + roster.title() + "에 부족한 칸이 있어요";
                };
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                PushBodies.sentence(body),
                Map.of(
                        "type", "roster_run",
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString(),
                        "runId", run.id().toString()));
    }

    private String teamNameOf(Roster roster) {
        return Optional.ofNullable(teams.cardsOf(List.of(roster.teamId())).get(roster.teamId()))
                .map(TeamCard::name)
                .orElse("");
    }
}
