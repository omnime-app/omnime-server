package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.RosterApiSpec;
import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.Shortage;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.SetRosterDayDemand;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 — 만들기, 근무할 멤버·특정 날 인원, 직접 배정, 다듬기 경고·칸 후보·사전 점검. 지금은 모임장만 쓰고 본다(게시 전 근무표는
 * 모임장만 본다). 신청 받기·계산·게시는 다음 단계다.
 */
@RequiredArgsConstructor
@RestController
public class RosterController implements RosterApiSpec {

    private final CreateRoster createRoster;
    private final ViewRosters viewRosters;
    private final EditRosterMembers editRosterMembers;
    private final SetRosterDayDemand setRosterDayDemand;
    private final StartRosterEditing startRosterEditing;
    private final AssignRosterShifts assignRosterShifts;
    private final CheckRoster checkRoster;
    private final DeleteRoster deleteRoster;

    @Override
    @GetMapping("/v1/teams/{teamId}/rosters")
    public List<RosterSummaryResponse> listRosters(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        return viewRosters.list(AuthenticatedUserId.of(accessToken), teamId).stream()
                .map(RosterSummaryResponse::from)
                .toList();
    }

    @Override
    @PostMapping("/v1/teams/{teamId}/rosters")
    public ResponseEntity<RosterResponse> createRoster(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @RequestBody RosterCreateRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        Roster roster = createRoster.create(userId, teamId, request.toInput());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(RosterResponse.from(viewRosters.get(userId, roster.id())));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}")
    public RosterResponse getRoster(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return RosterResponse.from(viewRosters.get(AuthenticatedUserId.of(accessToken), rosterId));
    }

