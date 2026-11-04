package com.jaeychoi.omnime.domain.roster.request;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 신청 저장소. 쓰기는 근무표 잠금({@code Rosters#locked}) 안에서 부른다 — 마감·상태를 잠근 근무표로 본 뒤에 쓴다.
 *
 * <p><b>지우지 않는다</b>(사용자 데이터 지움 표시 원칙). 신청을 다시 보내면 앞의 날들은 지움 표시가 남고, 물어보기를 수락해 빠지는 "안
 * 돼요"도 지움 표시다. 하고 싶은 말은 사용자가 쓴 글이라 잠가 둔다.
 *
 * <p>신청의 사람은 근무 멤버 번호다(roster_requests·roster_request_days.member_id). "다시 알리기" 기록만 회원 번호다 — 알림은 회원에게 간다.
 */
public interface RosterRequests {

    /** 이 사람(근무 멤버 번호)이 보낸 신청. 보낸 적이 없으면 비어 있다. */
    Optional<MemberRequest> find(UUID rosterId, UUID memberId);

    /** 근무표에 들어온 신청 전부. */
    SubmittedRequests all(UUID rosterId);

    /** 이 사람의 신청을 통째로 바꾼다 — 앞의 날들은 지움 표시. */
    void replace(UUID rosterId, MemberRequest request, Instant now);

    /** 그날의 그 표시를 지움 표시한다. 없으면 아무것도 하지 않는다. */
    void withdrawDay(UUID rosterId, UUID memberId, LocalDate date, RequestKind kind, Instant now);

    /**
     * 그날({@code day}, 근무표 시간대의 날) "다시 알리기"를 받을 사람(회원 번호)으로 적는다 — 이미 그날 받은 사람은 빠진다.
     *
     * @return 이번에 처음 적힌 사람 — 알림을 보낼 사람
     */
    Set<UUID> markReminded(UUID rosterId, LocalDate day, Collection<UUID> userIds, Instant now);
}
