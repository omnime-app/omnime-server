package com.jaeychoi.omnime.domain.schedule.timepoll.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;

/**
 * 시간 투표 저장소 — 투표·고른 날·미리 알림·물어본 사람·칠한 칸({@code team_time_poll*}). 일정 행은 건드리지 않는다.
 *
 * <p><b>잠금은 투표 행 하나다</b>({@link #lock}, {@code SELECT … FOR UPDATE}). 답하기·마감처럼 투표 상태를 바꾸는 일은 부른
 * 트랜잭션 안에서 먼저 잠그고 다시 읽은 값으로 판단한다 — 같은 투표에 마지막 답과 지금 마감이 같이 와도 마감은 한 번만 일어난다.
 */
public interface TimePolls {

    /** 투표와 물어본 사람을 처음 적는다(고른 날·미리 알림 포함). 칸은 {@link #answer}로 적는다. */
    void create(TimePoll poll, List<TimePollMember> members);

    /** 투표. 운영자가 숨긴 모임의 투표는 없는 것으로 읽는다. */
    Optional<TimePoll> find(UUID pollId);

    /** 투표 행을 잠그고 읽는다. 부른 트랜잭션이 끝날 때 풀린다. 숨긴 모임의 투표는 {@link #find}처럼 비어 있다. */
    Optional<TimePoll> lock(UUID pollId);

    /** 물어본 사람 전부, 만든 사람 먼저(그다음은 저장소가 정한 고정된 차례). */
    List<TimePollMember> membersOf(UUID pollId);

    /** 투표마다 물어본 사람. 조회 하나로 읽는다. */
    Map<UUID, List<TimePollMember>> membersOf(Collection<UUID> pollIds);

    /** 사람마다 칠한 칸. 칠한 칸이 없는 사람은 결과에 없다. */
    Map<UUID, Set<TimePollCell>> cellsOf(UUID pollId);

    /**
     * 한 사람의 답을 통째로 갈아 끼운다 — 그 사람의 칸을 지우고 {@code cells}를 넣고 답 상태·답한 때를 적는다. 물어본 사람이어야 한다.
     *
     * @param answer {@link TimePollAnswer#AVAILABLE}이면 칸이 있고, {@link TimePollAnswer#NONE}이면 칸이 없다.
     *     {@link TimePollAnswer#PENDING}이면 답을 거둔다 — 칸이 없고 답한 때를 비운다(바로 보낸 답의 되돌리기)
     */
    void answer(UUID pollId, UUID userId, TimePollAnswer answer, Set<TimePollCell> cells, Instant at);

    /** OPEN 투표를 마감한다. */
    void close(UUID pollId, TimePollCloseReason reason, Instant at);

    /** CLOSED 투표를 정한다 — 만든 일정을 단다. */
    void decide(UUID pollId, UUID scheduleId, Instant at);

    /** OPEN·CLOSED 투표를 그만둔다. 모으는 중이었으면 닫힌 때를 {@code at}으로 적는다(마감 까닭은 비운다). */
    void cancel(UUID pollId, Instant at);

    /**
     * OPEN·CLOSED 투표를 새 투표로 갈음해 닫는다 — 그만둔 것(CANCELED)과 같고 마감 까닭을 {@link TimePollCloseReason#REPLACED}로
     * 적는다. 모으는 중이었으면 닫힌 때를 {@code at}으로 적는다.
     */
    void replace(UUID pollId, Instant at);

    /** OPEN 투표의 마감 시각을 바꾼다. */
    void changeDeadline(UUID pollId, Instant deadlineAt, Instant at);

    /** OPEN 투표에 다시 알린 때를 적는다. */
    void remind(UUID pollId, Instant at);

    /**
     * 이 모임에서 이 사람이 물어본 사람인 투표 — 모으는 중·마감(정하기 전)이거나, {@code endedSince} 뒤에 그만두었거나 닫힌 것(다시 물어
     * 갈음한 {@link TimePollCloseReason#REPLACED}는 빼고 — 새 투표가 그 자리를 맡는다) — 와,
     * 물어본 사람이 아니어도 참여를 신청할 수 있는 투표(고른 멤버·신청 받기·모으는 중). 마감이 이른 차례.
     */
    List<TimePoll> ofTeam(UUID teamId, UUID userId, Instant endedSince);

    /** 물어본 사람을 더한다. 이미 있으면 아무것도 하지 않고 거짓을 준다. */
    boolean addMember(UUID pollId, TimePollMember member);

    /** 물어본 사람을 뺀다 — 그 사람의 칸도 함께 지운다. */
    void removeMember(UUID pollId, UUID userId);

    /** 이 모임의 모으는 중·마감(정하기 전) 투표를 id 차례로 잠그고 읽는다. 부른 트랜잭션이 끝날 때 풀린다. */
    List<TimePoll> lockLiveOfTeam(UUID teamId);

    /**
     * 투표 행을 잠그고 읽되, 남이 잠그고 있으면 기다리지 않고 비어 있다({@code FOR UPDATE SKIP LOCKED}) — 정기 작업이 쓴다. 그 투표는
     * 다음 회차가 다시 본다.
     */
    Optional<TimePoll> lockIfFree(UUID pollId);

    /** 마감 시각이 지난 모으는 중 투표, id 차례로 {@code after} 뒤에서 {@code limit}개. 잠그지 않는다. */
    List<UUID> deadlinePassed(Instant now, UUID after, int limit);

    /**
     * 마감했고 정하지 않은 투표 중 마지막 "확정해 주세요" 알림(없으면 마감한 때)이 {@code before} 이전인 것, id 차례로 {@code after}
     * 뒤에서 {@code limit}개. 잠그지 않는다.
     */
    List<UUID> nudgeDue(Instant before, UUID after, int limit);

    /**
     * 마감했고 정하지 않은 투표 중 첫 후보가 시작한 것({@link TimePoll#firstStart()} ≤ {@code now}), id 차례로 {@code after} 뒤에서
     * {@code limit}개. 잠그지 않는다.
     */
    List<UUID> firstStartPassed(Instant now, UUID after, int limit);

    /** 마감한 투표에 "확정해 주세요"를 알린 때를 적는다. */
    void nudge(UUID pollId, Instant at);

    /** 마감한 투표를 닫는다(EXPIRED). */
    void expire(UUID pollId, Instant at);

    /** 이 사람이 아직 고르지 않은 모으는 중 투표 전부(모든 모임), 마감이 이른 차례. */
    List<TimePoll> pendingFor(UUID userId);
}
