package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

/**
 * AI 대화에서 고른 모임에 만들 일정의 모임 설정 — 말에서 읽고 서버가 멤버에 맞춘 것. 카드가 그대로 보여 주고 [보내기]가 그대로
 * 보낸다. 받아들일 때 모임 일정 만들기가 지금 규칙(멤버·끝난 모임·끝나는 날)을 다시 본다.
 *
 * @param categoryType 모임 일정 유형(PLAIN·TODO·CHALLENGE·ANNIVERSARY·ITINERARY)
 * @param everyone 모든 멤버에게 — 그러면 {@code memberIds}는 비어 있다
 * @param memberIds 고른 멤버(나 빼고)
 * @param unmatchedNames 멤버에 맞추지 못한 이름. 있으면 카드가 [보내기]를 막는다(설계 QA)
 * @param applyOpen 다른 멤버가 참여 신청을 할 수 있다
 * @param participantsCanEdit 참여자도 고칠 수 있다
 */
public record AskedTeamSettings(
        String categoryType,
        boolean everyone,
        List<UUID> memberIds,
        List<String> unmatchedNames,
        boolean applyOpen,
        boolean participantsCanEdit) {

    public AskedTeamSettings {
        categoryType = categoryType == null ? "PLAIN" : categoryType;
        memberIds = memberIds == null ? List.of() : List.copyOf(memberIds);
        unmatchedNames = unmatchedNames == null ? List.of() : List.copyOf(unmatchedNames);
    }

    /** 말에 아무것도 없을 때 — 보통 일정, 모든 멤버. */
    public static AskedTeamSettings everyoneAs(String categoryType) {
        return new AskedTeamSettings(categoryType, true, List.of(), List.of(), false, false);
    }

    /** [보내기]로 그대로 보낼 수 있는가. 못 맞춘 이름이 있으면 고쳐서 보내야 한다. */
    public boolean sendable() {
        return unmatchedNames.isEmpty();
    }
}
