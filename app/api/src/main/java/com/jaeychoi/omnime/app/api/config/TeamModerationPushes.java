package com.jaeychoi.omnime.app.api.config;

import java.util.Map;

import com.jaeychoi.omnime.domain.admin.team.HiddenTeam;
import com.jaeychoi.omnime.domain.admin.team.TeamModerationEffects;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 운영자가 모임을 숨기고 풀 때 모임 바깥에서 일어나는 일({@link TeamModerationEffects}). 일정은 삭제 대기 때와 같은 숨김 칸으로
 * 캘린더·목록·상세에서 빼고, 모임장에게 "운영 정책에 따라 모임이 가려졌어요."를 보낸다(모임 화면으로 데려가지 않는다 — 열리지 않는다).
 *
 * <p><b>같은 알림은 두 번 가지 않는다.</b> 숨기기는 숨김 칸이 비어 있을 때만 일어나고(상태 가드), 장부 키가 모임·숨긴 때라 같은 숨김을 두 번
 * 보내지 않는다. 다시 숨기면(풀었다가) 새 숨김이라 다시 간다. 커밋된 뒤에 보낸다.
 */
@Slf4j
@RequiredArgsConstructor
final class TeamModerationPushes implements TeamModerationEffects {

    static final String BODY = "운영 정책에 따라 모임이 가려졌어요.";

    private final HideTeamSchedules hiding;
    private final SendPushNotification push;
    private final AfterCommit afterCommit;

    @Override
    public void hidden(HiddenTeam team) {
        hiding.hide(team.teamId());
        if (team.ownerId() == null) {
            return;
        }
        QuotedTitle name = new QuotedTitle(team.name());
        PushNotification notice = new PushNotification(
                name.isBlank() ? TeamPushes.FALLBACK_TITLE : name.title(),
                BODY,
                Map.of("type", "team_moderated_hidden"));
        NotificationKey key = NotificationKey.team(team.teamId(), "moderated_hidden", team.at());
        afterCommit.run(() -> {
            try {
                push.send(team.ownerId(), NotificationCategory.TEAM, key, notice);
            } catch (RuntimeException failed) {
                log.warn("team moderation push failed: team={}: {}", team.teamId(), failed.toString());
            }
        });
    }

    @Override
    public void unhidden(HiddenTeam team) {
        if (!team.pendingDelete()) {
            hiding.unhide(team.teamId());
        }
    }
}
