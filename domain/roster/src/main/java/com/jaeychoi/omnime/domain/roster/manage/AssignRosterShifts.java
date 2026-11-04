package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;

import lombok.RequiredArgsConstructor;

/**
 * 직접 배정 — 다듬기에서 칸을 칠한다. 여러 칸을 한 번에 받고, 칸마다 그 사람의 그날을 통째로 바꾼다. 쓰는 곳은 늘 다듬기 revision
 * ({@code published_revision + 1})이고 출처는 {@code MANUAL}이다.
 *
 * <p>칠한 뒤의 경고를 함께 돌려준다 — 화면이 칠할 때마다 다시 검사한다.
 *
 * <p>할 수 없는 포지션에 넣는 칸은 받지 않는다(화면이 고를 수 없게 한다). 조건 어김은 받고 경고로 보인다. "조건 무시하고 추가"는 칸에
 * 표시({@code forced})만 남기고 경고는 그대로 센다 — 경고를 허용됨으로 바꾸는 것은 {@link #waive}뿐이다(칠하기로 허용을 정할 수 없다).
 * 모임을 떠나 "탈퇴한 멤버"로 남은 줄에는 칠할 수 없다.
 *
 * <p><b>"안 돼요"를 낸 날에는 칠할 수 없다</b> — 조건 무시하고 추가({@code forced})여도 400 {@code ROSTER_MEMBER_UNAVAILABLE}
 * (화면 5절 "정말 못 나오는 날이라 모임장이 강제로 넣지 않는다"). 그 칸을 채우는 길은 물어보기 수락뿐이다 — 수락하면 그날의 "안 돼요"가
 * 신청에서 빠진다. 그래서 "안 돼요"인 날에 칸이 있는 상태는 생기지 않는다(경고 종류도 없다).
 *
 * <p><b>지난날은 바꾸지 않는다</b> — 게시된 적이 있는 근무표에서 근무표 시간대의 오늘보다 앞선 날이 든 요청은 통째로 409
 * {@code ROSTER_DAY_PASSED}(사용자 10-30). 오늘은 바꿀 수 있다. 이번만 허용({@link #waive})은 칸을 바꾸지 않아 지난날에도 된다 — 바꿀 수 없는
 * 지난날의 어김을 게시 확인에서 덜어 낼 길이다.
 */
@RequiredArgsConstructor
public class AssignRosterShifts {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster checkRoster;
    private final RosterLimits limits;
    private final Clock clock;

    public RosterCheck replaceDays(UUID userId, UUID rosterId, List<DayChange> changes) {
        if (changes.size() > limits.maxMemberDays()) {
            throw new InvalidRosterException(Reason.TOO_MANY_CHANGES, "too many cells in one request");
        }
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireEditing(snapshot.roster());
                    // 앱은 칸 주인을 응답 번호로 보낸다 — 회원이면 회원 번호, 임시 멤버면 근무 멤버 번호.
                    Map<UUID, RosterMember> members = snapshot.members().stream()
                            .collect(Collectors.toMap(RosterMember::personId, Function.identity()));
                    RosterInputs inputs = new RosterInputs(roster, limits);
                    SubmittedRequests requests = checkRoster.requestsOf(snapshot);
                    Set<MemberDay> days = new HashSet<>();
                    List<RosterAssignment> cells = new ArrayList<>();
                    for (DayChange change : changes) {
                        RosterMember member = members.get(change.userId());
                        if (member == null || member.left()) {
                            throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
                        }
                        inputs.requireInPeriod(change.date());
                        roster.requireNotPast(change.date(), now);
                        UUID memberId = member.memberId();
                        if (!days.add(new MemberDay(memberId, change.date()))) {
                            throw new InvalidRosterException(Reason.DUPLICATE_CELL, "the same day appears twice");
                        }
                        Set<String> shiftIds = new HashSet<>();
                        for (DayChange.ShiftChoice choice : change.shifts()) {
                            inputs.requireShift(choice.shiftId());
                            inputs.requirePosition(choice.positionId());
                            if (!member.canDo(choice.positionId())) {
                                throw new InvalidRosterException(
                                        Reason.POSITION_NOT_ALLOWED, "the member cannot work this position");
                            }
                            if (!shiftIds.add(choice.shiftId())) {
                                throw new InvalidRosterException(Reason.DUPLICATE_CELL, "the same shift appears twice");
                            }
                            if (requests.has(memberId, change.date(), RequestKind.UNAVAILABLE)) {
                                throw new InvalidRosterException(
                                        Reason.MEMBER_UNAVAILABLE, "the member is unavailable that day");
                            }
                            cells.add(RosterAssignment.manual(
                                            memberId, change.date(), choice.shiftId(), choice.positionId())
                                    .withForced(choice.forced()));
                        }
                    }
                    locked.replaceDays(roster.draftRevision(), days, cells, now);
                    return checkRoster.warningsOf(locked.snapshot());
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 허용할 칸 하나 — 앱이 보내는 대로 회원 번호로 가리킨다.
     *
     * @param userId 칸 주인의 회원 번호(임시 멤버면 근무 멤버 번호)
     */
    public record CellRef(UUID userId, LocalDate date, String shiftId) {}

    /** 이번만 허용 — 있는 칸에 허용 표시를 붙이거나 뗀다. 없는 칸(이 근무표의 멤버가 아닌 사람의 칸 포함)은 건너뛴다. */
    public RosterCheck waive(UUID userId, UUID rosterId, List<CellRef> cells, boolean waived) {
        if (cells.size() > limits.maxMemberDays()) {
            throw new InvalidRosterException(Reason.TOO_MANY_CHANGES, "too many cells in one request");
        }
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireEditing(snapshot.roster());
                    List<CellKey> keys = cells.stream()
                            .flatMap(cell -> snapshot
                                    .personOf(cell.userId())
                                    .map(member -> new CellKey(member.memberId(), cell.date(), cell.shiftId()))
                                    .stream())
                            .toList();
                    locked.setWaived(roster.draftRevision(), keys, waived, now);
                    return checkRoster.warningsOf(locked.snapshot());
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** 다듬기, 또는 게시 뒤 편집(게시된 근무표의 다음 revision) — 둘 다 다듬기 revision에 쓴다. */
    private static Roster requireEditing(Roster roster) {
        if (roster.status() != RosterStatus.EDITING && roster.status() != RosterStatus.PUBLISHED) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_EDITING);
        }
        return roster;
    }
}
