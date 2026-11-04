package com.jaeychoi.omnime.domain.roster.request;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;

/**
 * 모임장의 신청 현황(화면 3절, Q7 — 남의 신청은 모임장만 본다).
 *
 * @param members 지금 근무할 멤버마다 신청(보내지 않았으면 빈 신청), 근무할 멤버 차례
 * @param open 지금 신청을 받는 중이고 마감 전이다
 * @param workingMembers 지금 근무할 멤버 줄 — 신청(근무 멤버 번호)을 회원 번호로 옮긴다({@link #accountOf})
 */
public record RequestStatus(
        Roster roster, boolean open, List<MemberRequest> members, List<RosterMember> workingMembers) {

    public RequestStatus {
        members = List.copyOf(members);
        workingMembers = List.copyOf(workingMembers);
    }

    /** 이 신청을 낸 사람(근무 멤버 번호)의 회원 번호. */
    public UUID accountOf(MemberRequest request) {
        return workingMembers.stream()
                .filter(member -> member.memberId().equals(request.memberId()))
                .map(RosterMember::accountId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("a request status lists only working members"));
    }

    public int submittedCount() {
        return (int) members.stream().filter(MemberRequest::submitted).count();
    }
}
