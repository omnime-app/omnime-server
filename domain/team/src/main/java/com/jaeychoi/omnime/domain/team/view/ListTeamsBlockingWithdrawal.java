package com.jaeychoi.omnime.domain.team.view;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴를 막는 모임들. 진행·끝난 모임에 모임장·멤버으로 있으면 탈퇴할 수 없다 — 나가거나(모임장은 넘기거나 삭제하거나) 한 뒤에 탈퇴한다
 * (2026-10-03 상세 설계 9절). 삭제 대기 중인 모임은 막지 않는다 — 이미 떠나는 중이고, 7일 뒤 함께 지워진다.
 *
 * <p><b>운영자가 숨긴 모임의 모임장도 막는다</b>(재설계 PR-D, 설계 6절 — 2026-10-11에는 막지 않았다). 막지 않으면 숨긴 동안 모임장이 탈퇴한
 * 모임이 모임장 없이 남고, 풀면 모임장 없이 돌아온다. 숨긴 모임의 멤버는 막지 않는다 — 모임장이 남는다.
 *
 * <p>잠그지 않고 읽는다. 탈퇴 직전에 한 번 묻는 것이라, 그 사이 들어간 모임은 그 사람이 탈퇴한 뒤 멤버 목록에 이름 없이 남는다.
 */
@RequiredArgsConstructor
public class ListTeamsBlockingWithdrawal {

    private final Teams teams;

    /** 들어온 차례. 막는 모임이 없으면 비어 있다. */
    public List<BlockingTeam> of(UUID userId) {
        List<BlockingTeam> blocking = new ArrayList<>(teams.teamsOf(userId).stream()
                .filter(state -> !state.team().isPendingDelete())
                .flatMap(state ->
                        state
                                .roleOf(userId)
                                .map(role -> new BlockingTeam(state.team(), role, state.memberCount()))
                                .stream())
                .toList());
        teams.hiddenOwnedBy(userId).stream()
                .filter(overview -> !overview.team().isPendingDelete())
                .forEach(overview ->
                        blocking.add(new BlockingTeam(overview.team(), TeamRole.OWNER, overview.memberCount())));
        return List.copyOf(blocking);
    }
}
