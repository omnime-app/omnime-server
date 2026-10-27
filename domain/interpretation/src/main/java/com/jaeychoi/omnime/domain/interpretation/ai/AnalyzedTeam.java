package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;

/**
 * 분석한 일정이 모임 일정일 때 그 모임 쪽 사실. 분석에서 나온 <b>새 일정</b>은 이 모임의 일정 제안이 되고, 설정은 분석한 일정의 것을
 * 그대로 잇는다(2026-10-28 결정: 참여자 그대로·참여자 수정 허용도 같게).
 *
 * @param everyone 분석한 일정이 멤버 모두에게 간 일정인가
 * @param participantIds 멤버 모두가 아니면 참여자(주인 포함)
 * @param participantsCanEdit 분석한 일정의 "참여자도 수정할 수 있어요"
 */
public record AnalyzedTeam(UUID teamId, boolean everyone, List<UUID> participantIds, boolean participantsCanEdit) {
    private static final Set<String> TEAM_TYPES = Set.of("PLAIN", "TODO", "CHALLENGE", "ANNIVERSARY", "ITINERARY");

    public AnalyzedTeam {
        participantIds = participantIds == null ? List.of() : List.copyOf(participantIds);
    }

    /**
     * 새 모임 일정의 설정. 참여자는 지금 고를 수 있는 멤버(나·차단 사이는 빠진 목록)에 있는 사람만 남긴다 — 그사이 나간 사람이나 차단한
     * 사람이 폼에 다시 들어가지 않게. 기념일은 언제나 멤버 모두다(모임 일정 만들기 규칙). 참여 신청은 묻지 않은 것이라 끈다.
     *
     * @param kind 새 일정의 성격. 모르는 값은 보통 일정
     */
    public AskedTeamSettings settingsFor(String kind, List<AskedTeamMembers.Member> members) {
        String type = kind != null && TEAM_TYPES.contains(kind) ? kind : "PLAIN";
        if (everyone || "ANNIVERSARY".equals(type)) {
            return new AskedTeamSettings(type, true, List.of(), List.of(), false, participantsCanEdit);
        }
        Set<UUID> pickable =
                members.stream().map(AskedTeamMembers.Member::userId).collect(java.util.stream.Collectors.toSet());
        List<UUID> kept = participantIds.stream().filter(pickable::contains).toList();
        return new AskedTeamSettings(type, false, kept, List.of(), false, participantsCanEdit);
    }
}
