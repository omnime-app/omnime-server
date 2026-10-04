package com.jaeychoi.omnime.app.api.config;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 모임 알림 — 문구는 화면 문서의 알림 표 그대로다(2026-10-03 상세 설계 8절). 갈래는 {@link NotificationCategory#TEAM} 하나라 받는
 * 사람이 "모임" 알림을 끄면 아무것도 가지 않는다.
 *
 * <p><b>커밋된 뒤에만 보낸다.</b> 유스케이스는 모임을 잠근 트랜잭션 안에서 부르므로, 되돌아간 거절·내보내기가 알림으로 새지 않게 모든
 * 발송을 {@link AfterCommit}에 건다. 닉네임과 시간대도 그때 읽는다.
 *
 * <p>제목은 모임 이름이다 — 함께하는 챌린지 알림이 일정 이름을 제목으로 쓰는 것과 같다. 본문의 모임 이름 뒤 이/가는 받침에 맞춘다
 * ({@link QuotedTitle}). 모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 *
 * <p>누르면 갈 곳은 {@code data.type}이 정한다. 모임에 더는 들어갈 수 없는 사람(내보내짐·삭제·되살릴 때 빠짐)에게는
 * {@code teamId}를 싣지 않는다.
 *
 * <p>보내다 실패해도 바뀐 상태는 그대로다. 받는 사람 하나의 실패가 다른 사람의 알림을 막지 않게 사람마다 삼키고 남긴다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamPushes implements TeamEvents {

    /** 닉네임이 없는 사람(탈퇴 뒤 익명화). 함께하는 챌린지 알림처럼 건너뛰지 않고 이름만 비운다. */
    static final String UNKNOWN_NAME = "알 수 없는 사용자";

    /** 모임 이름이 비어 있을 때의 제목. 이름은 필수라 실제로는 오지 않는다 — 빈 제목은 보낼 수 없어서 둔다. */
    static final String FALLBACK_TITLE = "모임";

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);

    private final SendPushNotification push;
    private final ScheduleMembers names;
    private final UserRepository users;
    private final TeamAllowances allowances;
    private final AfterCommit afterCommit;

    @Override
    public void joinRequested(Team team, UUID ownerId, TeamJoinRequest request) {
        afterCommit.run(() -> {
            QuotedTitle name = new QuotedTitle(team.name());
            String body = nameOf(request.userId()) + " 님이 " + name.bracketed() + " 가입을 신청했어요";
            send(
                    ownerId,
                    NotificationKey.teamJoinRequest(request.id(), "requested"),
                    notice(team, body, "team_join_requested", true));
        });
    }

    @Override
    public void joinApproved(Team team, TeamJoinRequest request) {
        afterCommit.run(() -> send(
                request.userId(),
                NotificationKey.teamJoinRequest(request.id(), "approved"),
                notice(team, new QuotedTitle(team.name()).bracketed() + " 가입이 승인됐어요", "team_join_approved", true)));
    }

    @Override
    public void joinDeclined(Team team, TeamJoinRequest request) {
        afterCommit.run(() -> send(
                request.userId(),
                NotificationKey.teamJoinRequest(request.id(), "declined"),
                notice(team, new QuotedTitle(team.name()).bracketed() + " 가입 신청이 거절됐어요", "team_join_declined", true)));
    }

    @Override
    public void memberJoined(Team team, UUID ownerId, TeamMember member) {
        if (ownerId.equals(member.userId())) {
            return;
        }
        afterCommit.run(() -> {
            String body = nameOf(member.userId()) + " 님이 " + new QuotedTitle(team.name()).bracketed() + "에 참여했어요";
            send(
                    ownerId,
                    NotificationKey.team(team.id(), "member_joined:" + member.userId(), member.joinedAt()),
                    notice(team, body, "team_member_joined", true));
        });
    }

    @Override
    public void memberRemoved(Team team, UUID memberId, Instant removedAt) {
        afterCommit.run(() -> send(
                memberId,
                NotificationKey.team(team.id(), "member_removed", removedAt),
                notice(
                        team,
                        new QuotedTitle(team.name()).bracketed() + "에서 내보내졌어요. 모임 일정도 캘린더에서 삭제됐어요",
                        "team_member_removed",
                        false)));
    }

    @Override
    public void ownerChanged(Team team, UUID newOwnerId, Instant changedAt) {
        afterCommit.run(() -> send(
                newOwnerId,
                NotificationKey.team(team.id(), "owner_changed", changedAt),
                notice(team, new QuotedTitle(team.name()).bracketed() + "의 새 모임장이 됐어요", "team_owner_changed", true)));
    }

    @Override
    public void deleted(Team team, UUID actor, List<UUID> members) {
        List<UUID> recipients = withoutActor(members, actor);
        afterCommit.run(() -> {
            PushNotification notice = notice(
                    team,
                    new QuotedTitle(team.name()).bracketedWithSubjectParticle() + " 삭제됐어요. 모임 일정도 캘린더에서 삭제됐어요",
                    "team_deleted",
                    false);
            NotificationKey key = NotificationKey.team(team.id(), "deleted", team.deleteRequestedAt());
            recipients.forEach(user -> send(user, key, notice));
        });
    }

    @Override
    public void restored(Team team, UUID actor, List<UUID> members) {
        List<UUID> recipients = withoutActor(members, actor);
        afterCommit.run(() -> {
            PushNotification notice = notice(
                    team,
                    new QuotedTitle(team.name()).bracketedWithSubjectParticle() + " 다시 활성화됐어요",
                    "team_restored",
                    true);
            NotificationKey key = NotificationKey.team(team.id(), "restored", team.updatedAt());
            recipients.forEach(user -> send(user, key, notice));
        });
    }

    @Override
    public void restoreExcluded(Team team, List<UUID> excluded) {
        List<UUID> recipients = List.copyOf(excluded);
        afterCommit.run(() -> {
            String subject = new QuotedTitle(team.name()).bracketedWithSubjectParticle();
            NotificationKey key = NotificationKey.team(team.id(), "restore_excluded", team.updatedAt());
            recipients.forEach(user -> send(
                    user,
                    key,
                    notice(
                            team,
                            subject + " 다시 활성화됐지만, 참여 중인 모임이 "
                                    + allowances.of(user).maxTeams() + "개라 다시 참여하지 못했어요",
                            "team_restore_excluded",
                            false)));
        });
    }

    @Override
    public void ending(Team team, List<UUID> members) {
        List<UUID> recipients = List.copyOf(members);
        afterCommit.run(() -> {
            String subject = new QuotedTitle(team.name()).bracketedWithSubjectParticle();
            String after = team.endPolicy() == EndPolicy.DELETE ? "이후 모임과 일정이 삭제돼요" : "이후에는 보기만 할 수 있어요";
            NotificationKey key = NotificationKey.team(team.id(), "ending", team.endsAt());
            recipients.forEach(user -> zoneOf(user)
                    .map(zone -> subject + " " + MONTH_DAY.format(team.endsAt().atZone(zone)) + "에 종료돼요. " + after)
                    .ifPresent(body -> send(user, key, notice(team, body, "team_ending", true))));
        });
    }

    static PushNotification notice(Team team, String body, String type, boolean reachable) {
        QuotedTitle name = new QuotedTitle(team.name());
        Map<String, String> data =
                reachable ? Map.of("type", type, "teamId", team.id().toString()) : Map.of("type", type);
        return new PushNotification(name.isBlank() ? FALLBACK_TITLE : name.title(), body, data);
    }

    private static List<UUID> withoutActor(List<UUID> members, UUID actor) {
        return members.stream().filter(user -> !user.equals(actor)).distinct().toList();
    }

    private String nameOf(UUID userId) {
        return names.nicknamesOf(List.of(userId)).getOrDefault(userId, UNKNOWN_NAME);
    }

    /** 받는 사람의 시간대. 계정이 없으면 보낼 사람도 없다 — 발송이 어차피 건너뛴다. */
    private Optional<ZoneId> zoneOf(UUID userId) {
        return users.findById(userId).map(User::timezone);
    }

    private void send(UUID user, NotificationKey key, PushNotification notice) {
        try {
            push.send(user, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("team push failed: user={} key={}: {}", user, key.value(), failed.toString());
        }
    }
}
