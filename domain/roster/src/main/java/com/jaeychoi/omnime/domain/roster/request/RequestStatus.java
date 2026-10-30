package com.jaeychoi.omnime.domain.roster.request;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 모임장의 신청 현황(화면 3절, Q7 — 남의 신청은 모임장만 본다).
 *
 * @param members 지금 근무할 멤버마다 신청(보내지 않았으면 빈 신청), 근무할 멤버 차례
 * @param open 지금 신청을 받는 중이고 마감 전이다
 */
public record RequestStatus(Roster roster, boolean open, List<MemberRequest> members) {

    public RequestStatus {
        members = List.copyOf(members);
    }

    public int submittedCount() {
        return (int) members.stream().filter(MemberRequest::submitted).count();
    }
}
