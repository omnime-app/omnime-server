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
 * @param workingMembers 지금 근무할 멤버 줄 — 신청(근무 멤버 번호)을 회원 번호로 옮긴다({@link #accountOf}). 임시 멤버도 든다(모임장이 대신
 *     입력한 신청이 보인다)
 */
public record RequestStatus(
        Roster roster, boolean open, List<MemberRequest> members, List<RosterMember> workingMembers) {

    public RequestStatus {
        members = List.copyOf(members);
        workingMembers = List.copyOf(workingMembers);
    }

    /** 이 신청을 낸 사람(근무 멤버 번호)의 줄. */
    public RosterMember memberOf(MemberRequest request) {
        return workingMembers.stream()
                .filter(member -> member.memberId().equals(request.memberId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("a request status lists only working members"));
    }

    /** 이 신청을 낸 사람의 응답 번호 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호({@link RosterMember#personId}). */
    public UUID accountOf(MemberRequest request) {
        return memberOf(request).personId();
    }

    /** 임시 멤버의 신청인가 — 모임장이 대신 입력한다. 보냈는지 세는 수({@link #submittedCount}·{@link #accountCount})에 들지 않는다. */
    public boolean guest(MemberRequest request) {
        return memberOf(request).guest();
    }

    /** 신청을 보낸 회원 멤버 수. 임시 멤버는 세지 않는다 — "아직" 수가 임시 멤버를 세지 않게(화면 5-3). */
    public int submittedCount() {
        return (int) members.stream()
                .filter(request -> !guest(request))
                .filter(MemberRequest::submitted)
                .count();
    }

    /** 신청을 낼 회원 멤버 수(모임장도 근무하면 포함). 임시 멤버는 세지 않는다. */
    public int accountCount() {
        return (int) workingMembers.stream().filter(member -> !member.guest()).count();
    }
}
