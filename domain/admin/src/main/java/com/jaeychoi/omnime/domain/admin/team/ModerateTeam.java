package com.jaeychoi.omnime.domain.admin.team;

import java.time.Clock;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 모임 숨기기·풀기(OPERATOR 이상, 기획 2026-10-08 Q4 — 삭제는 하지 않는다). 숨기면 멤버를 포함한 모두에게서 모임과 그 일정이 사라지고 모임장에게
 * "운영 정책에 따라 모임이 가려졌어요."가 간다. 풀면 그대로 돌아오고 알리지 않는다.
 *
 * <p><b>한 번만 숨기고 한 번만 알린다.</b> 이미 숨긴 모임을 다시 숨기면 아무것도 하지 않는다(감사 로그도 없다) — 숨김 칸이 비어 있을 때만 적는
 * 조건부 쓰기가 상태 가드이고, 알림 장부 키(모임·숨긴 때)가 두 번째 안전망이다.
 */
@RequiredArgsConstructor
public class ModerateTeam {

    private final AdminTeamRepository teams;
    private final TeamModerationEffects effects;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @return 이번에 숨겼으면 참, 이미 숨겨 있었으면 거짓
     * @throws AdminTeamNotFoundException 없는 모임이다(404)
     */
    @Transactional
    public boolean hide(UUID adminId, UUID teamId, String ip) {
        return teams.hide(teamId, clock.instant())
                .map(hidden -> {
                    effects.hidden(hidden);
                    audit.record(adminId, AdminAuditAction.HIDE_TEAM, GetAdminTeam.TARGET_TYPE, teamId, ip);
                    return true;
                })
                .orElseGet(() -> requireExists(teamId));
    }

    /**
     * @return 이번에 풀었으면 참, 숨겨 있지 않았으면 거짓
     * @throws AdminTeamNotFoundException 없는 모임이다(404)
     */
    @Transactional
    public boolean unhide(UUID adminId, UUID teamId, String ip) {
        return teams.unhide(teamId, clock.instant())
                .map(shown -> {
                    effects.unhidden(shown);
                    audit.record(adminId, AdminAuditAction.UNHIDE_TEAM, GetAdminTeam.TARGET_TYPE, teamId, ip);
                    return true;
                })
                .orElseGet(() -> requireExists(teamId));
    }

    private boolean requireExists(UUID teamId) {
        if (!teams.exists(teamId)) {
            throw new AdminTeamNotFoundException(teamId);
        }
        return false;
    }
}
