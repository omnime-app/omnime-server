package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.spec.RosterSolveApiSpec;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCharacter;
import com.jaeychoi.omnime.domain.roster.solve.ChooseRosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.ConflictCondition;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRunNotFoundException;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.SlotShortage;
import com.jaeychoi.omnime.domain.roster.solve.SolveConflict;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.solve.SolveRelax;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.ViewRosterSolve;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 계산 — 계산 시작(대안 다섯·빈 칸만 채우기·WHAT_IF), 계산 상태, 대안 미리 보기, 고르기, 빈 칸만 채우기의 적용·되돌리기(화면 4·4-1·5절).
 * 모두 모임장만이다. 계산은 요청 안에서 돌지 않는다 — 202로 계산 id를 돌려주고 워커가 푼다. 화면을 떠나도 계산은 이어지고 끝나면 알림이 간다.
 */
@RequiredArgsConstructor
@RestController
public class RosterSolveController implements RosterSolveApiSpec {

    private final StartRosterSolve startRosterSolve;
    private final ViewRosterSolve viewRosterSolve;
    private final ChooseRosterCandidate chooseRosterCandidate;
    private final TeamLookups lookups;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/rosters/{rosterId}/solve-runs")
    public ResponseEntity<SolveRunCreated> startSolveRun(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestBody SolveRunRequest request) {
        SolveRunRequest body = request == null ? new SolveRunRequest(null, null, null, null, null, null) : request;
        RosterSolveRun run = startRosterSolve.start(AuthenticatedUserId.of(accessToken), rosterId, body.toCommand());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new SolveRunCreated(run.id(), run.status()));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/solve-runs/latest")
    public SolveRunResponse latestSolveRun(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @RequestParam(required = false) SolveKind kind) {
        return viewRosterSolve
                .latest(AuthenticatedUserId.of(accessToken), rosterId, kind == null ? SolveKind.FULL : kind)
                .map(SolveRunResponse::from)
                .orElseThrow(() -> new RosterSolveRunNotFoundException(rosterId));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/solve-runs/{runId}")
    public SolveRunResponse getSolveRun(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID runId) {
        return SolveRunResponse.from(viewRosterSolve.run(AuthenticatedUserId.of(accessToken), rosterId, runId));
    }

    @Override
    @GetMapping("/v1/rosters/{rosterId}/candidates/{candidateId}")
    public CandidateResponse getCandidate(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID candidateId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ViewRosterSolve.CandidateView view = viewRosterSolve.candidate(userId, rosterId, candidateId);
        List<UUID> ids = view.members().stream()
                .map(member -> view.accounts().userIdOf(member.memberId()))
                .filter(id -> !view.accounts().isGuest(id))
                .toList();
        Map<UUID, String> names = view.accounts().withGuestNames(lookups.namesOf(ids));
        Map<UUID, String> photos = lookups.photosOf(ids);
        PeopleLens mine = lenses.of(userId);
        return CandidateResponse.from(view, names, photos, mine);
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/candidates/{candidateId}/choose")
    public RosterResponse chooseCandidate(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID rosterId,
            @PathVariable UUID candidateId,
            @RequestBody(required = false) ChooseRequest request) {
        boolean discard = request != null && Boolean.TRUE.equals(request.discardEdits());
        return ownerView(
                chooseRosterCandidate.choose(AuthenticatedUserId.of(accessToken), rosterId, candidateId, discard));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/candidates/{candidateId}/apply-fill")
    public RosterResponse applyFill(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID candidateId) {
        return ownerView(chooseRosterCandidate.applyFill(AuthenticatedUserId.of(accessToken), rosterId, candidateId));
    }

    @Override
    @PostMapping("/v1/rosters/{rosterId}/candidates/{candidateId}/undo-fill")
    public RosterResponse undoFill(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID rosterId, @PathVariable UUID candidateId) {
        return ownerView(chooseRosterCandidate.undoFill(AuthenticatedUserId.of(accessToken), rosterId, candidateId));
    }

    /** 게시 전 근무표는 모임장만 본다 — 이름을 가리지 않는다. */
    private RosterResponse ownerView(RosterSnapshot snapshot) {
        return RosterResponse.from(snapshot, RosterPeople.of(lookups, snapshot.accounts(), PeopleLens.NONE));
    }

    // ---- 요청 ----

    /**
     * 계산 시작.
     *
     * @param kind FULL(대안 다섯) · FILL(빈 칸만 채우기) · WHAT_IF(하나를 풀면 되는지)
     * @param keepManual 직접 고친 칸 남기기(기본 켬) — FULL·WHAT_IF
     * @param allowShortCells 부족한 칸은 비워 두고 만들기(화면 4-1 ②)
     * @param relax 이 계산에서만 풀어 볼 조건 — WHAT_IF는 반드시, FULL은 골라서("만들 수 있어요" 뒤 같은 relax로), FILL은 받지 않는다. 근무표의
     *     규칙은 바뀌지 않는다
     * @param seedOffset "다른 대안 5개 더 보기"마다 하나씩(기본 0)
     * @param timeLimitSeconds 대안 하나당 시간 상한(기본 10, 최대 60 — "더 오래 찾아보기")
     */
    public record SolveRunRequest(
            SolveKind kind,
            Boolean keepManual,
            Boolean allowShortCells,
            RelaxBody relax,
            Integer seedOffset,
            Integer timeLimitSeconds) {

        StartRosterSolve.Command toCommand() {
            return new StartRosterSolve.Command(
                    kind,
                    keepManual,
                    allowShortCells,
                    relax == null ? null : new SolveRelax(relax.conditionType(), relax.value()),
                    seedOffset,
                    timeLimitSeconds);
        }
    }

    /** @param value 바꿀 값. 비면 그 조건을 끈다 */
    public record RelaxBody(ConditionType conditionType, Integer value) {

        static RelaxBody from(SolveRelax relax) {
            return relax == null ? null : new RelaxBody(relax.conditionType(), relax.value());
        }
    }

    /** @param discardEdits 다듬기에서 직접 고친 칸이 사라져도 고른다(409 ROSTER_DRAFT_HAS_EDITS를 본 뒤) */
    public record ChooseRequest(Boolean discardEdits) {}

    // ---- 응답 ----

    public record SolveRunCreated(UUID runId, RunStatus status) {}

    /**
     * 계산 하나.
     *
     * @param outcome 끝났을 때 — FOUND · PROVEN_IMPOSSIBLE · TIMED_OUT · SHORTAGE
     * @param candidates 끝난 대안 다섯·빈 칸만 채우기의 대안(없으면 빈 목록). WHAT_IF·끝나기 전에는 없다
     * @param conflict PROVEN_IMPOSSIBLE일 때 부딪힌 조건
     * @param shortages SHORTAGE일 때 부족한 칸
     * @param feasible WHAT_IF의 답. 시간 안에 못 가렸으면 없다
     * @param failure FAILED일 때 화면에 보일 말
     * @param seedOffset 요청한 seed("다른 대안 5개 더 보기"는 이것 + 1로)
     * @param timeLimitSeconds 대안 하나당 시간 상한
     * @param relaxed 이 계산이 푼 조건. 없으면 없다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SolveRunResponse(
            UUID runId,
            SolveKind kind,
            RunStatus status,
            int seedOffset,
            int timeLimitSeconds,
            RelaxBody relaxed,
            SolveOutcome outcome,
            Long elapsedMs,
            List<CandidateSummary> candidates,
            ConflictBody conflict,
            List<ShortageBody> shortages,
            Boolean feasible,
            String failure) {

        static SolveRunResponse from(ViewRosterSolve.RunView view) {
            RosterSolveRun run = view.run();
            boolean done = run.status() == RunStatus.DONE;
            return new SolveRunResponse(
                    run.id(),
                    run.kind(),
                    run.status(),
                    run.options().seedOffset(),
                    run.options().timeLimitSeconds(),
                    RelaxBody.from(run.options().relax()),
                    run.outcome(),
                    run.elapsedMs(),
                    done && run.kind() != SolveKind.WHAT_IF
                            ? view.candidates().stream()
                                    .map(candidate -> CandidateSummary.from(
                                            candidate, run.options().relax()))
                                    .toList()
                            : null,
                    ConflictBody.from(run.conflict()),
                    run.outcome() == SolveOutcome.SHORTAGE
                            ? run.shortages().stream()
                                    .map(shortage -> ShortageBody.from(shortage, view.accounts()))
                                    .toList()
                            : null,
                    run.feasible(),
                    run.failure());
        }
    }

    /**
     * 대안의 숫자(화면 4절).
     *
     * @param character 성격. 빈 칸만 채우기·조건에 가장 부합한 근무표(시간 초과)는 null
     * @param violations 다듬기 경고가 될 수 — 찾은 대안이면 0, 조건에 가장 부합한 근무표면 "어긴 칸 N개"
     * @param relaxed 이 대안을 만든 계산이 푼 조건 — 고르면 그 조건을 푼 근무표를 고르는 것이다(근무표 규칙은 그대로라 다듬기에서 그 조건의
     *     어김이 경고로 보인다). 없으면 없다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CandidateSummary(
            UUID candidateId,
            CandidateCharacter character,
            int requestsMetPercent,
            int countSpread,
            int weekendSpread,
            int maxConsecutive,
            int violations,
            RelaxBody relaxed) {

        static CandidateSummary from(RosterCandidate candidate, SolveRelax relax) {
            return new CandidateSummary(
                    candidate.id(),
                    candidate.character(),
                    candidate.scores().requestsMetPercent(),
                    candidate.scores().countSpread(),
                    candidate.scores().weekendSpread(),
                    candidate.scores().maxConsecutive(),
                    candidate.scores().violations(),
                    RelaxBody.from(relax));
        }
    }

    /** @param summary "아래 조건을 모두 지키면 12월 나이트를 모두 채울 수 없어요." */
    public record ConflictBody(List<ConflictConditionBody> conditions, String summary) {

        static ConflictBody from(SolveConflict conflict) {
            return conflict == null
                    ? null
                    : new ConflictBody(
                            conflict.conditions().stream()
                                    .map(ConflictConditionBody::from)
                                    .toList(),
                            conflict.summary());
        }
    }

    /**
     * @param type 근무 조건 종류(WHAT_IF의 relax.conditionType으로 그대로 보낼 수 있다) 또는 CAPABLE_MEMBERS · MEMBER_WEEKLY_MAX ·
     *     PAIR_TOGETHER · PAIR_APART · FIXED_CELLS
     * @param relaxable WHAT_IF·FULL의 relax로 보낼 수 있는 근무 조건이다
     * @param suggestedValue 서버가 고른 풀어 볼 값(예: 한 달 최대 야간 14 → 16) — relax {conditionType: type, value: suggestedValue}로
     *     보낸다. 값이 없는 조건(끄는 것이 푸는 것)이거나 더 풀 수 없으면 없다
     */
    public record ConflictConditionBody(
            String type, Integer value, String label, boolean relaxable, Integer suggestedValue) {

        static ConflictConditionBody from(ConflictCondition condition) {
            return new ConflictConditionBody(
                    condition.type(),
                    condition.value(),
                    condition.label(),
                    condition.relaxable(),
                    condition.suggestedValue());
        }
    }

    /** @param unavailableUserIds 그 포지션을 할 수 있는데 그날 "안 돼요"를 낸 근무할 멤버 — 다시 묻기의 대상 */
    public record ShortageBody(
            LocalDate date,
            String shiftId,
            String positionId,
            int needed,
            int available,
            List<UUID> unavailableUserIds) {

        /** @param accounts 사람(근무 멤버 번호)을 회원 번호로 옮기는 짝 */
        static ShortageBody from(SlotShortage shortage, MemberAccounts accounts) {
            return new ShortageBody(
                    shortage.date(),
                    shortage.shiftId(),
                    shortage.positionId(),
                    shortage.needed(),
                    shortage.available(),
                    accounts.userIdsOf(shortage.unavailableMemberIds()));
        }
    }

    /**
     * 대안 미리 보기.
     *
     * @param differsFrom 다른 칸 — 대안 다섯이면 같은 계산의 1번 대안과, 빈 칸만 채우기면 지금 다듬기와 근무·포지션이 다른 사람 × 날
     * @param changes 빈 칸만 채우기가 사람마다 바꾸는 날 수("나 2칸 · 하은 9칸이 바뀌어요"). 대안 다섯이면 없다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CandidateResponse(
            CandidateSummary summary,
            SolveKind kind,
            List<CellBody> assignments,
            List<MemberSummaryBody> perMember,
            List<MemberDayBody> differsFrom,
            List<ChangeBody> changes) {

        static CandidateResponse from(
                ViewRosterSolve.CandidateView view,
                Map<UUID, String> names,
                Map<UUID, String> photos,
                PeopleLens lens) {
            return new CandidateResponse(
                    CandidateSummary.from(view.candidate(), view.relax()),
                    view.kind(),
                    view.candidate().cells().stream()
                            .map(cell -> CellBody.from(cell, view.accounts()))
                            .toList(),
                    view.members().stream()
                            .map(member -> MemberSummaryBody.from(member, view.accounts(), names, photos, lens))
                            .toList(),
                    view.differsFrom().stream()
                            .map(day -> MemberDayBody.from(day, view.accounts()))
                            .toList(),
                    view.kind() == SolveKind.FILL
                            ? view.changes().entrySet().stream()
                                    .map(entry ->
                                            new ChangeBody(view.accounts().userIdOf(entry.getKey()), entry.getValue()))
                                    .toList()
                            : null);
        }
    }

    /**
     * @param userId 칸 주인 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 칸 주인의 근무 멤버 번호
     * @param guest 임시 멤버의 칸이다
     */
    public record CellBody(
            UUID userId, LocalDate date, String shiftId, String positionId, UUID memberId, boolean guest) {

        static CellBody from(CandidateCell cell, MemberAccounts accounts) {
            UUID userId = accounts.userIdOf(cell.memberId());
            return new CellBody(
                    userId, cell.date(), cell.shiftId(), cell.positionId(), cell.memberId(), accounts.isGuest(userId));
        }
    }

    /**
     * 사람 한 줄 — 모임장이 보므로 이름을 가리지 않는다(차단 관계여도 근무를 짠다).
     *
     * @param blocked 모임장이 차단한 사람이다
     * @param offWishMissed 못 들어준 휴무 희망 수("쉬고 싶은 날 1번 못 들어줌")
     * @param shiftWishMissed 못 들어준 원해요 수
     * @param unsubmitted 신청을 보내지 않았다(모든 날 괜찮음으로 봤다) — "미신청"
     * @param userId 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호
     * @param memberId 근무 멤버 번호
     * @param guest 임시 멤버다 — 이름은 근무표의 이름이고 사진·차단이 없다
     */
    public record MemberSummaryBody(
            UUID userId,
            String name,
            String photoUrl,
            boolean blocked,
            int workDays,
            int requestsMet,
            int requestsTotal,
            int unmetCount,
            int offWishMissed,
            int shiftWishMissed,
            boolean unsubmitted,
            UUID memberId,
            boolean guest) {

        static MemberSummaryBody from(
                ViewRosterSolve.MemberSummary member,
                MemberAccounts accounts,
                Map<UUID, String> names,
                Map<UUID, String> photos,
                PeopleLens lens) {
            UUID userId = accounts.userIdOf(member.memberId());
            boolean guest = accounts.isGuest(userId);
            return new MemberSummaryBody(
                    userId,
                    names.get(userId),
                    guest ? null : PeoplePhotos.urlOf(photos, userId),
                    !guest && lens.blocked(userId),
                    member.workDays(),
                    member.requestsMet(),
                    member.requestsTotal(),
                    member.unmetCount(),
                    member.offWishMissed(),
                    member.shiftWishMissed(),
                    member.unsubmitted(),
                    member.memberId(),
                    guest);
        }
    }

    public record MemberDayBody(UUID userId, LocalDate date) {

        static MemberDayBody from(MemberDay day, MemberAccounts accounts) {
            return new MemberDayBody(accounts.userIdOf(day.memberId()), day.date());
        }
    }

    /** @param changedCells 지금 다듬기와 다른 칸 수(사람 × 날) */
    public record ChangeBody(UUID userId, int changedCells) {}
}
