package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPeople;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.spec.RosterRequestApiSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskView;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RequestSheet;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 신청 받기 — 열기·닫기, 멤버의 신청, 모임장의 신청 현황·다시 알리기, 물어보기(화면 3·5절). 서버가 쓸 때마다 사람·상태·마감·상한을 다시
 * 본다. 남의 신청은 모임장만 본다(Q7) — 모임장은 차단 관계여도 이름을 본다.
 */
@RequiredArgsConstructor
@RestController
public class RosterRequestController implements RosterRequestApiSpec {

    private final RosterRequestWindow window;
    private final SubmitRosterRequest submitRosterRequest;
    private final ViewRosterRequests viewRosterRequests;
    private final AskRosterMember askRosterMember;
    private final ViewRosters viewRosters;
    private final TeamDirectory teams;
    private final TeamLookups lookups;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/rosters/{rosterId}/open-requests")
    public RosterResponse openRequests(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        window.open(userId, rosterId);
        return ownerView(viewRosters.get(userId, rosterId));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/close-requests")
    public RosterResponse closeRequests(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        window.close(userId, rosterId);
        return ownerView(viewRosters.get(userId, rosterId));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/requests/me")
    public MyRequestResponse getMyRequest(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return mine(submitRosterRequest.view(AuthenticatedUserId.of(accessToken), rosterId));
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/requests/me")
    public MyRequestResponse submitMyRequest(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody RequestSubmission request) {
        return mine(submitRosterRequest.submit(AuthenticatedUserId.of(accessToken), rosterId, request.toInput()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/requests")
    public RequestStatusResponse getRequestStatus(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RequestStatus status = viewRosterRequests.status(userId, rosterId);
        List<UUID> ids = status.members().stream()
                .filter(request -> !status.guest(request))
                .map(status::accountOf)
                .toList();
        PeopleLens mine = lenses.of(userId);
        Map<UUID, String> names = lookups.namesOf(ids);
        Map<UUID, String> photos = lookups.photosOf(ids);
        return new RequestStatusResponse(
                status.roster().requestDeadline(),
                status.open(),
                status.submittedCount(),
                status.accountCount(),
                status.members().stream()
                        .map(request -> {
                            RosterMember row = status.memberOf(request);
                            UUID member = row.personId();
                            return row.guest()
                                    ? RequestMemberBody.of(request, row, row.guestName(), null, false)
                                    : RequestMemberBody.of(
                                            request,
                                            row,
                                            names.get(member),
                                            PeoplePhotos.urlOf(photos, member),
                                            mine.blocked(member));
                        })
                        .toList());
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/requests/{userId}")
    public MemberRequestBody getMemberRequest(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID userId) {
        return MemberRequestBody.from(viewRosterRequests.of(AuthenticatedUserId.of(accessToken), rosterId, userId));
    }

    @Override
    @PutMapping("/v1/rosters/{rosterId}/requests/{memberId}")
    public MemberRequestBody submitGuestRequest(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID memberId,
            @RequestBody RequestSubmission request) {
        return MemberRequestBody.from(submitRosterRequest
                .submitForGuest(AuthenticatedUserId.of(accessToken), rosterId, memberId, request.toInput())
                .request());
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/requests/remind")
    public RemindResponse remindRequests(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        return new RemindResponse(window.remind(AuthenticatedUserId.of(accessToken), rosterId));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/asks")
    public ResponseEntity<AskCreatedResponse> askMember(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody AskRequest request) {
        RosterAsk ask = askRosterMember.ask(
                AuthenticatedUserId.of(accessToken),
                rosterId,
                new AskRosterMember.NewAsk(request.userId(), request.date(), request.shiftId(), request.positionId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(new AskCreatedResponse(ask.id(), ask.status()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/asks")
    public List<AskListItem> listAsks(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId) {
        List<RosterAsk> asks = askRosterMember.list(AuthenticatedUserId.of(accessToken), rosterId);
        Map<UUID, String> names =
                lookups.namesOf(asks.stream().map(RosterAsk::userId).distinct().toList());
        return asks.stream()
                .map(ask -> new AskListItem(
                        ask.id(),
                        ask.userId(),
                        names.get(ask.userId()),
                        ask.date(),
                        ask.shiftId(),
                        ask.positionId(),
                        ask.status(),
                        ask.createdAt(),
                        ask.respondedAt()))
                .toList();
    }

    @Override
    @GetMapping("/v1/roster-asks/{askId}")
    public AskResponse getAsk(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID askId) {
        return askOf(askRosterMember.view(AuthenticatedUserId.of(accessToken), askId));
    }

    @Override
    @PostMapping("/v1/roster-asks/{askId}/accept")
    public AskResponse acceptAsk(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID askId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        askRosterMember.accept(userId, askId);
        return askOf(askRosterMember.view(userId, askId));
    }

    @Override
    @PostMapping("/v1/roster-asks/{askId}/decline")
    public AskResponse declineAsk(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID askId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        askRosterMember.decline(userId, askId);
        return askOf(askRosterMember.view(userId, askId));
    }

    private RosterResponse ownerView(RosterSnapshot snapshot) {
        return RosterResponse.from(snapshot, RosterPeople.of(lookups, snapshot.accounts(), PeopleLens.NONE));
    }

    private MyRequestResponse mine(RequestSheet sheet) {
        Roster roster = sheet.roster();
        return new MyRequestResponse(
                roster.id(),
                roster.title(),
                teamNameOf(roster.teamId()),
                roster.startDate(),
                roster.endDate(),
                roster.timezone() == null ? null : roster.timezone().getId(),
                roster.requestDeadline(),
                sheet.open(),
                roster.rules().shifts().stream().map(RequestShiftBody::from).toList(),
                new LimitsBody(sheet.limits().maxOffWishes(), sheet.limits().maxUnavailable()),
                MemberRequestBody.from(sheet.request()));
    }

    private AskResponse askOf(AskView view) {
        RosterAsk ask = view.ask();
        Roster roster = view.roster();
        Optional<ShiftType> shift = roster.rules().shifts().stream()
                .filter(type -> type.id().equals(ask.shiftId()))
                .findFirst();
        return new AskResponse(
                ask.id(),
                roster.id(),
                teamNameOf(roster.teamId()),
                roster.title(),
                ask.date(),
                shift.map(type -> new AskShiftBody(type.code(), type.name(), type.start(), type.end()))
                        .orElse(null),
                roster.rules().position(ask.positionId()).map(Position::name).orElse(null),
                ask.status());
    }

    private String teamNameOf(UUID teamId) {
        return Optional.ofNullable(teams.cardsOf(List.of(teamId)).get(teamId))
                .map(TeamCard::name)
                .orElse(null);
    }

    // ---- 요청 ----

    /**
     * 신청 통째로. 보낼 때마다 앞의 신청을 바꾼다.
     *
     * @param days 칠한 날 — 한 날에 하나. 원해요(SHIFT_WISH)만 shiftId가 있다
     * @param desiredShiftCount 이 기간 원하는 근무 수(0~기간 일수). 비면 규칙 안에서 고르게
     * @param note 하고 싶은 말(200자)
     */
    public record RequestSubmission(List<RequestDayBody> days, Integer desiredShiftCount, String note) {

        RequestInput toInput() {
            return new RequestInput(
                    days == null
                            ? List.of()
                            : days.stream()
                                    .map(day ->
                                            day == null ? null : new RequestDay(day.date(), day.kind(), day.shiftId()))
                                    .toList(),
                    desiredShiftCount,
                    note);
        }
    }

    /** @param shiftId 원해요(SHIFT_WISH)의 근무 시간대. 다른 표시면 비어 있다 */
    public record RequestDayBody(LocalDate date, RequestKind kind, String shiftId) {}

    /** @param positionId 포지션 없는 근무 규칙이면 비운다 */
    public record AskRequest(UUID userId, LocalDate date, String shiftId, String positionId) {}

    // ---- 응답 ----

    /**
     * 멤버의 신청 화면.
     *
     * @param deadline 신청 마감
     * @param open 지금 보낼 수 있다 — 받는 중이고 마감 전이다
     * @param limits 낼 수 있는 휴무 희망·"안 돼요" 수
     */
    public record MyRequestResponse(
            UUID rosterId,
            String title,
            String teamName,
            LocalDate startDate,
            LocalDate endDate,
            String timezone,
            Instant deadline,
            boolean open,
            List<RequestShiftBody> shifts,
            LimitsBody limits,
            MemberRequestBody request) {}

    public record RequestShiftBody(String id, String code, String name, String color, LocalTime start, LocalTime end) {

        static RequestShiftBody from(ShiftType shift) {
            return new RequestShiftBody(
                    shift.id(), shift.code(), shift.name(), shift.color(), shift.start(), shift.end());
        }
    }

    public record LimitsBody(int maxOffWishes, int maxUnavailable) {}

    /**
     * 한 사람의 신청.
     *
     * @param submittedAt 보낸 때. 보내지 않았으면 비어 있다(모든 날 괜찮음)
     */
    public record MemberRequestBody(
            List<RequestDayBody> days, Integer desiredShiftCount, String note, Instant submittedAt) {

        static MemberRequestBody from(MemberRequest request) {
            return new MemberRequestBody(
                    request.days().stream()
                            .map(day -> new RequestDayBody(day.date(), day.kind(), day.shiftId()))
                            .toList(),
                    request.desiredShiftCount(),
                    request.note(),
                    request.submittedAt());
        }
    }

    /**
     * 모임장의 신청 현황.
     *
     * @param submittedCount 신청을 보낸 회원 멤버 수 — 임시 멤버(모임장이 대신 입력)는 세지 않는다
     * @param memberCount 지금 근무할 회원 멤버 수(모임장도 근무하면 포함) — 임시 멤버는 세지 않는다. "아직" 수는 이 둘의 차이다
     * @param members 지금 근무할 멤버마다 — 임시 멤버도 든다(guest, "대신 입력")
     */
    public record RequestStatusResponse(
            Instant deadline, boolean open, int submittedCount, int memberCount, List<RequestMemberBody> members) {}

    /**
     * 근무할 멤버 한 사람의 신청 요약. 모임장은 차단 관계여도 이름·사진을 본다.
     *
     * @param blocked 모임장이 차단한 사람이다
     * @param submittedAt 보낸 때(임시 멤버면 모임장이 대신 입력한 때). 아직이면 비어 있다
     * @param userId 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 근무 멤버 번호 — 임시 멤버의 대신 입력({@code PUT /requests/{memberId}})이 쓴다
     * @param guest 임시 멤버다 — 모임장이 대신 입력하고, 다시 알리기·"아직" 수에 들지 않는다
     */
    public record RequestMemberBody(
            UUID userId,
            String name,
            String photoUrl,
            boolean blocked,
            Instant submittedAt,
            int unavailableCount,
            int offWishCount,
            int shiftWishCount,
            Integer desiredShiftCount,
            String note,
            UUID memberId,
            boolean guest) {

        /** @param member 신청한 사람의 줄(신청은 근무 멤버 번호로 든다) */
        static RequestMemberBody of(
                MemberRequest request, RosterMember member, String name, String photoUrl, boolean blocked) {
            return new RequestMemberBody(
                    member.personId(),
                    name,
                    photoUrl,
                    blocked,
                    request.submittedAt(),
                    request.count(RequestKind.UNAVAILABLE),
                    request.count(RequestKind.OFF_WISH),
                    request.count(RequestKind.SHIFT_WISH),
                    request.desiredShiftCount(),
                    request.note(),
                    member.memberId(),
                    member.guest());
        }
    }

    /** @param remindedCount 이번에 알린 사람 수 — 오늘 이미 받은 사람은 세지 않는다 */
    public record RemindResponse(int remindedCount) {}

    public record AskCreatedResponse(UUID askId, AskStatus status) {}

    /** 모임장이 보는 물어보기 한 줄. 이름은 모임장으로 보는 눈이라 차단 관계여도 있다. */
    public record AskListItem(
            UUID askId,
            UUID userId,
            String name,
            LocalDate date,
            String shiftId,
            String positionId,
            AskStatus status,
            Instant createdAt,
            Instant respondedAt) {}

    /** 물어본 멤버가 보는 물어보기. @param positionName 포지션 없는 근무 규칙이면 비어 있다 */
    public record AskResponse(
            UUID askId,
            UUID rosterId,
            String teamName,
            String rosterTitle,
            LocalDate date,
            AskShiftBody shift,
            String positionName,
            AskStatus status) {}

    public record AskShiftBody(String code, String name, LocalTime start, LocalTime end) {}
}
