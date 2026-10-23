package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

/** 모임 일정 목록 조회. 일정 내용(제목 등은 잠가 둔 글)은 여기서 읽지 않고 id만 고른다 — 내용은 일정 저장소가 푼다. */
public interface TeamScheduleQueries {

    /**
     * 이 모임의 일정 중 이 사람에게 보이는 것(숨긴 것 제외)의 id, 갈래의 차례로 {@code limit}개까지. "보인다"는
     * {@link com.jaeychoi.omnime.domain.schedule.team.MyPlace}와 같은 뜻이다 — 주인·멤버·기다리거나 거절·만료된 요청·기다리거나
     * 거절된 신청·신청 받는 일정(기념일 제외)·모임장.
     *
     * @param teamOwner 이 사람이 모임장인가 — 모임장에게는 모두 보인다
     * @param after 이 줄 뒤부터. 비어 있으면 처음부터. 차례의 기준 시각({@code anchor})은 첫 페이지의 것 그대로다
     */
    List<UUID> visibleIn(
            UUID teamId,
            UUID viewer,
            boolean teamOwner,
            TeamScheduleScope scope,
            OffsetDateTime anchor,
            ScheduleCursor after,
            int limit);

    /**
     * 이 모임에서 이 사람이 관심 없음으로 둔 일정(숨긴 것 제외) 중 아직 끝나지 않은 것의 id. 예정·지난 판정은
     * {@link #visibleIn}의 예정 갈래와 같다. 자리(신청 가능인가)는 여기서 가리지 않는다 — 유스케이스가
     * {@link com.jaeychoi.omnime.domain.schedule.team.MyPlace}로 가린다.
     */
    List<UUID> dismissedUpcomingIn(UUID teamId, UUID viewer, OffsetDateTime anchor);

    /**
     * 모임마다 멤버 모두에게 보낸({@code ALL}) 일정(숨긴 것·취소한 것 제외) 중 아직 끝나지 않은 것의 수. 예정·지난 판정은
     * {@link #visibleIn}의 예정 갈래와 같다. 고른 멤버에게만 보낸 일정은 세지 않는다. 모임 수와 상관없이 한 번에 세고, 하나도 없는
     * 모임은 결과에 없다.
     */
    Map<UUID, Integer> openUpcomingCountsIn(Collection<UUID> teamIds, OffsetDateTime anchor);

    /** 이 사람이 답할 것 — 기다리는 참여 요청·다시 묻기(숨긴 일정 제외), 만든 차례. */
    List<TeamScheduleRequest> pendingAnswersOf(UUID userId);

    /**
     * AI 대화의 참여 답이 고를 수 있는 참여 요청 — 아직 시작 전인 것 중 기다리는 것과 불참한 것("역시 갈게", 불참 → 참여는 모임 화면도
     * 받는다). 시작한 일정은 답할 것이 아니다(설계 5, 거두는 까닭). 다시 묻기·참여 신청은 빠진다. 숨긴 일정 제외, 시작이 이른 차례.
     *
     * <p>기본 구현은 기다리는 참여 요청만이다(일정의 때를 모르는 대역).
     */
    default List<TeamScheduleRequest> answerableInvitesOf(UUID userId, OffsetDateTime now) {
        return pendingAnswersOf(userId).stream()
                .filter(request -> request.kind() == TeamRequestKind.INVITE)
                .toList();
    }

    /**
     * 이 모임에 같은 메신저 방에서 온 모임 일정이 {@code from}~{@code to} 사이에 시작하는 것이 있는지. 모임 연동의 해석이 같은 방의
     * 재공지를 중복으로 의심해 올리려고 묻는다. 방은 제공자 안에서 변하지 않는 id로 맞댄다(이름은 바뀐다).
     */
    boolean hasFromRoom(UUID teamId, String platform, String roomId, OffsetDateTime from, OffsetDateTime to);
}
