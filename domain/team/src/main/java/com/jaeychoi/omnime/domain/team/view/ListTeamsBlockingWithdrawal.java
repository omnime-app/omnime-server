package com.jaeychoi.omnime.domain.team.view;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴를 막는 모임들. 진행·끝난 모임에 모임장·멤버으로 있으면 탈퇴할 수 없다 — 나가거나(모임장은 넘기거나 삭제하거나) 한 뒤에 탈퇴한다
 * (2026-10-03 상세 설계 9절). 삭제 대기 중인 모임은 막지 않는다 — 이미 떠나는 중이고, 7일 뒤 함께 지워진다.
 *
 * <p><b>운영자가 숨긴 모임도 모임장이면 막는다 — 멤버가 남아 있을 때.</b> 숨긴 모임은 앱에서 없는 모임이지만 풀면 돌아온다. 그 사이 모임장이
 * 탈퇴하면 모임장 없는 모임이 남는다. 숨긴 모임의 멤버는 막지 않는다 — 나갈 길이 없고, 떠나도 모임이 망가지지 않는다. 혼자 남은 모임장도 막지
 * 않는다.
 *
 * <p>잠그지 않고 읽는다. 탈퇴 직전에 한 번 묻는 것이라, 그 사이 들어간 모임은 그 사람이 탈퇴한 뒤 멤버 목록에 이름 없이 남는다.
 */
@RequiredArgsConstructor
public class ListTeamsBlockingWithdrawal {

    private final Teams teams;

    /** 들어온 차례. 막는 모임이 없으면 비어 있다. */
    public List<BlockingTeam> of(UUID userId) {
        List<BlockingTeam> visible = teams.teamsOf(userId).stream()
                .filter(state -> !state.team().isPendingDelete())
                .flatMap(state ->
                        state
                                .roleOf(userId)
                                .map(role -> new BlockingTeam(state.team(), role, state.memberCount()))
                                .stream())
                .toList();
        List<BlockingTeam> hidden = teams.hiddenTeamsOwnedBy(userId).stream()
                .filter(state -> !state.team().isPendingDelete() && state.memberCount() > 1)
                .map(state -> new BlockingTeam(state.team(), TeamRole.OWNER, state.memberCount()))
                .toList();
        return Stream.concat(visible.stream(), hidden.stream()).toList();
    }
}
