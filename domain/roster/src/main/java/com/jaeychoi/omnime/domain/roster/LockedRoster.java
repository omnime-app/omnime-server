package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 잠근 근무표 하나. {@link Rosters#locked} 안에서만 쓴다. 쓰기마다 근무표의 {@code updated_at}을 {@code now}로 올린다. 사람은 근무 멤버
 * 번호다({@link RosterMember}).
 */
public interface LockedRoster {

    /** 잠근 뒤 다시 읽은 근무표 전체. */
    RosterSnapshot snapshot();

    /**
     * 근무할 멤버를 넣거나 바꾼다(근무 멤버 번호로 찾는다). 처음 넣는 멤버면 회원 줄(roster_member_accounts)도 함께 넣는다. 빠진 줄이면
     * 되살리고(떠난 때·까닭을 비운다) 처음 든 게시도 비운다(다시 들어온 사람은 새 멤버다).
     */
    void saveMember(RosterMember member, Instant now);

    /**
     * 임시 멤버를 회원 멤버로 바꾼다(임시 멤버 서버 3) — 임시 멤버 줄(roster_member_guests)을 지우고 같은 근무 멤버 번호로 회원 줄
     * (roster_member_accounts)을 넣는다. 칸·신청·짝·포지션·대안은 근무 멤버 번호를 가리켜 그대로다. 부르는 쪽이 임시 멤버인지와 그 회원이 이
     * 근무표에 없는지를 잠근 채 먼저 본다.
     */
    void convertGuest(UUID memberId, UUID accountId, Instant now);

    /** 있는 칸에 "조건 어김"(forced) 표시를 남긴다. 없는 칸은 건너뛴다. @return 바꾼 칸 수 */
    int markForced(int revision, Collection<CellKey> cells, Instant now);

    /**
     * 게시본(지금 게시 번호)의 칸에 근무 일정을 잇는다 — 게시 번호는 그대로다. 회원으로 전환한 멤버의 앞으로 칸처럼 일정 없이 게시된 칸에만 쓴다.
     * 빠진 칸(retired)이나 없는 칸은 건너뛴다.
     */
    void linkSchedules(Map<CellKey, UUID> scheduleIds, Instant now);

    /** 근무할 멤버의 줄을 지우고 그 사람의 다듬기 칸을 지운다 — 게시 전의 근무표에서만(게시된 근무표는 {@link #markLeft}로 지난날을 남긴다). */
    void removeMember(UUID memberId, int draftRevision, Instant now);

    /**
     * 근무표의 짝을 통째로 바꾼다 — 사람은 이 근무표의 근무 멤버 번호다({@link com.jaeychoi.omnime.domain.roster.rules.Pair}). 차례는 목록
     * 차례 그대로다. 부르는 쪽이 규칙 검사({@link com.jaeychoi.omnime.domain.roster.rules.RuleBook#withPairs})를 지난 목록을 넘긴다.
     */
    void replacePairs(List<com.jaeychoi.omnime.domain.roster.rules.Pair> pairs, Instant now);

    /** 그날의 특정 날 인원을 통째로 바꾼다. 비면 그날은 근무 규칙 그대로다. */
    void replaceDayDemand(LocalDate date, List<DayDemand> entries, Instant now);

    /** {@code days}의 칸을 통째로 지우고 {@code cells}를 넣는다. {@code cells}는 모두 {@code days} 안에 있다. */
    void replaceDays(int revision, Collection<MemberDay> days, List<RosterAssignment> cells, Instant now);

    /** 있는 칸의 허용 표시를 바꾼다. 없는 칸은 건너뛴다. @return 바꾼 칸 수 */
    int setWaived(int revision, Collection<CellKey> cells, boolean waived, Instant now);

    void updateStatus(RosterStatus status, Instant now);

    /** 게시본({@code revision} = 지금 게시 번호)의 칸과 이어진 근무 일정. 다음 게시와 견준다. 빠진 칸(retired)은 들지 않는다. */
    List<LinkedCell> linkedCells(int revision);

    /**
     * 게시본에서 빠졌지만 일정이 남은 칸(retired)의 일정, 칸 열쇠마다 가장 늦게 빠진 것. 같은 사람·날·근무가 다시 게시되면 새로 만들지 않고 이 일정을
     * 다시 잇는다({@link #publish}가 그 칸 줄을 되살린다).
     */
    Map<CellKey, UUID> retiredSchedules();

    /**
     * 다듬기({@code revision} = 지금 게시 번호 + 1)를 게시한다 — 게시본을 다듬기와 같게 맞추고 칸에 근무 일정을 잇는다({@code scheduleIds}에
     * 없는 칸은 비운다). 게시 번호·상태(PUBLISHED)·시간대(처음 한 번만)를 적는다. 다듬기는 그대로 다음 다듬기가 된다. 고르지 않은 대안은 지운다(S6 —
     * 계산 중간물). 대안을 잃은 계산은 다시 쓰지 않는다({@link com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns#reusable}에 나오지
     * 않는다).
     *
     * <p><b>게시본 맞추기</b>: 그대로인 칸(사람 × 날 × 근무가 같고 이을 일정이 같다)은 줄을 고친다(칸 id·일정 유지). 이을 일정이 달라진 칸은
     * 옛 줄을 빠진 칸(retired)으로 남기고 새 줄을 넣는다 — 옛 일정은 계속 옛 칸을 가리킨다(지난날의 바뀐 칸). 게시본에서 빠진 칸은 일정을
     * 이었으면 빠진 칸으로 남기고(일정은 부르는 쪽이 지우거나 남긴다 — 떠난 멤버의 이미 시작한 근무) 아니면 지운다. 일정은 끝까지 칸 하나가
     * 가리킨다.
     */
    void publish(
            int revision, ZoneId timezone, Map<CellKey, UUID> scheduleIds, List<Integer> appliedReminders, Instant now);

    /**
     * 게시본에 바꿈만 얹어 게시 번호를 올린다(근무 바꾸기의 반영, 근무 바꾸기 서버 설계 4절). {@code revision}(지금 게시 번호 + 1)이 새 게시
     * 번호다. 게시본을 {@code cells}로 맞춘다 — 일정({@code scheduleIds})·바뀐 칸 표시({@code swapIds})와 함께, 맞추는 규칙은 {@link #publish}와
     * 같다. 다듬기는 {@code draftDays}의 칸만 {@code draftCells}로 바꾼다 — 비면 다듬기는 그대로다. 상태·시간대·미리 알림·처음 든 게시·대안은
     * 건드리지 않는다.
     */
    void republish(
            int revision,
            List<RosterAssignment> cells,
            Map<CellKey, UUID> scheduleIds,
            Map<CellKey, UUID> swapIds,
            Collection<MemberDay> draftDays,
            List<RosterAssignment> draftCells,
            Instant now);

    /** 이름·장소·메모·미리 알림을 바꾼다. */
    void updateTitleAndDetails(String title, RosterDetails details, Instant now);

    /**
     * 모임을 떠난 사람이나 게시된 근무표에서 뺀 사람의 줄을 빠진 표시와 함께 남긴다 — 떠난 때와 까닭을 적고 다듬기 revision에서 {@code from}
     * 이후(그날 포함)의 칸을 지운다. 그 앞의 칸은 남는다.
     *
     * @return 지운 칸 수
     */
    int markLeft(UUID memberId, int draftRevision, LocalDate from, LeftReason reason, Instant now);

    /**
     * 모임장이 뺀 줄(REMOVED)의 사람이 모임을 떠났다 — 까닭만 TEAM_LEFT로 바꾼다. 떠난 때·칸은 그대로다(떠난 때를 옮기면 게시된 표에 남은 그 뒤
     * 칸이 다시 보인다).
     */
    void markRemovedRowTeamLeft(UUID memberId);

    /**
     * 아직 게시에 든 적 없는 근무할 멤버에게 처음 든 revision을 적는다. @return 이번에 처음 든 멤버의 근무 멤버 번호 — "근무표가
     * 올라왔어요"를 받을 사람(알림은 회원 번호로 옮겨 보낸다)
     */
    Set<UUID> markMembersPublished(int revision);

    /** 신청 마감을 바꾸고 마감 하루 전 알림 표시를 비운다 — 새 마감에는 "내일 마감돼요"가 다시 간다. */
    void updateRequestDeadline(Instant deadline, Instant now);

    /**
     * 마감 하루 전 알림을 보냈다고 적는다. 이미 적혀 있으면 아무것도 하지 않는다 — 같은 알림을 두 번 보내지 않게 하는 상태다.
     *
     * @return 이번에 처음 적었으면 참
     */
    boolean markRequestsDueNotified(Instant now);

    /** 지움 표시. 그 뒤로 근무표는 어디에서도 보이지 않는다. */
    void softDelete(Instant now);
}
