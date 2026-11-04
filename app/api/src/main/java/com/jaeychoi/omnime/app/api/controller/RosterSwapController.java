package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPeople;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPersonBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.ViolationBody;
import com.jaeychoi.omnime.app.api.controller.spec.RosterSwapApiSpec;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.check.ShiftLoad;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidates;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapInvitee;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;

import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기 — 후보, 맞교환·넘기기·대신할 사람 찾기 요청, 수락(맡기)·거절·취소, 모임장에게 알리기(요청이 있을 때와 물을 사람이 없어 요청이
 * 없을 때), 모임장의 승인·거절(근무 바꾸기 서버 설계 5·7절). 서버가 쓸 때마다 사람·칸·마감·조건을 다시 본다. 요청 줄은 요청한 사람·상대·모임장(대신할 사람 찾기는 맡은 사람이 생기기 전까지 물은
 * 사람도 자기 초대만)만 본다 — 그 밖은 404.
 *
 * <p><b>이름</b>: 멤버가 보는 줄에서는 차단 관계인 사람의 이름·사진이 빠진다({@link PeopleLens}) — 차단 관계인 두 사람은 서로에게 요청할 수
 * 없지만 요청 뒤에 차단할 수 있다. 모임장은 늘 이름을 본다.
 */
@RequiredArgsConstructor
@RestController
public class RosterSwapController implements RosterSwapApiSpec {

    private final RequestRosterSwap requestRosterSwap;
    private final AnswerRosterSwap answerRosterSwap;
    private final ViewRosterSwaps viewRosterSwaps;
    private final TeamLookups lookups;
    private final BlockLenses lenses;