    @Override
    @DeleteMapping("/v1/rosters/{rosterId}")
    public ResponseEntity<Void> deleteRoster(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        deleteRoster.delete(AuthenticatedUserId.of(accessToken), rosterId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/start")
    public RosterResponse startRoster(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        startRosterEditing.start(userId, rosterId);
        return RosterResponse.from(viewRosters.get(userId, rosterId));
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/members/{userId}")
    public RosterMemberBody putRosterMember(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID userId,
            @RequestBody RosterMemberRequest request) {
        RosterMember member = editRosterMembers.put(
                AuthenticatedUserId.of(accessToken),
                rosterId,
                new MemberInput(userId, request.positionIds(), request.weeklyMaxDays()));
        return RosterMemberBody.from(member);
    }

    @Override
    @DeleteMapping("/v1/rosters/{rosterId}/members/{userId}")
    public ResponseEntity<Void> removeRosterMember(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID userId) {
        editRosterMembers.remove(AuthenticatedUserId.of(accessToken), rosterId, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/day-demands/{date}")
    public List<DayDemandBody> replaceRosterDayDemand(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody DayDemandRequest request) {
        List<DayDemand> entries = request.entries() == null
                ? List.of()
                : request.entries().stream()
                        .map(entry -> new DayDemand(date, entry.shiftId(), entry.positionId(), entry.count()))
                        .toList();
        return setRosterDayDemand.replace(AuthenticatedUserId.of(accessToken), rosterId, date, entries).stream()
                .map(DayDemandBody::from)
                .toList();
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/assignments")
    public RosterCheckResponse assignRosterShifts(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody AssignmentsRequest request) {
        List<DayChange> changes = request.days() == null
                ? List.of()
                : request.days().stream().map(AssignmentDayRequest::toChange).toList();
        return RosterCheckResponse.from(
                assignRosterShifts.replaceDays(AuthenticatedUserId.of(accessToken), rosterId, changes));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/assignments/waivers")
    public RosterCheckResponse waiveRosterCells(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody WaiverRequest request) {
        List<CellKey> cells = request.cells() == null
                ? List.of()
                : request.cells().stream()
                        .map(cell -> new CellKey(cell.userId(), cell.date(), cell.shiftId()))
                        .toList();
        return RosterCheckResponse.from(
                assignRosterShifts.waive(AuthenticatedUserId.of(accessToken), rosterId, cells, request.waived()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/warnings")
    public RosterCheckResponse rosterWarnings(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return RosterCheckResponse.from(checkRoster.warnings(AuthenticatedUserId.of(accessToken), rosterId));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/candidates")
    public CellCandidatesResponse rosterCandidates(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String shiftId,
            @RequestParam(required = false) String positionId) {
        return CellCandidatesResponse.from(
                checkRoster.candidates(AuthenticatedUserId.of(accessToken), rosterId, date, shiftId, positionId));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/precheck")
    public RosterPrecheckResponse rosterPrecheck(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return RosterPrecheckResponse.from(checkRoster.precheck(AuthenticatedUserId.of(accessToken), rosterId));
    }

    // ---- 요청 ----

    /**
     * @param mode 직접 배정(DIRECT) / 신청 받기(REQUESTS — 아직 저장만 된다)
     * @param templateId 고른 근무 규칙. 규칙은 복사해 들고 간다
     * @param requestDeadline 신청 마감. 신청 받기에서만
     */
    public record RosterCreateRequest(
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            UUID templateId,
            Instant requestDeadline,
            List<RosterMemberEntry> members,
            List<DayDemandBody> dayDemands) {

        NewRoster toInput() {
            return new NewRoster(
                    title,
                    startDate,
                    endDate,
                    mode == null ? RosterMode.DIRECT : mode,
                    templateId,
                    requestDeadline,
                    members == null
                            ? List.of()
                            : members.stream()
                                    .map(member -> new MemberInput(
                                            member.userId(), member.positionIds(), member.weeklyMaxDays()))
                                    .toList(),
                    dayDemands == null
                            ? List.of()
                            : dayDemands.stream()
                                    .map(entry -> new DayDemand(
                                            entry.date(), entry.shiftId(), entry.positionId(), entry.count()))
                                    .toList());
        }
    }

    /** @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수(0~7). 비면 근무 조건대로 */
    public record RosterMemberEntry(UUID userId, List<String> positionIds, Integer weeklyMaxDays) {}

    /** @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수(0~7). 비면 근무 조건대로 */
    public record RosterMemberRequest(List<String> positionIds, Integer weeklyMaxDays) {}

    public record DayDemandRequest(List<DayDemandEntry> entries) {}

    /** @param count 0~99. 0이면 그날 그 칸은 근무 없음 */
    public record DayDemandEntry(String shiftId, String positionId, int count) {}

    public record AssignmentsRequest(List<AssignmentDayRequest> days) {}

    /** @param shifts 그날의 근무. 비면 그날 쉰다 */
    public record AssignmentDayRequest(UUID userId, LocalDate date, List<AssignmentShiftRequest> shifts) {

        DayChange toChange() {
            return new DayChange(
                    userId,
                    date,
                    shifts == null
                            ? List.of()
                            : shifts.stream()
                                    .map(shift -> new DayChange.ShiftChoice(
                                            shift.shiftId(), shift.positionId(), Boolean.TRUE.equals(shift.waived())))
                                    .toList());
        }
    }

    /** @param waived 조건 무시하고 추가 — 이 칸이 든 어김은 허용됨으로 보인다 */
    public record AssignmentShiftRequest(String shiftId, String positionId, Boolean waived) {}

    public record WaiverRequest(List<CellRequest> cells, boolean waived) {}

    public record CellRequest(UUID userId, LocalDate date, String shiftId) {}

    // ---- 응답 ----

    /** 근무할 멤버. {@code joined}는 만들 때부터(START)인지 다듬기에서 더했는지(ADDED_LATER)다. */
    public record RosterMemberBody(UUID userId, List<String> positionIds, Integer weeklyMaxDays, MemberJoin joined) {

        static RosterMemberBody from(RosterMember member) {
            return new RosterMemberBody(member.userId(), member.positionIds(), member.weeklyMaxDays(), member.joined());
        }
    }

    public record DayDemandBody(LocalDate date, String shiftId, String positionId, int count) {

        static DayDemandBody from(DayDemand demand) {
            return new DayDemandBody(demand.date(), demand.shiftId(), demand.positionId(), demand.count());
        }
    }

    public record AssignmentBody(
            UUID userId, LocalDate date, String shiftId, String positionId, AssignmentOrigin origin, boolean waived) {

        static AssignmentBody from(RosterAssignment cell) {
            return new AssignmentBody(
                    cell.userId(), cell.date(), cell.shiftId(), cell.positionId(), cell.origin(), cell.waived());
        }
    }

    public record RosterSummaryResponse(
            UUID id,
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            RosterStatus status,
            int memberCount,
            Instant updatedAt) {

        static RosterSummaryResponse from(RosterSummary summary) {
            Roster roster = summary.roster();
            return new RosterSummaryResponse(
                    roster.id(),
                    roster.title(),
                    roster.startDate(),
                    roster.endDate(),
                    roster.mode(),
                    roster.status(),
                    summary.memberCount(),
                    roster.updatedAt());
        }
    }

    /**
     * 근무표 전체 — 복사해 든 규칙, 근무할 멤버, 특정 날 인원, 다듬기 revision의 배정.
     *
     * @param draftRevision 다듬기가 쓰는 revision({@code publishedRevision + 1})
     * @param assignments 다듬기 revision의 칸
     */
    public record RosterResponse(
            UUID id,
            UUID teamId,
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            RosterStatus status,
            Instant requestDeadline,
            UUID templateId,
            int publishedRevision,
            int draftRevision,
            RuleBookBody rules,
            List<RosterMemberBody> members,
            List<DayDemandBody> dayDemands,
            List<AssignmentBody> assignments,
            Instant createdAt,
            Instant updatedAt) {

        static RosterResponse from(RosterSnapshot snapshot) {
            Roster roster = snapshot.roster();
            return new RosterResponse(
                    roster.id(),
                    roster.teamId(),
                    roster.title(),
                    roster.startDate(),
                    roster.endDate(),
                    roster.mode(),
                    roster.status(),
                    roster.requestDeadline(),
                    roster.templateId(),
                    roster.publishedRevision(),
                    roster.draftRevision(),
                    RuleBookBody.from(roster.rules()),
                    snapshot.members().stream().map(RosterMemberBody::from).toList(),
                    snapshot.dayDemands().stream().map(DayDemandBody::from).toList(),
                    snapshot.assignments().stream().map(AssignmentBody::from).toList(),
                    roster.createdAt(),
                    roster.updatedAt());
        }
    }

    /**
     * 다듬기 경고. 반드시 지킬 조건만 경고한다.
     *
     * @param openWarnings 허용되지 않은 경고 수 — 게시 확인 창의 "규칙을 어긴 칸이 N개"
     */
    public record RosterCheckResponse(
            List<ShortageBody> shortages, List<ViolationBody> violations, List<TallyBody> tallies, int openWarnings) {

        static RosterCheckResponse from(RosterCheck check) {
            return new RosterCheckResponse(
                    check.shortages().stream().map(ShortageBody::from).toList(),
                    check.violations().stream().map(ViolationBody::from).toList(),
                    check.tallies().stream().map(TallyBody::from).toList(),
                    check.openWarnings());
        }
    }

    public record ShortageBody(LocalDate date, String shiftId, String positionId, int required, int assigned) {

        static ShortageBody from(Shortage shortage) {
            return new ShortageBody(
                    shortage.date(),
                    shortage.shiftId(),
                    shortage.positionId(),
                    shortage.required(),
                    shortage.assigned());
        }
    }

    /**
     * @param limit 조건의 값(일·시간)
     * @param actual 실제 값
     * @param waived 이번만 허용됨
     */
    public record ViolationBody(
            ViolationKind kind,
            List<UUID> userIds,
            List<LocalDate> dates,
            Integer limit,
            Integer actual,
            List<AssignmentBody> cells,
            boolean waived) {

        static ViolationBody from(ConditionViolation violation) {
            return new ViolationBody(
                    violation.kind(),
                    violation.userIds(),
                    violation.dates(),
                    violation.limit(),
                    violation.actual(),
                    violation.cells().stream().map(AssignmentBody::from).toList(),
                    violation.waived());
        }
    }

    /** @param workedMinutes 휴게를 뺀 근무 시간(분) */
    public record TallyBody(
            UUID userId,
            int shifts,
            int days,
            int workedMinutes,
            int weekendShifts,
            int nightShifts,
            int holidayShifts) {

        static TallyBody from(MemberTally tally) {
            return new TallyBody(
                    tally.userId(),
                    tally.shifts(),
                    tally.days(),
                    tally.workedMinutes(),
                    tally.weekendShifts(),
                    tally.nightShifts(),
                    tally.holidayShifts());
        }
    }

    public record CellCandidatesResponse(
            LocalDate date,
            String shiftId,
            String positionId,
            int required,
            int assigned,
            List<CandidateBody> candidates) {

        static CellCandidatesResponse from(CellCandidates found) {
            return new CellCandidatesResponse(
                    found.date(),
                    found.shiftId(),
                    found.positionId(),
                    found.required(),
                    found.assigned(),
                    found.candidates().stream().map(CandidateBody::from).toList());
        }
    }

    /**
     * @param breaks 넣으면 어기는 조건(조건 무시하고 추가)
     * @param swap 맞바꾸기면 옮겨 오는 근무와 빈 칸을 채울 사람
     */
    public record CandidateBody(
            UUID userId, CandidateKind kind, int shifts, List<ViolationKind> breaks, SwapBody swap) {

        static CandidateBody from(Candidate candidate) {
            return new CandidateBody(
                    candidate.userId(),
                    candidate.kind(),
                    candidate.shifts(),
                    candidate.breaks(),
                    candidate.swap() == null
                            ? null
                            : new SwapBody(
                                    candidate.swap().fromShiftId(),
                                    candidate.swap().fromPositionId(),
                                    candidate.swap().fillers()));
        }
    }

    public record SwapBody(String fromShiftId, String fromPositionId, List<UUID> fillers) {}

    /** 사전 점검. {@code shortage}가 참이면 2장 아래 빨간 줄이다. */
    public record RosterPrecheckResponse(
            boolean shortage, List<WeekLoadBody> weeks, List<PositionLoadBody> positions, List<NightLoadBody> nights) {

        static RosterPrecheckResponse from(RosterPrecheck precheck) {
            return new RosterPrecheckResponse(
                    precheck.shortage(),
                    precheck.weeks().stream()
                            .map(week -> new WeekLoadBody(
                                    week.weekStart(),
                                    week.from(),
                                    week.to(),
                                    week.required(),
                                    week.capacity(),
                                    week.shortage()))
                            .toList(),
                    precheck.positions().stream()
                            .map(load -> new PositionLoadBody(
                                    load.positionId(),
                                    load.capableMembers(),
                                    load.peakDate(),
                                    load.peakDemand(),
                                    load.peakCapacity(),
                                    load.worstWeekStart(),
                                    load.weekRequired(),
                                    load.weekCapacity(),
                                    load.shortage()))
                            .toList(),
                    precheck.nights().stream()
                            .map(load -> new NightLoadBody(
                                    load.month(),
                                    load.from(),
                                    load.to(),
                                    load.nightsNeeded(),
                                    load.nightCapableMembers(),
                                    load.perMemberMax(),
                                    load.capacity(),
                                    load.shortage()))
                            .toList());
        }
    }

    public record WeekLoadBody(
            LocalDate weekStart, LocalDate from, LocalDate to, int required, int capacity, boolean shortage) {}

    public record PositionLoadBody(
            String positionId,
            int capableMembers,
            LocalDate peakDate,
            int peakDemand,
            int peakCapacity,
            LocalDate worstWeekStart,
            int weekRequired,
            int weekCapacity,
            boolean shortage) {}

    public record NightLoadBody(
            YearMonth month,
            LocalDate from,
            LocalDate to,
            int nightsNeeded,
            int nightCapableMembers,
            int perMemberMax,
            int capacity,
            boolean shortage) {}
}
