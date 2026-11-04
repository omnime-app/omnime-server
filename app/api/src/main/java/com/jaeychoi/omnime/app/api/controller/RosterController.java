package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jaeychoi.omnime.app.api.controller.spec.RosterApiSpec;
import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.Shortage;
import com.jaeychoi.omnime.domain.roster.check.UnmetRequest;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.GuestInput;
import com.jaeychoi.omnime.domain.roster.manage.GuestPairInput;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate.PublishedView;
import com.jaeychoi.omnime.domain.roster.manage.SetRosterDayDemand;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.PublishedRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.swap.PublishedSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.MyRosterSummary;
import com.jaeychoi.omnime.domain.roster.view.NextShift;
import com.jaeychoi.omnime.domain.roster.view.PublishedDay;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;
import com.jaeychoi.omnime.domain.roster.view.RosterCardState;
import com.jaeychoi.omnime.domain.roster.view.RosterCards;
import com.jaeychoi.omnime.domain.roster.view.TodayShifts;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 — 만들기, 근무할 멤버·특정 날 인원, 직접 배정, 다듬기 경고·칸 후보·사전 점검, 게시와 게시된 근무표 보기. 게시 전 근무표는 모임장만
 * 쓰고 보고, 게시된 근무표는 모임장과 그 근무표의 근무할 멤버만 본다. 신청 받기는 {@link RosterRequestController}, 계산은
 * {@link RosterSolveController}다.
 *
 * <p><b>사람 줄의 이름(2026-10-30).</b> 근무할 멤버가 보는 줄에서는 차단 관계인 사람(어느 쪽이든)의 이름·사진이 빠진다 — 모임 일정의
 * 사람 줄과 같은 {@link PeopleLens}다. 칸·근무·사람 수는 그대로다. <b>모임장은 모임장으로 보는 모든 화면에서 이름을 본다</b> — 차단
 * 관계여도 근무를 짜야 한다. 차단만으로는 모임·근무표에서 빠지지 않는다.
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
    private final PublishRoster publishRoster;
    private final ViewPublishedRoster viewPublishedRoster;
    private final ListRosterCards listRosterCards;
    private final TeamLookups lookups;
    private final BlockLenses lenses;
    private final UpdateRoster updateRoster;
    private final ViewRosterSwaps viewRosterSwaps;
    private final EditRosterCells editRosterCells;
    private final ConvertRosterGuest convertRosterGuest;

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
        return ResponseEntity.status(HttpStatus.CREATED).body(ownerView(viewRosters.get(userId, roster.id())));
    }

    @Override
    @PatchMapping("/v1/rosters/{rosterId}")
    public RosterResponse updateRoster(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody RosterUpdateRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        updateRoster.update(
                userId,
                rosterId,
                new UpdateRoster.Changes(
                        request.title(),
                        request.location(),
                        request.notes(),
                        request.reminderMinutesBefore(),
                        request.requestDeadline()));
        return ownerView(viewRosters.get(userId, rosterId));
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/roster-people")
    public List<RosterPersonBody> listRosterPeople(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RosterTeam team = viewRosters.people(userId, teamId);
        List<UUID> ids = List.copyOf(team.memberIds());
        Map<UUID, String> names = lookups.namesOf(ids);
        Map<UUID, String> photos = lookups.photosOf(ids);
        PeopleLens mine = lenses.of(userId);
        return ids.stream()
                .sorted(java.util.Comparator.comparing((UUID id) -> !id.equals(team.ownerId()))
                        .thenComparing(id -> String.valueOf(names.get(id)))
                        .thenComparing(UUID::toString))
                .map(id -> new RosterPersonBody(id, names.get(id), PeoplePhotos.urlOf(photos, id), mine.blocked(id)))
                .toList();
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}")
    public RosterResponse getRoster(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return ownerView(viewRosters.get(AuthenticatedUserId.of(accessToken), rosterId));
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
        return ownerView(viewRosters.get(userId, rosterId));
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
        return RosterMemberBody.from(member, people(List.of(member.accountId()), PeopleLens.NONE));
    }

    @Override
    @DeleteMapping("/v1/rosters/{rosterId}/members/{userId}")
    public ResponseEntity<Void> removeRosterMember(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID userId) {
        editRosterMembers.remove(AuthenticatedUserId.of(accessToken), rosterId, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/guests")
    public ResponseEntity<RosterMemberBody> addRosterGuest(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody GuestEntry request) {
        RosterMember guest =
                editRosterMembers.addGuest(AuthenticatedUserId.of(accessToken), rosterId, request.toInput());
        return ResponseEntity.status(HttpStatus.CREATED).body(RosterMemberBody.from(guest, guestPeople()));
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/guests/{memberId}")
    public RosterMemberBody editRosterGuest(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID memberId,
            @RequestBody GuestEntry request) {
        RosterMember guest =
                editRosterMembers.editGuest(AuthenticatedUserId.of(accessToken), rosterId, memberId, request.toInput());
        return RosterMemberBody.from(guest, guestPeople());
    }

    @Override
    @DeleteMapping("/v1/rosters/{rosterId}/guests/{memberId}")
    public ResponseEntity<Void> removeRosterGuest(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID memberId) {
        editRosterMembers.removeGuest(AuthenticatedUserId.of(accessToken), rosterId, memberId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/members/{memberId}/conversion")
    public ConversionPreviewResponse previewRosterGuestConversion(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID memberId,
            @RequestParam UUID targetUserId) {
        return ConversionPreviewResponse.from(
                convertRosterGuest.preview(AuthenticatedUserId.of(accessToken), rosterId, memberId, targetUserId));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/members/{memberId}/convert")
    public RosterResponse convertRosterGuest(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID memberId,
            @RequestBody GuestConversionRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        convertRosterGuest.convert(userId, rosterId, memberId, request.targetUserId(), request.seenViolations());
        return ownerView(viewRosters.get(userId, rosterId));
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/guest-pairs")
    public RosterResponse replaceRosterGuestPairs(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody GuestPairsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        editRosterMembers.replaceGuestPairs(
                userId,
                rosterId,
                request.pairs() == null
                        ? List.of()
                        : request.pairs().stream().map(GuestPairEntry::toInput).toList());
        return ownerView(viewRosters.get(userId, rosterId));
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
    @PostMapping("/v1/rosters/{rosterId}/published-cells")
    public PublishedCellsResponse editPublishedCells(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody PublishedCellsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        // 앱은 칸 주인을 회원 번호로 보낸다 — 근무 멤버 번호로 옮긴다(근무표의 멤버가 아니면 어느 칸과도 맞지 않아 지금처럼 막힌다).
        MemberAccounts accounts = viewRosters.get(userId, rosterId).accounts();
        EditRosterCells.Applied applied = editRosterCells.applyPublished(
                userId,
                rosterId,
                new CellChange(
                        PublishedCellsRequest.cells(request.removed(), accounts),
                        PublishedCellsRequest.cells(request.added(), accounts)),
                Boolean.TRUE.equals(request.forced()));
        Roster roster = viewRosters.get(userId, rosterId).roster();
        return new PublishedCellsResponse(
                applied.published(),
                applied.draftKept(),
                roster.publishedRevision(),
                RosterCheckResponse.from(checkRoster.warnings(userId, rosterId)));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/assignments/waivers")
    public RosterCheckResponse waiveRosterCells(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody WaiverRequest request) {
        List<AssignRosterShifts.CellRef> cells = request.cells() == null
                ? List.of()
                : request.cells().stream()
                        .map(cell -> new AssignRosterShifts.CellRef(cell.userId(), cell.date(), cell.shiftId()))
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

    @Override
    @PostMapping("/v1/rosters/{rosterId}/publish")
    public RosterPublishResponse publishRoster(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody(required = false) RosterPublishRequest request) {
        RosterPublishRequest body = request == null ? new RosterPublishRequest(null, null) : request;
        return RosterPublishResponse.from(publishRoster.publish(
                AuthenticatedUserId.of(accessToken), rosterId, body.timezone(), body.confirmedOpenWarnings()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/published")
    public PublishedRosterResponse getPublishedRoster(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        PublishedView view = viewPublishedRoster.table(userId, rosterId);
        RosterSnapshot published = view.snapshot();
        return PublishedRosterResponse.from(
                published,
                people(published.accounts(), lensOf(userId, view.owner())),
                userId,
                view.owner(),
                viewRosterSwaps.onPublished(userId, view));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/day")
    public TodayShiftsResponse getRosterDay(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        PublishedDay day = viewPublishedRoster.day(userId, rosterId, date);
        return TodayShiftsResponse.from(
                day.today(), people(TodayShiftsResponse.accountsOf(day.today()), lensOf(userId, day.owner())));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/me")
    public MyRosterSummaryResponse getMyRosterSummary(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return MyRosterSummaryResponse.from(viewPublishedRoster.mine(AuthenticatedUserId.of(accessToken), rosterId));
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/roster-cards")
    public RosterCardsResponse listRosterCards(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RosterCards cards = listRosterCards.of(userId, teamId);
        MemberAccounts shown = MemberAccounts.NONE;
        for (RosterCard card : cards.cards()) {
            shown = shown.and(TodayShiftsResponse.accountsOf(card.today()));
        }
        return RosterCardsResponse.from(cards, people(shown, lensOf(userId, cards.owner())));
    }

    /** 게시 전 근무표 전부는 모임장만 본다 — 이름을 가리지 않는다. */
    private RosterResponse ownerView(RosterSnapshot snapshot) {
        return RosterResponse.from(snapshot, people(snapshot.accounts(), PeopleLens.NONE));
    }

    /** 임시 멤버 한 사람의 응답 — 이름은 근무표에 있어 따로 묻지 않는다(모임장만 본다). */
    private static RosterPeople guestPeople() {
        return new RosterPeople(Map.of(), Map.of(), PeopleLens.NONE, MemberAccounts.NONE);
    }

    /** 모임장은 차단 관계여도 이름을 본다. 근무할 멤버에게는 차단 관계인 사람의 이름·사진이 빠진다. */
    private PeopleLens lensOf(UUID viewer, boolean owner) {
        return owner ? PeopleLens.NONE : lenses.of(viewer);
    }

    private RosterPeople people(Collection<UUID> userIds, PeopleLens lens) {
        return new RosterPeople(lookups.namesOf(userIds), lookups.photosOf(userIds), lens, MemberAccounts.NONE);
    }

    /** 근무표 칸의 사람들 — 근무 멤버 번호를 회원 번호로 옮겨 이름·사진을 묻는다. 임시 멤버는 이름만 근무표에 있다. */
    private RosterPeople people(MemberAccounts accounts, PeopleLens lens) {
        return RosterPeople.of(lookups, accounts, lens);
    }

    /**
     * 응답에 싣는 사람들의 이름·사진과 보는 사람의 가림. 이름·사진·가림은 회원 번호로 묻는다.
     *
     * @param accounts 칸의 사람(근무 멤버 번호)을 응답의 {@code userId}(회원 번호)로 옮기는 짝
     */
    record RosterPeople(Map<UUID, String> names, Map<UUID, String> photos, PeopleLens lens, MemberAccounts accounts) {

        /** 근무표의 사람들 — 회원 멤버의 이름·사진은 회원 번호로 묻고, 임시 멤버는 근무표의 이름을 쓴다. */
        static RosterPeople of(TeamLookups lookups, MemberAccounts accounts, PeopleLens lens) {
            List<UUID> userIds = List.copyOf(
                    new java.util.LinkedHashSet<>(accounts.accountOf().values()));
            return new RosterPeople(lookups.namesOf(userIds), lookups.photosOf(userIds), lens, accounts);
        }

        /** 칸 주인(근무 멤버 번호)의 응답 번호 — 회원이면 회원 번호, 임시 멤버면 근무 멤버 번호. */
        UUID userOf(UUID memberId) {
            return accounts.userIdOf(memberId);
        }

        /** 응답 번호가 임시 멤버인가. */
        boolean guest(UUID userId) {
            return accounts.isGuest(userId);
        }

        /** 이름 — 임시 멤버는 근무표의 이름이 그대로 보인다(차단할 계정이 없다, 설계 5절). */
        String name(UUID userId) {
            Optional<String> guest = accounts.guestName(userId);
            return guest.isPresent() ? guest.get() : lens.name(userId, names.get(userId));
        }

        /** 사진 — 임시 멤버는 없다. */
        String photo(UUID userId) {
            return guest(userId) ? null : lens.photo(userId, PeoplePhotos.urlOf(photos, userId));
        }

        boolean blocked(UUID userId) {
            return !guest(userId) && lens.blocked(userId);
        }
    }

    // ---- 요청 ----

    /**
     * @param timezone 처음 게시할 때의 시간대(IANA, 예: Asia/Seoul). 그 뒤로는 보지 않는다
     * @param confirmedOpenWarnings 게시 확인 창이 보여 준 "규칙을 어긴 칸" 수. 허용되지 않은 경고가 있으면 반드시 — 서버가 다시 센 수와 같아야
     *     한다
     */
    public record RosterPublishRequest(String timezone, Integer confirmedOpenWarnings) {}

    /**
     * @param mode 직접 배정(DIRECT) / 신청 받기(REQUESTS)
     * @param templateId 고른 근무 규칙. 규칙은 복사해 들고 간다
     * @param requestDeadline 신청 마감. 신청 받기에서만, 반드시 — 지금보다 뒤, 근무표 첫날 0시(근무표 시간대)보다 앞
     * @param timezone 근무표의 시간대(IANA, 예: Asia/Seoul). 신청 받기에서는 반드시. 정하면 바꾸지 않는다 — 게시도 이것을 쓴다
     * @param guests 임시 멤버 — 근무표 상한(근무할 멤버 수)에 함께 들고 모임 멤버 한도에는 들지 않는다
     * @param guestPairs 임시 멤버가 든 근무 짝 — 사람은 {@code userId}(회원) 또는 {@code guestName}(같은 요청의 임시 멤버)
     */
    public record RosterCreateRequest(
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterMode mode,
            UUID templateId,
            Instant requestDeadline,
            List<RosterMemberEntry> members,
            List<DayDemandBody> dayDemands,
            String location,
            String notes,
            List<Integer> reminderMinutesBefore,
            String timezone,
            List<GuestEntry> guests,
            List<GuestPairEntry> guestPairs) {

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
                                    .toList(),
                    location,
                    notes,
                    reminderMinutesBefore,
                    timezone,
                    guests == null
                            ? List.of()
                            : guests.stream().map(GuestEntry::toInput).toList(),
                    guestPairs == null
                            ? List.of()
                            : guestPairs.stream().map(GuestPairEntry::toInput).toList());
        }
    }

    /**
     * 임시 멤버 한 사람 — 가입하지 않은 사람을 이 근무표에만 이름으로 넣는다(임시 멤버 서버 2).
     *
     * @param name 근무표에 보일 이름(앞뒤 빈칸을 뗀 1~20자, 이 근무표의 임시 멤버끼리 겹치지 않는다)
     * @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수(0~7). 비면 근무 조건대로
     */
    public record GuestEntry(String name, List<String> positionIds, Integer weeklyMaxDays) {

        GuestInput toInput() {
            return new GuestInput(name, positionIds, weeklyMaxDays);
        }
    }

    /**
     * 임시 멤버가 든 근무 짝 — 이 근무표에만 저장된다. 두 사람 중 하나 이상이 임시 멤버여야 한다(회원끼리 짝은 근무 규칙에서 정한다).
     *
     * @param first 함께 근무면 이 사람이 근무하는 날 {@code second}도 같은 근무에 넣는다
     * @param hard 비면 반드시
     */
    public record GuestPairEntry(
            PairKind kind, PairPersonEntry first, PairPersonEntry second, LocalDate from, LocalDate to, Boolean hard) {

        GuestPairInput toInput() {
            return new GuestPairInput(
                    kind,
                    first == null ? null : first.toInput(),
                    second == null ? null : second.toInput(),
                    from,
                    to,
                    hard);
        }
    }

    /**
     * 짝의 한 사람 — 셋 중 정확히 하나.
     *
     * @param userId 회원 멤버의 회원 번호
     * @param memberId 이 근무표의 근무 멤버 번호(만든 뒤 {@code PUT /guest-pairs}에서)
     * @param guestName 같은 요청으로 만드는 임시 멤버의 이름(근무표를 만들 때만)
     */
    public record PairPersonEntry(UUID userId, UUID memberId, String guestName) {

        GuestPairInput.Person toInput() {
            return new GuestPairInput.Person(userId, memberId, guestName);
        }
    }

    /** 임시 멤버가 든 짝 전부 — 보낸 것으로 통째로 바뀐다. 비면 임시 멤버가 든 짝이 모두 사라진다. */
    public record GuestPairsRequest(List<GuestPairEntry> pairs) {}

    /**
     * @param targetUserId 전환받을 모임 멤버(이 근무표에 없는 사람)
     * @param seenViolations 확인 창이 보여 준 새로 생기는 조건 위반 수(전환해 보기의 violations 수). 비면 0
     */
    public record GuestConversionRequest(UUID targetUserId, Integer seenViolations) {}

    /**
     * 근무표 고치기 — 비운 칸은 그대로 둔다. 장소·메모를 지우려면 빈 글을, 미리 알림을 모두 끄려면 빈 목록을 보낸다. 이미 만든 근무 일정에는 다음
     * 게시가 앞으로 근무에 옮긴다.
     *
     * @param location 100자까지
     * @param notes 일정 메모와 같은 한도(모임장의 요금제)
     * @param reminderMinutesBefore 일정 미리 알림과 같은 범위(분, 음수는 시작 뒤)
     * @param requestDeadline 신청 마감 — 신청 받기 근무표가 만드는 중이거나 받는 중(마감 전)일 때만. 만들 때와 같은 검사
     */
    public record RosterUpdateRequest(
            String title,
            String location,
            String notes,
            List<Integer> reminderMinutesBefore,
            Instant requestDeadline) {}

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

        /** {@code userId}(회원 번호)는 그대로 넘긴다 — 근무 멤버 번호로는 {@link AssignRosterShifts}가 근무표를 잠근 뒤 옮긴다. */
        DayChange toChange() {
            return new DayChange(
                    userId,
                    date,
                    shifts == null
                            ? List.of()
                            : shifts.stream()
                                    .map(shift -> new DayChange.ShiftChoice(
                                            shift.shiftId(), shift.positionId(), Boolean.TRUE.equals(shift.forced())))
                                    .toList());
        }
    }

    /**
     * 칠하는 칸 하나. 이번만 허용(waived)은 칠하기로 정할 수 없다 — {@code POST /assignments/waivers}만 정한다(보내도 버린다).
     *
     * @param forced 조건 무시하고 추가 — 칸에 "조건 어김" 표시만 남고 그 어김은 경고·게시 확인 수에 그대로 든다
     */
    public record AssignmentShiftRequest(String shiftId, String positionId, Boolean forced) {}

    public record WaiverRequest(List<CellRequest> cells, boolean waived) {}

    /**
     * 게시본의 칸 바꾸기 — 칸 바꾸기 카드의 [수정하기]로 연 다듬기에서 [저장]. 카드의 {@code edit.pendingCells}와 같은 모양이다.
     *
     * @param removed 빼는 칸 — 지금 게시본에 있어야 한다(없으면 409 ROSTER_CELLS_CHANGED)
     * @param added 넣는 칸
     * @param forced 조건 무시하고 변경 — 어기는 칸에 "조건 어김" 표시가 남는다. 비면 거짓
     */
    public record PublishedCellsRequest(List<CellBody> removed, List<CellBody> added, Boolean forced) {

        static List<RosterAssignment> cells(List<CellBody> cells, MemberAccounts accounts) {
            return cells == null
                    ? List.of()
                    : cells.stream()
                            .map(cell -> RosterAssignment.manual(
                                    accounts.memberIdOrUnmatched(cell.userId()),
                                    cell.date(),
                                    cell.shiftId(),
                                    cell.positionId()))
                            .toList();
        }
    }

    /** 칸 하나 — 사람 × 날 × 근무 × 포지션(포지션 없는 근무 규칙이면 비운다). */
    public record CellBody(UUID userId, LocalDate date, String shiftId, String positionId) {}

    public record CellRequest(UUID userId, LocalDate date, String shiftId) {}

    // ---- 응답 ----

    /**
     * 근무할 멤버. {@code joined}는 만들 때부터(START)인지 다듬기에서 더했는지(ADDED_LATER)다.
     *
     * @param name 닉네임. 익명화된 사람이거나, 근무할 멤버가 볼 때 차단 관계인 사람이면 없다. 모임장에게는 늘 있다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴했거나, 근무할 멤버가 볼 때 차단 관계인 사람이면 없다
     * @param blocked 내가 차단한 사람이다 — 칸과 사람 수는 그대로이고 이름·사진만 없다. 나를 차단한 사람은 거짓이고 이름·사진만 없다(탈퇴한
     *     사람과 같다). 모임장에게는 늘 거짓이다
     * @param left 빠진 줄이다 — 지난 칸만 남는다. {@code removed}가 거짓이면 모임을 떠난 사람이라 이름·사진·blocked가 없다("탈퇴한 멤버")
     * @param removed 게시된 근무표에서 모임장이 뺀 줄이다({@code left}일 때만 참) — 모임에는 그대로라 이름·사진·blocked는 빠지지 않은 줄과 같은
     *     규칙(보는 사람의 차단 가림)으로 싣는다. 앱은 "근무표에서 빠짐"을 단다
     * @param positionIds 할 수 있는 포지션. 게시된 표에서 모임장이 아닌 사람에게는 자기 줄에만 있고 남의 줄은 없다({@code null})
     * @param weeklyMaxDays 이 사람만의 한 주 최대 근무 일수. 게시된 표에서 모임장이 아닌 사람에게는 자기 줄에만 있고 남의 줄은 없다({@code null})
     * @param userId 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호({@code memberId}와 같다)
     * @param memberId 근무 멤버 번호 — 이 근무표 안에서만 뜻이 있다. 임시 멤버 고치기·빼기·대신 입력이 이 번호를 쓴다
     * @param guest 임시 멤버다 — 이름은 모임장이 정한 이름이고 사진·차단이 없다. 캘린더 일정·알림·근무 바꾸기가 없다
     */
    public record RosterMemberBody(
            UUID userId,
            String name,
            String photoUrl,
            boolean blocked,
            List<String> positionIds,
            Integer weeklyMaxDays,
            MemberJoin joined,
            boolean left,
            boolean removed,
            UUID memberId,
            boolean guest) {

        /** 모임장이 보는 줄 — 모두 싣는다. */
        static RosterMemberBody from(RosterMember member, RosterPeople people) {
            return from(member, people, true);
        }

        /**
         * @param showsLimits 할 수 있는 포지션과 이 사람만의 주 최대 근무 일수를 싣는가 — 근무표 모임의 모임장이 보거나 자기 줄일 때만 참이다. 남의 개인
         *     조건은 근무를 짜는 모임장의 일이라 다른 멤버에게 보이지 않는다(칸의 근무·포지션은 그대로 보인다)
         */
        static RosterMemberBody from(RosterMember member, RosterPeople people, boolean showsLimits) {
            UUID userId = member.personId();
            boolean nameless = member.left() && !member.removed();
            String name = member.guest() ? member.guestName() : nameless ? null : people.name(userId);
            return new RosterMemberBody(
                    userId,
                    name,
                    member.guest() || nameless ? null : people.photo(userId),
                    !member.guest() && !nameless && people.blocked(userId),
                    showsLimits ? member.positionIds() : null,
                    showsLimits ? member.weeklyMaxDays() : null,
                    member.joined(),
                    member.left(),
                    member.removed(),
                    member.memberId(),
                    member.guest());
        }
    }

    /**
     * 근무표에 넣을 수 있는 모임 멤버 한 사람(모임장만 본다). 모임장은 근무를 짜야 해서 차단 관계여도 이름·사진을 본다.
     *
     * @param blocked 모임장이 차단한 사람이다 — 그래도 근무표에 넣을 수 있다
     */
    public record RosterPersonBody(UUID userId, String name, String photoUrl, boolean blocked) {}

    public record DayDemandBody(LocalDate date, String shiftId, String positionId, int count) {

        static DayDemandBody from(DayDemand demand) {
            return new DayDemandBody(demand.date(), demand.shiftId(), demand.positionId(), demand.count());
        }
    }

    /**
     * @param waived 이번만 허용 — 이 칸이 든 어김은 허용됨이고 게시 확인 수에서 빠진다
     * @param forced 조건 무시하고 추가 — "조건 어김" 표시. 어김은 그대로 경고에 든다
     * @param userId 칸 주인 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 칸 주인의 근무 멤버 번호
     * @param guest 임시 멤버의 칸이다 — 캘린더 일정이 없다
     */
    public record AssignmentBody(
            UUID userId,
            LocalDate date,
            String shiftId,
            String positionId,
            AssignmentOrigin origin,
            boolean waived,
            boolean forced,
            UUID memberId,
            boolean guest) {

        /** @param accounts 칸 주인(근무 멤버 번호)을 회원 번호로 옮기는 짝 */
        static AssignmentBody from(RosterAssignment cell, MemberAccounts accounts) {
            UUID userId = accounts.userIdOf(cell.memberId());
            return new AssignmentBody(
                    userId,
                    cell.date(),
                    cell.shiftId(),
                    cell.positionId(),
                    cell.origin(),
                    cell.waived(),
                    cell.forced(),
                    cell.memberId(),
                    accounts.isGuest(userId));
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
            Instant updatedAt,
            String timezone,
            String location,
            String notes,
            List<Integer> reminderMinutesBefore) {

        static RosterResponse from(RosterSnapshot snapshot, RosterPeople people) {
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
                    RuleBookBody.from(roster.rules(), people.accounts()),
                    snapshot.members().stream()
                            .map(member -> RosterMemberBody.from(member, people))
                            .toList(),
                    snapshot.dayDemands().stream().map(DayDemandBody::from).toList(),
                    snapshot.assignments().stream()
                            .map(cell -> AssignmentBody.from(cell, people.accounts()))
                            .toList(),
                    roster.createdAt(),
                    roster.updatedAt(),
                    roster.timezone() == null ? null : roster.timezone().getId(),
                    roster.details().location(),
                    roster.details().notes(),
                    roster.details().reminderMinutesBefore());
        }
    }

    /**
     * 게시 한 번의 결과.
     *
     * @param openWarnings 게시할 때 남아 있던 허용되지 않은 경고 수(확인받았다)
     * @param createdShifts 새로 만든 근무 일정 수
     * @param updatedShifts 이름을 고친 근무 일정 수
     * @param removedShifts 지운 근무 일정 수
     * @param notifiedMembers 알림을 보낼 사람 수
     */
    public record RosterPublishResponse(
            UUID id,
            RosterStatus status,
            int publishedRevision,
            int draftRevision,
            String timezone,
            int openWarnings,
            int createdShifts,
            int updatedShifts,
            int removedShifts,
            int notifiedMembers) {

        static RosterPublishResponse from(PublishedRoster published) {
            Roster roster = published.roster();
            return new RosterPublishResponse(
                    roster.id(),
                    roster.status(),
                    roster.publishedRevision(),
                    roster.draftRevision(),
                    roster.timezone().getId(),
                    published.openWarnings(),
                    published.created(),
                    published.updated(),
                    published.removed(),
                    published.notified());
        }
    }

    /** 게시된 근무표 전체 — 게시된 revision의 칸. 다듬는 중인 다음 revision은 싣지 않는다. */
    /**
     * 게시된 근무표 전체 — 게시된 revision의 칸. 다듬는 중인 다음 revision은 싣지 않는다. 모임을 떠난 멤버는 {@code left}로 남고(이름 없음 →
     * 앱의 "탈퇴한 멤버"), 게시된 근무표에서 뺀 멤버는 {@code left}·{@code removed}로 남고(이름 있음 → "근무표에서 빠짐") 빠지기 전 날의 칸만
     * 남는다.
     *
     * @param rules 모임장에게는 덩어리 전부, 근무할 멤버에게는 표를 그리는 데 필요한 포지션·근무 시간대·필요 인원만이다 — 근무 조건과 짝(누구와
     *     누구를 함께·따로)은 모임장의 일이라 싣지 않는다(빈 목록)
     * @param members 모임장에게는 줄마다 할 수 있는 포지션·주 최대 근무 일수까지, 근무할 멤버에게는 자기 줄에만 그것이 있다 — 남의 개인 조건도 모임장의
     *     일이다. "모임장"은 이 근무표 모임의 지금 모임장이다(다른 모임에서 모임장이어도 여기서는 멤버다)
     */
    public record PublishedRosterResponse(
            UUID id,
            UUID teamId,
            String title,
            LocalDate startDate,
            LocalDate endDate,
            RosterStatus status,
            int publishedRevision,
            String timezone,
            RuleBookBody rules,
            List<RosterMemberBody> members,
            List<PublishedCellBody> assignments,
            String location,
            String notes,
            List<Integer> reminderMinutesBefore) {

        static PublishedRosterResponse from(
                RosterSnapshot published, RosterPeople people, UUID viewerId, boolean owner, PublishedSwaps swaps) {
            Roster roster = published.roster();
            RuleBookBody rules = RuleBookBody.from(roster.rules(), people.accounts());
            return new PublishedRosterResponse(
                    roster.id(),
                    roster.teamId(),
                    roster.title(),
                    roster.startDate(),
                    roster.endDate(),
                    roster.status(),
                    roster.publishedRevision(),
                    roster.timezone().getId(),
                    owner ? rules : rules.forMembers(),
                    published.members().stream()
                            .map(member -> RosterMemberBody.from(member, people, owner || member.isAccount(viewerId)))
                            .toList(),
                    published.assignments().stream()
                            .map(cell -> PublishedCellBody.from(cell, swaps, people))
                            .toList(),
                    roster.details().location(),
                    roster.details().notes(),
                    roster.details().reminderMinutesBefore());
        }
    }

    /**
     * 게시된 칸 하나 — {@link AssignmentBody}의 칸에 근무 바꾸기를 단다.
     *
     * @param swap 이 칸에 진행 중인 근무 바꾸기 — 그 요청의 요청한 사람·상대·모임장에게만 있다
     * @param swappedBy 근무 바꾸기로 바뀐 칸이면 그 요청("바뀐 칸" 테두리와 "12월 10일 민지 ↔ 서연 맞교환") — 표를 보는 사람 모두에게
     * @param userId 칸 주인 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 칸 주인의 근무 멤버 번호
     * @param guest 임시 멤버의 칸이다 — 근무 바꾸기 대상이 아니다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PublishedCellBody(
            UUID userId,
            LocalDate date,
            String shiftId,
            String positionId,
            AssignmentOrigin origin,
            boolean waived,
            boolean forced,
            OpenSwapBody swap,
            SwappedByBody swappedBy,
            UUID memberId,
            boolean guest) {

        static PublishedCellBody from(RosterAssignment cell, PublishedSwaps swaps, RosterPeople people) {
            RosterSwap open = swaps.open().get(cell.key());
            RosterSwap applied = swaps.applied().get(cell.key());
            UUID owner = people.userOf(cell.memberId());
            return new PublishedCellBody(
                    owner,
                    cell.date(),
                    cell.shiftId(),
                    cell.positionId(),
                    cell.origin(),
                    cell.waived(),
                    cell.forced(),
                    open == null ? null : OpenSwapBody.of(open, owner, people),
                    applied == null ? null : SwappedByBody.from(applied),
                    cell.memberId(),
                    people.guest(owner));
        }
    }

    /**
     * 칸에 진행 중인 근무 바꾸기.
     *
     * @param status PENDING_ACCEPT · PENDING_APPROVAL
     * @param counterpartId 칸 주인의 상대 — 요청한 사람의 칸이면 상대, 상대의 칸이면 요청한 사람
     * @param counterpartName 상대의 이름. 차단 관계면 비어 있다(모임장은 늘 본다)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OpenSwapBody(UUID id, SwapKind kind, SwapStatus status, UUID counterpartId, String counterpartName) {

        static OpenSwapBody of(RosterSwap swap, UUID cellOwner, RosterPeople people) {
            UUID counterpart = swap.counterpartOf(cellOwner).orElse(null);
            return new OpenSwapBody(
                    swap.id(),
                    swap.kind(),
                    swap.status(),
                    counterpart,
                    counterpart == null ? null : people.name(counterpart));
        }
    }

    /**
     * 칸을 바꾼 근무 바꾸기 — 이름은 {@code members}에서 찾는다.
     *
     * @param appliedAt 반영된 때
     */
    public record SwappedByBody(UUID id, SwapKind kind, UUID requesterId, UUID targetId, Instant appliedAt) {

        static SwappedByBody from(RosterSwap swap) {
            return new SwappedByBody(swap.id(), swap.kind(), swap.requesterId(), swap.targetId(), swap.updatedAt());
        }
    }

    /** 하루 근무 — 근무 시간대마다 그날 근무하는 사람. 근무가 없는 근무 시간대는 빠진다. */
    public record TodayShiftsResponse(LocalDate date, List<DayShiftBody> shifts) {

        static TodayShiftsResponse from(TodayShifts today, RosterPeople people) {
            return today == null
                    ? null
                    : new TodayShiftsResponse(
                            today.date(),
                            today.shifts().stream()
                                    .map(shift -> DayShiftBody.from(shift, today.accounts(), people))
                                    .toList());
        }

        /** 그날 근무하는 사람 전부(근무 멤버 번호 → 회원 번호) — 이름·사진을 한 번에 묻는다. */
        static MemberAccounts accountsOf(TodayShifts today) {
            if (today == null) {
                return MemberAccounts.NONE;
            }
            Map<UUID, UUID> working = new java.util.LinkedHashMap<>();
            Map<UUID, String> guests = new java.util.LinkedHashMap<>();
            today.shifts().stream()
                    .flatMap(shift -> shift.people().stream())
                    .map(RosterAssignment::memberId)
                    .distinct()
                    .forEach(memberId -> today.accounts()
                            .guestName(memberId)
                            .ifPresentOrElse(
                                    name -> guests.put(memberId, name),
                                    () -> working.put(memberId, today.accounts().userIdOf(memberId))));
            return new MemberAccounts(working, guests);
        }
    }

    /** @param headcount 그 근무의 사람 수 — 이름이 빠진 사람도 센다 */
    public record DayShiftBody(
            String shiftId, String code, String name, String color, int headcount, List<ShiftPersonBody> people) {

        static DayShiftBody from(TodayShifts.Shift shift, MemberAccounts accounts, RosterPeople people) {
            return new DayShiftBody(
                    shift.shift().id(),
                    shift.shift().code(),
                    shift.shift().name(),
                    shift.shift().color(),
                    shift.headcount(),
                    shift.people().stream()
                            .map(cell -> {
                                UUID userId = accounts.userIdOf(cell.memberId());
                                return new ShiftPersonBody(
                                        userId,
                                        cell.positionId(),
                                        people.name(userId),
                                        people.photo(userId),
                                        people.blocked(userId),
                                        cell.memberId(),
                                        accounts.isGuest(userId));
                            })
                            .toList());
        }
    }

    /**
     * 그날 근무하는 한 사람.
     *
     * @param name 닉네임 — {@link RosterMemberBody#name}과 같은 규칙
     * @param photoUrl 프로필 사진의 공개 주소 — {@link RosterMemberBody#photoUrl}과 같은 규칙
     * @param blocked 내가 차단한 사람이다 — {@link RosterMemberBody#blocked}와 같은 뜻
     * @param memberId 근무 멤버 번호
     * @param guest 임시 멤버다({@link RosterMemberBody#guest})
     */
    public record ShiftPersonBody(
            UUID userId,
            String positionId,
            String name,
            String photoUrl,
            boolean blocked,
            UUID memberId,
            boolean guest) {}

    /**
     * 내 근무 요약.
     *
     * @param workedMinutes 근무 시간 합계(휴게 제외)
     * @param weekendDays 토·일 근무 날 수
     * @param teamAverageWeekendDays 근무할 멤버 모두의 토·일 근무 날 수 평균(소수 한 자리)
     * @param requestsMet 들어준 휴무 희망·원해요 수("신청 반영 5개 중 4개"의 4)
     * @param requestsTotal 낸 휴무 희망·원해요 수. 신청하지 않았거나 직접 배정이면 0
     * @param unmet 들어주지 못한 신청과 그날의 사정
     */
    public record MyRosterSummaryResponse(
            int workDays,
            int workedMinutes,
            int weekendDays,
            double teamAverageWeekendDays,
            int nightShifts,
            List<AssignmentBody> assignments,
            int requestsMet,
            int requestsTotal,
            List<UnmetReasonBody> unmet) {

        static MyRosterSummaryResponse from(MyRosterSummary summary) {
            RuleBook rules = summary.roster().rules();
            return new MyRosterSummaryResponse(
                    summary.workDays(),
                    summary.workedMinutes(),
                    summary.weekendDays(),
                    summary.teamAverageWeekendDays(),
                    summary.nightShifts(),
                    summary.cells().stream()
                            .map(cell -> AssignmentBody.from(cell, summary.accounts()))
                            .toList(),
                    summary.requestsMet(),
                    summary.requestsTotal(),
                    summary.unmet().stream()
                            .map(unmet -> new UnmetReasonBody(
                                    unmet.date(), unmet.kind(), wishedShiftOf(unmet), reasonOf(unmet, rules)))
                            .toList());
        }
    }

    /**
     * @param shiftId 원해요(SHIFT_WISH)면 원한 근무 시간대 — 신청의 days[].shiftId와 같다. 휴무 희망이면 비어 있다
     * @param reason 그날 왜 그렇게 됐는지 서버가 만든 한 문장 — 다른 사람을 가리키지 않고 수만 말한다
     */
    public record UnmetReasonBody(LocalDate date, RequestKind kind, String shiftId, String reason) {}

    /** 원해요면 원한 근무, 휴무 희망이면 없다 — 휴무 희망의 {@link UnmetRequest#shiftId}는 그날 든 근무라 뜻이 달라 싣지 않는다. */
    static String wishedShiftOf(UnmetRequest unmet) {
        return unmet.kind() == RequestKind.SHIFT_WISH ? unmet.shiftId() : null;
    }

    /**
     * 못 들어준 신청의 까닭(화면 6절) — 같은 신청이 둘 이상이면 그 수를, 아니면 그 칸의 필요 인원을 말한다. 예: "그날 바리스타 휴무 희망이
     * 3명이었어요.", "그날 오픈 바리스타 근무에 2명이 필요했어요.", "그날 마감 근무를 원한 사람이 2명이었어요."
     */
    static String reasonOf(UnmetRequest unmet, RuleBook rules) {
        String shift = rules.shifts().stream()
                .filter(type -> type.id().equals(unmet.shiftId()))
                .findFirst()
                .map(type -> type.name())
                .orElse("");
        String position = rules.position(unmet.positionId()).map(Position::name).orElse(null);
        if (unmet.kind() == RequestKind.OFF_WISH) {
            if (unmet.sameRequests() >= 2) {
                return "그날 " + (position == null ? "" : position + " ") + "휴무 희망이 " + unmet.sameRequests() + "명이었어요.";
            }
            return "그날 " + shift + (position == null ? "" : " " + position) + " 근무에 " + unmet.required() + "명이 필요했어요.";
        }
        if (unmet.sameRequests() >= 2) {
            return "그날 " + shift + " 근무를 원한 사람이 " + unmet.sameRequests() + "명이었어요.";
        }
        return "그날 " + shift + " 근무에 필요한 인원은 " + unmet.required() + "명이었어요.";
    }

    /**
     * 모임 상세의 근무표 카드들.
     *
     * @param pastCount 기간이 끝난 게시된 근무표 수 — "지난 근무표 N개"
     */
    public record RosterCardsResponse(List<RosterCardBody> cards, int pastCount) {

        static RosterCardsResponse from(RosterCards cards, RosterPeople people) {
            return new RosterCardsResponse(
                    cards.cards().stream()
                            .map(card -> RosterCardBody.from(card, people))
                            .toList(),
                    cards.pastCount());
        }
    }

    /**
     * 근무표 카드 하나. 보는 사람과 상태에 맞는 칸만 찬다 — 근무할 멤버의 게시 전 카드(PREPARING)는 id·title·state뿐이다.
     *
     * @param state DRAFT·REQUESTING·SOLVING·CHOOSING·SOLVE_FAILED·EDITING(모임장) / PREPARING(근무할 멤버의 게시 전) / PUBLISHED
     * @param candidateCount 모임장의 대안 고르기(CHOOSING) 카드에만 — 고를 수 있는 대안 수
     * @param outcome 모임장의 계산 실패(SOLVE_FAILED) 카드에만 — SHORTAGE · PROVEN_IMPOSSIBLE · TIMED_OUT. 계산이 터졌으면 없다
     * @param openWarnings 모임장의 만드는 중·다듬기 카드에만
     * @param memberCount 모임장의 신청 받기 카드에만
     * @param requestDeadline 신청 받기 카드에만({@code deadline}과 같다)
     * @param deadline 신청 마감 — 신청 받기 카드에만
     * @param submittedCount 신청을 보낸 근무할 멤버 수 — 모임장의 신청 받기 카드에만
     * @param mySubmittedAt 내가 신청을 보낸 때 — 신청 받기 카드이고 내가 근무할 멤버이며 보냈을 때만
     * @param today 게시된 카드의 오늘 근무
     * @param myNext 게시된 카드이고 내가 근무할 때의 다음 근무(지금 근무 중이면 ongoing)
     * @param pendingSwapApprovals 모임장의 게시된 카드에만 — 승인을 기다리는 근무 바꾸기 수("승인할 근무 바꾸기 2", 0이면 줄이 없다)
     * @param swapsToAnswer 게시된 카드이고 내가 근무할 때만 — 내가 답할 근무 바꾸기 수("답할 근무 바꾸기 2", 0이면 줄이 없다). 목록은 {@code GET
     *     /v1/teams/{teamId}/roster-swaps/mine}의 toAnswer다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RosterCardBody(
            UUID id,
            String title,
            RosterCardState state,
            LocalDate startDate,
            LocalDate endDate,
            Integer openWarnings,
            Integer memberCount,
            Instant requestDeadline,
            TodayShiftsResponse today,
            NextShiftBody myNext,
            Integer myWorkDays,
            Integer myWeekendDays,
            Instant deadline,
            Integer submittedCount,
            Instant mySubmittedAt,
            Integer candidateCount,
            SolveOutcome outcome,
            Integer pendingSwapApprovals,
            Integer swapsToAnswer) {

        static RosterCardBody from(RosterCard card, RosterPeople people) {
            Roster roster = card.roster();
            boolean preparing = card.state() == RosterCardState.PREPARING;
            return new RosterCardBody(
                    roster.id(),
                    roster.title(),
                    card.state(),
                    preparing ? null : roster.startDate(),
                    preparing ? null : roster.endDate(),
                    card.openWarnings(),
                    card.memberCount(),
                    card.requestDeadline(),
                    TodayShiftsResponse.from(card.today(), people),
                    NextShiftBody.from(card.myNext(), roster),
                    card.myWorkDays(),
                    card.myWeekendDays(),
                    card.requestDeadline(),
                    card.submittedCount(),
                    card.mySubmittedAt(),
                    card.candidateCount(),
                    card.solveOutcome(),
                    card.pendingSwapApprovals(),
                    card.swapsToAnswer());
        }
    }

    /** @param ongoing 지금 근무 중이다 */
    public record NextShiftBody(
            LocalDate date,
            String shiftId,
            String code,
            String name,
            String positionId,
            String positionName,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean ongoing) {

        /** @param roster 포지션 이름을 찾는 근무표 */
        static NextShiftBody from(NextShift next, Roster roster) {
            return next == null
                    ? null
                    : new NextShiftBody(
                            next.cell().date(),
                            next.shift().id(),
                            next.shift().code(),
                            next.shift().name(),
                            next.cell().positionId(),
                            roster.rules()
                                    .position(next.cell().positionId())
                                    .map(position -> position.name())
                                    .orElse(null),
                            next.startAt(),
                            next.endAt(),
                            next.ongoing());
        }
    }

    /**
     * 다듬기 경고. 반드시 지킬 조건만 경고한다.
     *
     * @param openWarnings 허용되지 않은 경고 수 — 게시 확인 창의 "규칙을 어긴 칸이 N개"
     */
    /**
     * 게시본의 칸 바꾸기 결과.
     *
     * @param published 게시본에 바로 반영했다 — 바뀐 사람에게만 알림이 갔다. 늘 참이다
     * @param draftKept 다듬던 초안의 같은 칸을 이미 다르게 고쳐 둬 초안은 그대로 뒀다(다음 게시 때 모임장이 정한다)
     * @param publishedRevision 반영한 뒤 게시본의 revision
     * @param warnings 다듬기 화면의 경고(다듬는 표 기준, {@code GET /warnings}와 같다)
     */
    /**
     * 회원으로 전환해 본 결과(쓰지 않는다).
     *
     * @param published 게시된 근무표다 — 오늘 이후 근무를 그 회원의 캘린더에 추가하고 알림을 보낸다
     * @param upcomingShifts 오늘(근무표 시간대) 이후 근무 수. 게시 전이면 이 임시 멤버의 근무 전부
     * @param pastShifts 이전 근무 수 — 기록으로 함께 옮긴다. 게시 전이면 0
     * @param violations 대상 회원의 게시된 앞뒤 근무표와 이어 세면 새로 생기는 조건 위반 — 이 수를 seenViolations로 보낸다
     */
    public record ConversionPreviewResponse(
            boolean published, int upcomingShifts, int pastShifts, List<ViolationBody> violations) {

        static ConversionPreviewResponse from(ConvertRosterGuest.Conversion conversion) {
            return new ConversionPreviewResponse(
                    conversion.published(),
                    conversion.upcomingShifts(),
                    conversion.pastShifts(),
                    conversion.violations().stream()
                            .map(violation -> ViolationBody.from(violation, conversion.accounts()))
                            .toList());
        }
    }

    public record PublishedCellsResponse(
            boolean published, boolean draftKept, int publishedRevision, RosterCheckResponse warnings) {}

    public record RosterCheckResponse(
            List<ShortageBody> shortages, List<ViolationBody> violations, List<TallyBody> tallies, int openWarnings) {

        static RosterCheckResponse from(RosterCheck check) {
            return new RosterCheckResponse(
                    check.shortages().stream().map(ShortageBody::from).toList(),
                    check.violations().stream()
                            .map(violation -> ViolationBody.from(violation, check.accounts()))
                            .toList(),
                    check.tallies().stream()
                            .map(tally -> TallyBody.from(tally, check.accounts()))
                            .toList(),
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
     * @param userIds 어긴 사람 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberIds 어긴 사람의 근무 멤버 번호({@code userIds}와 같은 차례)
     */
    public record ViolationBody(
            ViolationKind kind,
            List<UUID> userIds,
            List<UUID> memberIds,
            List<LocalDate> dates,
            Integer limit,
            Integer actual,
            List<AssignmentBody> cells,
            boolean waived) {

        /** @param accounts 어김의 사람·칸(근무 멤버 번호)을 회원 번호로 옮기는 짝 */
        static ViolationBody from(ConditionViolation violation, MemberAccounts accounts) {
            return new ViolationBody(
                    violation.kind(),
                    accounts.userIdsOf(violation.memberIds()),
                    violation.memberIds(),
                    violation.dates(),
                    violation.limit(),
                    violation.actual(),
                    violation.cells().stream()
                            .map(cell -> AssignmentBody.from(cell, accounts))
                            .toList(),
                    violation.waived());
        }
    }

    /**
     * @param workedMinutes 휴게를 뺀 근무 시간(분)
     * @param requestsMet 들어준 휴무 희망·원해요 수
     * @param requestsTotal 낸 휴무 희망·원해요 수(신청 반영의 분모). 신청하지 않았으면 0
     * @param unmet 들어주지 못한 신청
     * @param userId 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 근무 멤버 번호
     * @param guest 임시 멤버다
     */
    public record TallyBody(
            UUID userId,
            UUID memberId,
            boolean guest,
            int shifts,
            int days,
            int workedMinutes,
            int weekendShifts,
            int nightShifts,
            int holidayShifts,
            int requestsMet,
            int requestsTotal,
            List<UnmetBody> unmet) {

        static TallyBody from(MemberTally tally, MemberAccounts accounts) {
            UUID userId = accounts.userIdOf(tally.memberId());
            return new TallyBody(
                    userId,
                    tally.memberId(),
                    accounts.isGuest(userId),
                    tally.shifts(),
                    tally.days(),
                    tally.workedMinutes(),
                    tally.weekendShifts(),
                    tally.nightShifts(),
                    tally.holidayShifts(),
                    tally.requestsMet(),
                    tally.requestsTotal(),
                    tally.unmet().stream()
                            .map(unmet -> new UnmetBody(unmet.date(), unmet.kind(), wishedShiftOf(unmet)))
                            .toList());
        }
    }

    /** @param shiftId 원해요(SHIFT_WISH)면 원한 근무 시간대. 휴무 희망이면 비어 있다 */
    public record UnmetBody(LocalDate date, RequestKind kind, String shiftId) {}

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
                    found.candidates().stream()
                            .map(candidate -> CandidateBody.from(candidate, found.accounts()))
                            .toList());
        }
    }

    /**
     * @param breaks 넣으면 어기는 조건(조건 무시하고 추가). 그날 휴무 희망을 냈으면 {@code OFF_WISH}가 든다
     * @param swap 맞바꾸기면 옮겨 오는 근무와 빈 칸을 채울 사람
     * @param reason 추가할 수 없음(CANNOT)의 까닭 — {@code UNAVAILABLE}(그날 "안 돼요") 또는 {@code POSITION_NOT_ALLOWED}. 그 밖에는 없다
     * @param askable 물어볼 수 있다 — "안 돼요"를 냈지만 그 포지션은 할 수 있는 사람({@code POST /v1/rosters/{id}/asks}). 임시 멤버는 늘
     *     거짓이다(물어볼 사람이 없다)
     * @param memberId 근무 멤버 번호
     * @param guest 임시 멤버다
     */
    public record CandidateBody(
            UUID userId,
            UUID memberId,
            boolean guest,
            CandidateKind kind,
            int shifts,
            List<ViolationKind> breaks,
            SwapBody swap,
            ViolationKind reason,
            boolean askable) {

        static CandidateBody from(Candidate candidate, MemberAccounts accounts) {
            UUID userId = accounts.userIdOf(candidate.memberId());
            return new CandidateBody(
                    userId,
                    candidate.memberId(),
                    accounts.isGuest(userId),
                    candidate.kind(),
                    candidate.shifts(),
                    candidate.breaks(),
                    candidate.swap() == null
                            ? null
                            : new SwapBody(
                                    candidate.swap().fromShiftId(),
                                    candidate.swap().fromPositionId(),
                                    accounts.userIdsOf(candidate.swap().fillers())),
                    candidate.reason(),
                    candidate.askable());
        }
    }

    public record SwapBody(String fromShiftId, String fromPositionId, List<UUID> fillers) {}

    /**
     * 사전 점검. {@code shortage}가 참이면 2장 아래 빨간 줄이다.
     *
     * @param days 신청 때문에 생긴 날마다 부족(화면 4-1 ②) — 그날 그 칸의 필요 인원과 "안 돼요"가 아닌 할 수 있는 사람. {@code shortage}에
     *     들지 않는다(다음 단계를 막지 않는다)
     */
    public record RosterPrecheckResponse(
            boolean shortage,
            List<WeekLoadBody> weeks,
            List<PositionLoadBody> positions,
            List<NightLoadBody> nights,
            List<DayShortageBody> days) {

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
                            .toList(),
                    precheck.days().stream()
                            .map(day -> new DayShortageBody(
                                    day.date(), day.shiftId(), day.positionId(), day.needed(), day.available()))
                            .toList());
        }
    }

    public record DayShortageBody(LocalDate date, String shiftId, String positionId, int needed, int available) {}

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