    @Override
    @GetMapping("/v1/rosters/{rosterId}/swap-candidates")
    public SwapCandidatesResponse getSwapCandidates(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String shiftId,
            @RequestParam SwapKind kind) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        SwapCandidates found = requestRosterSwap.candidates(userId, rosterId, date, shiftId, kind);
        List<UUID> shown =
                found.candidates().stream().map(SwapCandidate::userId).toList();
        return SwapCandidatesResponse.from(found, people(shown, PeopleLens.NONE));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/swap-owner-alerts")
    public SwapOwnerAlertResponse alertOwnerOfShift(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody CellRef body) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RequestRosterSwap.ShiftOwnerAlert alert = requestRosterSwap.alertOwner(
                userId, rosterId, body == null ? null : body.date(), body == null ? null : body.shiftId());
        return new SwapOwnerAlertResponse(alert.alertedAt(), alert.alreadyAlerted());
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/swaps")
    public ResponseEntity<RosterSwapResponse> requestSwap(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @RequestBody SwapRequest body) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        RosterSwap swap = requestRosterSwap.request(userId, rosterId, body.toInput());
        return ResponseEntity.status(HttpStatus.CREATED).body(view(userId, swap.id()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/swaps")
    public List<RosterSwapResponse> listSwaps(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestParam(required = false) List<SwapStatus> status) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<SwapView> views = viewRosterSwaps.list(userId, rosterId, status == null ? Set.of() : Set.copyOf(status));
        List<UUID> shown = new ArrayList<>();
        views.forEach(found -> shown.addAll(peopleOf(found)));
        RosterPeople people = people(shown, PeopleLens.NONE);
        return views.stream()
                .map(found -> RosterSwapResponse.from(found, people, userId))
                .toList();
    }

    @Override
    @GetMapping("/v1/roster-swaps/{swapId}")
    public RosterSwapResponse getSwap(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        return view(AuthenticatedUserId.of(accessToken), swapId);
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/roster-swaps/mine")
    public MySwapsResponse listMySwaps(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ViewRosterSwaps.Mine mine = viewRosterSwaps.mine(userId, teamId);
        List<SwapView> all = new ArrayList<>(mine.toAnswer());
        all.addAll(mine.sent());
        List<UUID> shown = new ArrayList<>();
        all.forEach(found -> shown.addAll(peopleOf(found)));
        // 모임장은 늘 이름을 본다 — 줄마다 같은 보는 사람이라 렌즈는 하나다.
        PeopleLens lens = all.stream().anyMatch(SwapView::viewerIsOwner) ? PeopleLens.NONE : lenses.of(userId);
        RosterPeople people = people(shown, lens);
        return new MySwapsResponse(
                mine.toAnswer().stream()
                        .map(found -> RosterSwapResponse.from(found, people, userId))
                        .toList(),
                mine.sent().stream()
                        .map(found -> RosterSwapResponse.from(found, people, userId))
                        .toList());
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/accept")
    public RosterSwapResponse acceptSwap(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.accept(userId, swapId);
        return view(userId, swapId);
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/decline")
    public RosterSwapResponse declineSwap(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.decline(userId, swapId);
        return view(userId, swapId);
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/cancel")
    public RosterSwapResponse cancelSwap(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.cancel(userId, swapId);
        return view(userId, swapId);
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/owner-alert")
    public RosterSwapResponse alertOwner(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.alertOwner(userId, swapId);
        return view(userId, swapId);
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/approve")
    public RosterSwapResponse approveSwap(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID swapId,
            @RequestBody(required = false) ApproveRequest body) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.approve(userId, swapId, body != null && Boolean.TRUE.equals(body.forced()));
        return view(userId, swapId);
    }

    @Override
    @PostMapping("/v1/roster-swaps/{swapId}/reject")
    public RosterSwapResponse rejectSwap(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID swapId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerRosterSwap.reject(userId, swapId);
        return view(userId, swapId);
    }

    private RosterSwapResponse view(UUID userId, UUID swapId) {
        SwapView found = viewRosterSwaps.get(userId, swapId);
        PeopleLens lens = found.viewerIsOwner() ? PeopleLens.NONE : lenses.of(userId);
        return RosterSwapResponse.from(found, people(peopleOf(found), lens), userId);
    }

    /** 요청한 사람·상대·물은 사람(보는 사람에게 보이는 줄만). */
    private static List<UUID> peopleOf(SwapView view) {
        RosterSwap swap = view.swap();
        List<UUID> people = new ArrayList<>();
        // 요청한 사람이 파기됐으면 비어 있다(기록은 남는다, SET NULL) — 이름을 찾지 않는다.
        if (swap.requesterId() != null) {
            people.add(swap.requesterId());
        }
        if (swap.targetId() != null) {
            people.add(swap.targetId());
        }
        view.invitees().forEach(invitee -> people.add(invitee.userId()));
        return people;
    }

    private RosterPeople people(Collection<UUID> userIds, PeopleLens lens) {
        return new RosterPeople(lookups.namesOf(userIds), lookups.photosOf(userIds), lens, MemberAccounts.NONE);
    }

    // ---- 요청 ----

    /**
     * 근무 바꾸기 요청.
     *
     * @param kind SWAP(맞교환) · GIVE(넘기기) · OPEN_CALL(대신할 사람 찾기 — 물을 사람은 서버가 정한다)
     * @param from 내 근무 — 게시된 칸의 날·근무
     * @param to 맞교환의 상대 칸 — 날·근무. 넘기기·대신할 사람 찾기는 비운다
     * @param targetUserId 상대. 대신할 사람 찾기는 비운다(적으면 400)
     * @param message 하고 싶은 말(200자). 비면 없음
     */
    public record SwapRequest(SwapKind kind, CellRef from, CellRef to, UUID targetUserId, String message) {

        RequestRosterSwap.NewSwap toInput() {
            return new RequestRosterSwap.NewSwap(
                    kind,
                    from == null ? null : from.date(),
                    from == null ? null : from.shiftId(),
                    targetUserId,
                    to == null ? null : to.date(),
                    to == null ? null : to.shiftId(),
                    message);
        }
    }

    /**
     * 나에게 온 근무 바꾸기(기획 2026-10-30 Q3).
     *
     * @param toAnswer 내가 답할 열린 요청 — 마감이 이른 것부터
     * @param sent 내가 보낸 열린 요청 — 마감이 이른 것부터
     */
    public record MySwapsResponse(List<RosterSwapResponse> toAnswer, List<RosterSwapResponse> sent) {}

    /** 게시된 칸 하나 — 날과 근무. 사람은 요청이 정한다(from은 나, to는 상대). */
    public record CellRef(LocalDate date, String shiftId) {}

    /**
     * 물을 사람이 없는 근무에서 모임장에게 알린 결과 — 화면은 둘 다 "알렸어요"를 그린다.
     *
     * @param alertedAt 처음 알린 때
     * @param alreadyAlerted 이번이 아니라 전에 이미 알렸다 — 알림은 다시 가지 않았다
     */
    public record SwapOwnerAlertResponse(Instant alertedAt, boolean alreadyAlerted) {}

    /** @param forced 조건을 어기는 것을 알고 승인한다("조건 무시하고 승인", Q3). 어기지 않으면 보지 않는다 */
    public record ApproveRequest(Boolean forced) {}

    // ---- 응답 ----

    /**
     * 칸 하나.
     *
     * @param positionId 포지션 없는 근무 규칙이면 비어 있다
     * @param startAt 근무 시작 — 근무표 시간대의 벽시계를 순간으로
     */
    public record SwapCellBody(
            UUID userId,
            LocalDate date,
            String shiftId,
            String shiftCode,
            String shiftName,
            String positionId,
            String positionName,
            OffsetDateTime startAt,
            OffsetDateTime endAt) {

        static SwapCellBody of(Roster roster, UUID userId, LocalDate date, String shiftId, String positionId) {
            ShiftType shift = roster.rules().shift(shiftId);
            return new SwapCellBody(
                    userId,
                    date,
                    shiftId,
                    shift.code(),
                    shift.name(),
                    positionId,
                    roster.rules().position(positionId).map(Position::name).orElse(null),
                    shift.startOn(date).atZone(roster.timezone()).toOffsetDateTime(),
                    shift.endOn(date).atZone(roster.timezone()).toOffsetDateTime());
        }

        /** @param accounts 칸 주인(근무 멤버 번호)을 회원 번호로 옮기는 짝 */
        static SwapCellBody of(Roster roster, RosterAssignment cell, MemberAccounts accounts) {
            return cell == null
                    ? null
                    : of(roster, accounts.userIdOf(cell.memberId()), cell.date(), cell.shiftId(), cell.positionId());
        }
    }

    /**
     * 바꾼 뒤 그 사람의 그날 근무.
     *
     * @param workDays 이 근무표에서 근무하는 날 수 — "맡으면 12월 근무 18일"
     * @param consecutiveDays 그날이 든 연속 근무의 길이(같은 모임의 게시된 앞뒤 근무표까지). 그날 쉬면 0
     * @param weekDays 그날이 든 주(월~일)의 근무 날 수
     */
    public record ShiftLoadBody(int workDays, int consecutiveDays, int weekDays) {

        static ShiftLoadBody from(ShiftLoad load) {
            return load == null ? null : new ShiftLoadBody(load.workDays(), load.consecutiveDays(), load.weekDays());
        }
    }

    /**
     * 내 근무 하나를 바꿀 후보.
     *
     * @param deadline 이 근무를 바꿀 수 있는 때 — "12월 11일(금) 07:00까지 바꿀 수 있어요."
     * @param candidates 고를 수 있는 것 먼저(근무 수가 적은 사람부터), 그다음 고를 수 없는 것
     * @param ownerAlertedAt OPEN_CALL에서 물을 사람이 없어 이 근무로 모임장에게 알린 때("알렸어요"). 알리지 않았으면 빠진다
     */
    public record SwapCandidatesResponse(
            SwapKind kind,
            SwapCellBody from,
            Instant deadline,
            List<SwapCandidateBody> candidates,
            @JsonInclude(JsonInclude.Include.NON_NULL) Instant ownerAlertedAt) {

        static SwapCandidatesResponse from(SwapCandidates found, RosterPeople people) {
            Roster roster = found.roster();
            List<SwapCandidateBody> candidates = found.candidates().stream()
                    .map(candidate -> SwapCandidateBody.from(candidate, roster, found.accounts(), people))
                    .toList();
            return new SwapCandidatesResponse(
                    found.kind(),
                    SwapCellBody.of(roster, found.from(), found.accounts()),
                    found.deadline(),
                    candidates,
                    found.ownerAlertedAt());
        }
    }

    /**
     * 후보 하나.
     *
     * @param to 맞교환이면 상대의 칸. 넘기기·대신할 사람 찾기는 비어 있다(그날 쉬는 사람)
     * @param selectable 고를 수 있다. 거짓이면 회색 + {@code reason}
     * @param reason POSITION_NOT_ALLOWED("바리스타 아님") · UNAVAILABLE("그날 안 돼요") · BREAKS_CONDITIONS(violations) ·
     *     SHIFT_BUSY(상대 근무에 진행 중인 바꾸기)
     * @param violations 바꾸면 새로 생기는 반드시 지킬 조건의 어김 — 누가(userIds) 무엇을(kind) 얼마나(limit·actual)
     * @param load 바꾼 뒤 이 사람의 그날 근무
     */
    public record SwapCandidateBody(
            UUID userId,
            String name,
            String photoUrl,
            SwapCellBody to,
            boolean selectable,
            SwapCandidate.Reason reason,
            List<ViolationBody> violations,
            ShiftLoadBody load) {

        static SwapCandidateBody from(
                SwapCandidate candidate, Roster roster, MemberAccounts accounts, RosterPeople people) {
            return new SwapCandidateBody(
                    candidate.userId(),
                    people.name(candidate.userId()),
                    people.photo(candidate.userId()),
                    SwapCellBody.of(roster, candidate.to(), accounts),
                    candidate.selectable(),
                    candidate.reason(),
                    candidate.violations().stream()
                            .map(violation -> ViolationBody.from(violation, accounts))
                            .toList(),
                    ShiftLoadBody.from(candidate.load()));
        }
    }

    /**
     * 근무 바꾸기 요청 하나.
     *
     * @param status PENDING_ACCEPT · PENDING_APPROVAL · APPLIED · DECLINED · REJECTED · CANCELLED · EXPIRED · STALE
     * @param target 상대. 대신할 사람 찾기는 맡은 사람이 생기기 전까지 비어 있다
     * @param message 하고 싶은 말
     * @param deadline 이때까지 답이 없으면 요청이 닫힌다
     * @param ownerApproval 상대가 수락한 뒤 모임장이 승인해야 바뀐다(요청을 만들 때의 근무표 설정)
     * @param forced 모임장이 조건을 어기는 것을 알고 승인했다
     * @param draftKept 모임장에게만 — 반영할 때 초안의 같은 칸을 이미 다르게 고쳐 초안을 그대로 뒀다("근무 바꾸기가 반영됐는데 초안의 같은
     *     칸은 그대로 뒀어요")
     * @param cells 걸린 칸(바꾸기 전) — FROM은 요청한 사람의 칸, TO는 맞교환 상대의 칸
     * @param check 열린 요청을 지금 게시본으로 다시 센 것. 닫혔거나 게시본과 더는 맞지 않으면 비어 있다. 아직 아무도 맡지 않은 대신할 사람
     *     찾기는 물은 사람에게만 — 그 사람이 맡는다고 센 것(target이 그 사람)
     * @param invitees 대신할 사람 찾기의 물은 사람과 답 — 요청한 사람·모임장에게는 모두("3명에게 물어봤어요"), 물은 사람에게는 자기 한 줄. 다른
     *     종류는 빠진다
     * @param ownerAlertedAt 대신할 사람 찾기에서 요청한 사람이 모임장에게 알린 때 — 요청한 사람·모임장에게만, 알렸을 때만
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RosterSwapResponse(
            UUID id,
            UUID rosterId,
            UUID teamId,
            String rosterTitle,
            SwapKind kind,
            SwapStatus status,
            RosterPersonBody requester,
            RosterPersonBody target,
            String message,
            Instant deadline,
            boolean ownerApproval,
            boolean forced,
            Boolean draftKept,
            Integer appliedRevision,
            Instant createdAt,
            Instant acceptedAt,
            Instant decidedAt,
            List<SwapCellRow> cells,
            SwapCheckBody check,
            List<SwapInviteeBody> invitees,
            Instant ownerAlertedAt) {

        static RosterSwapResponse from(SwapView view, RosterPeople people, UUID viewerId) {
            RosterSwap swap = view.swap();
            Roster roster = view.roster();
            return new RosterSwapResponse(
                    swap.id(),
                    roster.id(),
                    roster.teamId(),
                    roster.title(),
                    swap.kind(),
                    swap.status(),
                    person(swap.requesterId(), people),
                    swap.targetId() == null ? null : person(swap.targetId(), people),
                    swap.message(),
                    swap.deadline(),
                    swap.ownerApproval(),
                    swap.forced(),
                    view.viewerIsOwner() ? swap.draftKept() : null,
                    swap.appliedRevision(),
                    swap.createdAt(),
                    swap.acceptedAt(),
                    swap.decidedAt(),
                    swap.cells().stream()
                            .map(cell -> SwapCellRow.from(roster, swap, cell))
                            .toList(),
                    SwapCheckBody.from(view.check()),
                    swap.kind() == SwapKind.OPEN_CALL
                            ? view.invitees().stream()
                                    .map(invitee -> SwapInviteeBody.from(invitee, people))
                                    .toList()
                            : null,
                    view.viewerIsOwner() || viewerId.equals(swap.requesterId()) ? swap.ownerAlertedAt() : null);
        }

        /** 파기된 사람(요청한 사람 SET NULL)은 칸을 그대로 두고 비운다 — 응답 모양은 같다. */
        private static RosterPersonBody person(UUID userId, RosterPeople people) {
            if (userId == null) {
                return new RosterPersonBody(null, null, null, false);
            }
            return new RosterPersonBody(userId, people.name(userId), people.photo(userId), people.blocked(userId));
        }
    }

    /**
     * 대신할 사람 찾기의 물은 사람 하나.
     *
     * @param answer NONE("아직") · DECLINED("어려워요"). 맡은 사람은 요청의 target이다
     * @param answeredAt "어려워요"라고 답한 때
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SwapInviteeBody(
            UUID userId, String name, String photoUrl, boolean blocked, SwapInvitee.Answer answer, Instant answeredAt) {

        static SwapInviteeBody from(SwapInvitee invitee, RosterPeople people) {
            return new SwapInviteeBody(
                    invitee.userId(),
                    people.name(invitee.userId()),
                    people.photo(invitee.userId()),
                    people.blocked(invitee.userId()),
                    invitee.answer(),
                    invitee.answeredAt());
        }
    }

    /** 걸린 칸 하나 — 바꾸기 전. */
    public record SwapCellRow(SwapCell.Side side, SwapCellBody cell) {

        /** 칸 주인은 그 쪽의 사람(회원 번호, {@link RosterSwap#ownerOf})이다 — 칸 자체는 근무 멤버 번호로 든다. */
        static SwapCellRow from(Roster roster, RosterSwap swap, SwapCell cell) {
            return new SwapCellRow(
                    cell.side(),
                    SwapCellBody.of(roster, swap.ownerOf(cell), cell.date(), cell.shiftId(), cell.positionId()));
        }
    }

    /**
     * 바꾼 뒤 모양.
     *
     * @param violations 새로 생기는 반드시 지킬 조건의 어김. 비면 "조건 모두 지켜요" — 있으면 멤버는 수락할 수 없고 모임장은 "조건 무시하고
     *     승인"만
     * @param requester 요청한 사람의 바꾼 뒤 근무 — 맞교환은 받을 칸의 날, 넘기기는 내놓는 날(그날 쉰다)
     * @param target 상대의 바꾼 뒤 근무 — 받을 칸의 날
     */
    public record SwapCheckBody(List<ViolationBody> violations, ShiftLoadBody requester, ShiftLoadBody target) {

        static SwapCheckBody from(SwapView.Check check) {
            return check == null
                    ? null
                    : new SwapCheckBody(
                            check.violations().stream()
                                    .map(violation -> ViolationBody.from(violation, check.accounts()))
                                    .toList(),
                            ShiftLoadBody.from(check.requester()),
                            ShiftLoadBody.from(check.target()));
        }
    }
}
