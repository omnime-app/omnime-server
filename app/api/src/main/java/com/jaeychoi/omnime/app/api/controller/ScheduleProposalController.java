package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.AcceptEditedProposal;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup.Provenance;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.app.api.config.TeamProposalDecisions;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CourseStopRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleProposalApiSpec;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalAcceptResult;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.course.CourseRevision;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/** AI Inbox. AI가 찾아낸 일정 제안을 사용자가 확인해 확정하거나 버린다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedule-proposals")
public class ScheduleProposalController implements ScheduleProposalApiSpec {

    private final ListScheduleProposals listScheduleProposals;
    private final AcceptScheduleProposal acceptScheduleProposal;
    private final RejectScheduleProposal rejectScheduleProposal;
    private final GetSchedule getSchedule;
    private final InterpretationProvenanceLookup provenance;
    private final ProposalTargetCandidateLookup targetCandidates;
    private final ProposalRequestLookup requests;
    private final ProposalCategoryRecommender categoryRecommender;
    private final UndoScheduleProposal undoScheduleProposal;
    private final ListScheduleOccurrences listScheduleOccurrences;
    private final AcceptEditedProposal acceptEditedProposal;
    /** 고쳐서 추가할 때의 메모 길이 — 일정 만들기와 같은 요금제 한도다. */
    private final ScheduleNotes scheduleNotes;
    /** 확인을 기다리는 목록에는 내가 멤버인 진행 중 모임의 제안도 함께 싣는다(2026-10-05). */
    private final TeamProposalDecisions teamProposals;

    /** AI 대화에서 모임을 골라 요청한 제안의 모임 꼬리표. */
    private final AskedTeamTags askedTeamTags;

    private final InviteCards inviteCards;
    /** 고쳐서 반영 — 일정 수정({@code PATCH /v1/schedules/{id}})과 같은 길로 적는다. */
    private final VisibleTextGuard guard;

    private final ResolveScheduleAccess scheduleAccess;
    private final UpdateSharedSchedule updateSharedSchedule;

    @Override
    @GetMapping
    public List<ScheduleProposalResponse> list(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(defaultValue = "PENDING") ProposalStatus status) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<ScheduleProposal> found = listScheduleProposals.list(userId, status);
        // 근거 자산은 목록 전체분을 한 번에 읽는다. 사진 한 장에서 나온 다섯 건이 질의 다섯 개가
        // 되지 않게 하려는 것이다.
        Map<UUID, List<Asset>> sourceAssets = provenance.assetsByProposal(userId, found);
        // 고를 후보·대상도 목록 전체분을 한 번에 읽는다. 이유는 근거 자산과 같다.
        Map<UUID, Targets> targets = targetCandidates.targetsByProposal(userId, found);
        // 요청 상태도 목록 전체분을 한 번에 읽는다. 제안마다 "이미 다시 보냈나"를 물으면 인박스 한 번이
        // N+1이 된다 — 근거 자산·후보와 같은 이유다.
        Map<UUID, ProposalRequestState> requestStates = requests.requestStatesByProposal(userId, found);
        // 추천도 목록 전체분을 한 번에 고른다. 종류 목록과 개수를 제안마다 다시 읽으면 화면 한 번에
        // 질의가 마흔 번 난다 — 근거 자산·후보·요청 상태와 같은 이유다.
        Map<UUID, UUID> recommended = categoryRecommender.byProposal(userId, found);
        // AI 대화에서 모임을 골라 요청한 제안은 개인 목록에 있지만 모임 제안 카드로 그려야 한다.
        Map<UUID, TeamTagResponse> askedTeams = askedTeamTags.of(userId, found);
        Set<UUID> recalled = new java.util.HashSet<>(askedTeamTags.recalled(userId, found));
        recalled.addAll(inviteCards.recalled(userId, found));
        // 참여 답 카드가 가리키는 참여 요청(제목·때·모임).
        Map<UUID, List<ScheduleProposalResponse.InviteRefResponse>> invites = inviteCards.of(userId, found);
        List<ScheduleProposalResponse> personal = found.stream()
                .filter(proposal -> !recalled.contains(proposal.id()))
                .map(proposal -> ScheduleProposalResponse.from(
                        proposal,
                        sourceAssets.getOrDefault(proposal.id(), List.of()),
                        targets.getOrDefault(proposal.id(), Targets.NONE),
                        requestStates.get(proposal.id()),
                        null,
                        recommended.get(proposal.id()),
                        askedTeams.get(proposal.id()),
                        invites.get(proposal.id())))
                .toList();
        if (status != ProposalStatus.PENDING) {
            return personal;
        }
        return withTeamProposals(userId, personal);
    }

    /**
     * 확인을 기다리는 목록에 내가 멤버인 진행 중 모임의 제안을 섞는다. 모임 제안은 메신저 방에서 온 새 일정이라 근거 사진·대상·다시
     * 보내기·추천 종류가 없다. 차례는 만든 차례(id가 UUIDv7)로 새것부터다.
     */
    private List<ScheduleProposalResponse> withTeamProposals(UUID userId, List<ScheduleProposalResponse> personal) {
        Map<UUID, TeamCard> teams = teamProposals.activeTeamsOf(userId);
        if (teams.isEmpty()) {
            return personal;
        }
        List<ScheduleProposalResponse> merged = new ArrayList<>(personal);
        teamProposals.pendingOf(teams.keySet()).forEach(proposal -> {
            TeamCard card = teams.get(proposal.team().teamId());
            merged.add(ScheduleProposalResponse.from(
                    proposal,
                    List.of(),
                    Targets.NONE,
                    null,
                    null,
                    null,
                    new TeamTagResponse(card.teamId(), card.name(), card.color())));
        });
        merged.sort(Comparator.comparing(ScheduleProposalResponse::id).reversed());
        return merged;
    }

    @Override
    @PostMapping("/{id}/accept")
    public ScheduleProposalAcceptResponse accept(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestBody(required = false) AcceptScheduleProposalRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleProposalAcceptResult result = acceptScheduleProposal.accept(userId, id, choicesOf(request));
        // 수락 응답은 확정된 일정들이고, 그 일정도 자기가 무엇에서 나왔는지를 함께 든다 — 수락 직후
        // 화면에서 원본 사진을 그대로 보여 줄 수 있어야 한다.
        //
        // **취소가 반영된 일정은 여기 없다.** 방금 지운 것을 다시 읽어 404를 내면 성공한 요청이
        // 실패로 보인다 — 일정은 사라졌는데 화면에는 오류가 떴다. 없는 것은 건너뛴다.
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        List<ScheduleResponse> schedules = responsesOf(userId, result.appliedScheduleIds(), origin);
        return new ScheduleProposalAcceptResponse(
                schedules,
                result.failures().stream()
                        .map(failure -> new FailedTargetResponse(failure.scheduleId(), failure.reason()))
                        .toList());
    }

    /**
     * 새 일정 제안을 사용자가 만들기 화면에서 고친 모양으로 수락한다. 본문은 일정 만들기({@code POST /v1/schedules})와 같다 — 앱이
     * 같은 화면에서 같은 본문을 만든다. 캘린더 동기화 표시는 받지 않는다(사람이 저장한 것이다).
     */
    @Override
    @PostMapping("/{id}/accept-edited")
    public ScheduleProposalAcceptResponse acceptEdited(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ScheduleController.CreateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        NewSchedule input = request.toNewSchedule(scheduleNotes.accepted(userId, request.description(), false));
        ScheduleProposalAcceptResult result =
                acceptEditedProposal.accept(userId, id, input, request.courseStopDrafts());
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        return new ScheduleProposalAcceptResponse(responsesOf(userId, result.appliedScheduleIds(), origin), List.of());
    }

    /**
     * 대상이 하나로 정해진 변경 제안을 사용자가 일정 수정 화면에서 고친 모양으로 수락한다(변경 카드의 "수정하기"). 본문과 적는 길은 일정
     * 수정({@code PATCH /v1/schedules/{id}})과 같다 — 함께 편집하는 일정·모임 일정도 앱의 수정과 같다. 제안이 말한 값은 쓰지 않는다(화면이
     * 이미 얹어 보냈다).
     */
    @Override
    @PostMapping("/{id}/accept-edited-change")
    public ScheduleProposalAcceptResponse acceptEditedChange(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ScheduleController.UpdateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleProposalAcceptResult result = acceptEditedProposal.acceptChange(userId, id, targetId -> {
            guard.requireScheduleTitle(userId, targetId, request.title());
            String description = request.description() == null
                    ? null
                    : scheduleNotes.accepted(
                            scheduleAccess.of(userId, targetId).ownerId(), request.description(), false);
            return updateSharedSchedule
                    .update(userId, targetId, request.toScheduleUpdate(description), request.version())
                    .id();
        });
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        return new ScheduleProposalAcceptResponse(responsesOf(userId, result.appliedScheduleIds(), origin), List.of());
    }

    /**
     * 대상이 하나로 정해진 하위 작업 제안({@code ADD_STEPS}·{@code EDIT_STEPS})을 사용자가 하위 작업 편집 화면에서 고친 모양으로 수락한다(카드의
     * "수정하기"). 본문과 적는 길은 하위 작업 저장({@code PUT /v1/schedules/{id}/steps})과 같다 — 목록을 통째로 바꾸고, 체크와 줄 id는
     * 제목을 따라 물려받는다. 제안이 말한 줄은 쓰지 않는다(화면이 얹어 보냈다).
     */
    @Override
    @PostMapping("/{id}/accept-edited-steps")
    public ScheduleProposalAcceptResponse acceptEditedSteps(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ScheduleController.ReplaceStepsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleProposalAcceptResult result = acceptEditedProposal.acceptSteps(userId, id, request.titles());
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        return new ScheduleProposalAcceptResponse(responsesOf(userId, result.appliedScheduleIds(), origin), List.of());
    }

    /**
     * 대상이 하나로 정해진 코스 고치기 제안({@code EDIT_COURSE})을 사용자가 코스 편집 화면에서 고친 모양으로 수락한다(카드의 "수정하기").
     * 화면에서 더한 곳·바꾼 곳·뺀 곳을 한 번에 보낸다 — 한 트랜잭션에 쓰고, 하나라도 어긋나면 아무것도 쓰지 않는다. 줄 하나의 규칙은 코스
     * 입력({@code POST /v1/schedules/{id}/course-stops}·{@code PUT …/course-stops/{stopId}})과 같다.
     */
    @Override
    @PostMapping("/{id}/accept-edited-course")
    public ScheduleProposalAcceptResponse acceptEditedCourse(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody AcceptEditedCourseRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ScheduleProposalAcceptResult result = acceptEditedProposal.acceptCourse(userId, id, request.toRevision());
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        return new ScheduleProposalAcceptResponse(responsesOf(userId, result.appliedScheduleIds(), origin), List.of());
    }

    /**
     * 제안으로 지운 일정을 되돌린다. 지움 표시를 지워 <b>같은 id로</b> 돌려준다 — 공유·모임·수정 기록이 붙은 채다. 외부 캘린더로
     * 내보내는 일은 앱의 동기화가 다시 한다. 하위 작업 제안이면 고치기 직전 목록으로 돌려놓고 그 일정을 돌려준다 — 그 뒤에 바뀌었으면 409
     * {@code STEPS_CHANGED}다.
     */
    @Override
    @PostMapping("/{id}/undo")
    public ScheduleProposalUndoResponse undo(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<UUID> restored = undoScheduleProposal.undo(userId, id);
        Provenance origin = provenance.ofInterpretation(userId, id).orElse(null);
        return new ScheduleProposalUndoResponse(responsesOf(userId, restored, origin));
    }

    /** 반영·되살린 일정들. 이번 회차만 바꿨을 수 있어 계열의 회차 예외를 함께 싣는다. 사라진 일정은 건너뛴다. */
    private List<ScheduleResponse> responsesOf(UUID userId, List<UUID> scheduleIds, Provenance origin) {
        List<Schedule> found = scheduleIds.stream()
                .flatMap(scheduleId -> getSchedule.findForUser(userId, scheduleId).stream())
                .toList();
        Map<UUID, OccurrenceOverrides> overrides = listScheduleOccurrences.overridesOf(found);
        return found.stream()
                .map(schedule -> ScheduleResponse.from(
                        schedule, origin, overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none())))
                .toList();
    }

    @Override
    @PostMapping("/{id}/reject")
    public ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        rejectScheduleProposal.reject(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 수락하며 고르는 카테고리와 미리 알림. 본문 자체가 선택이라 아무것도 고르지 않은 수락은 본문
     * 없이 온다 — 본문을 필수로 만들면 이미 나가 있는 클라이언트의 수락이 전부 깨진다.
     *
     * <p>{@code reminderMinutesBefore}는 시작 몇 분 전에 알릴지를 담은 목록이고, 0은 시작 시각이다.
     * 필드를 보내지 않은 예전 클라이언트는 알림 없는 일정을 만든다.
     *
     * <p>{@code targetScheduleIds}는 <b>서버가 대상을 정하지 못한 변경·취소·하위 작업</b>에서 사용자가 고른
     * 일정들이다. 여러 개를 고르면 전부에 같은 명령이 적용된다. 내민 후보이거나 사용자 본인의 쓰기
     * 가능한 일정이어야 하고, 그 밖의 id가 하나라도 섞이면 통째로 거절한다.
     *
     * <p>{@code targetScheduleId}는 그 단수판이고 <b>지금 사용자 폰에 깔린 빌드가 이것을 보낸다.</b>
     * 그래서 남겨 둔다 — 지우면 이미 나가 있는 클라이언트의 변경·취소 수락이 전부 "대상을 모른다"로
     * 거절된다. 앱이 복수 필드로 넘어가면 지운다. 둘 다 오면 복수 쪽을 쓴다.
     */
    public record AcceptScheduleProposalRequest(
            UUID categoryId,
            List<Integer> reminderMinutesBefore,
            UUID targetScheduleId,
            List<UUID> targetScheduleIds,
            /** 자리가 모자란 하위 작업 제안에서 사용자가 넣기로 고른 줄. 비었으면 내놓은 줄 전부다. */
            List<String> stepTitles,
            /**
             * 참이면 찾을 때와 지금 대상의 시각이 다를 때 반영하지 않고 409 {@code TARGET_CHANGED}로 알린다. 새 앱만
             * 보낸다 — 보내지 않으면(옛 앱) 지금처럼 반영된다. 사용자가 확인한 뒤에는 거짓(또는 생략)으로 다시 보낸다.
             */
            Boolean checkStale,
            /**
             * 반복 대상에 <b>이번 회차만</b>({@code THIS}) 반영할지 <b>모든 회차</b>({@code ALL})에 반영할지 — 카드에서 고른 것. 새
             * 앱(1.8.0~)만 보낸다. <b>없으면 ALL</b>이다(옛 앱의 카드는 "모든 회차가 함께 바뀌어요"를 보여 준다). 반복이 아닌 대상에는
             * 상관없고, 하위 작업 제안에는 쓰지 않는다.
             */
            OccurrenceScope occurrenceScope,
            /**
             * 서버가 회차를 고정하지 못한 대상(후보·검색에서 고른 일정)에 카드가 보여 준 회차의 원래 날짜. 키는 대상 일정 id,
             * 값은 {@code YYYY-MM-DD}다. 서버가 고정한 날짜와 다르면 409 {@code OCCURRENCE_MISMATCH}(제안은 대기 그대로).
             * 보내지 않으면 서버가 제안 조건의 기간 안 첫 회차, 없으면 지금 이후 다음 회차로 정한다.
             */
            Map<UUID, LocalDate> occurrenceDates,
            /**
             * 참여 답 카드에서 누른 답 — {@code JOIN}(참여)·{@code DECLINE}(불참). 카드가 미리 고른 답({@code inviteAnswer})과 달라도
             * 된다. 다른 카드에는 쓰지 않는다. 비어 있으면 미리 고른 답이고, 그것도 없거나 두 값이 아니면 400
             * {@code INVITE_ANSWER_MISSING}(제안은 대기 그대로).
             */
            String inviteAnswer) {

        /** 복수 필드가 있으면 그것, 없으면 단수 필드 하나, 둘 다 없으면 고르지 않은 것이다. */
        private List<UUID> chosenTargets() {
            if (targetScheduleIds != null && !targetScheduleIds.isEmpty()) {
                return targetScheduleIds;
            }
            return targetScheduleId == null ? List.of() : List.of(targetScheduleId);
        }
    }

    /**
     * 코스 편집 화면에서 저장한 고치기. 셋 다 비워도 된다(바꾼 것 없이 저장) — 그때도 제안은 고쳐서 받아들인 것으로 닫힌다.
     *
     * @param added 더한 곳. 기간 안의 날이어야 한다
     * @param changed 바꾼 곳 — 줄 id와 그 줄의 새 모습(통째). 날을 바꿀 때만 기간을 본다. 메모도 보낸 값으로 바뀐다
     * @param removed 뺀 곳의 줄 id
     */
    public record AcceptEditedCourseRequest(
            @Size(max = 100) List<@NotNull @Valid CourseStopRequest> added,
            @Size(max = 100) List<@NotNull @Valid CourseStopChangeRequest> changed,
            @Size(max = 100) List<@NotNull UUID> removed) {

        CourseRevision toRevision() {
            return new CourseRevision(
                    added == null
                            ? List.of()
                            : added.stream().map(CourseStopRequest::toDraft).toList(),
                    changed == null
                            ? List.of()
                            : changed.stream()
                                    .map(change -> new CourseRevision.Change(
                                            change.stopId(), change.stop().toDraft()))
                                    .toList(),
                    removed);
        }
    }

    /** 바꾼 곳 하나 — 줄 id와 새 모습. 새 모습의 모양은 코스 한 줄 고치기({@code PUT …/course-stops/{stopId}})의 본문과 같다. */
    public record CourseStopChangeRequest(@NotNull UUID stopId, @NotNull @Valid CourseStopRequest stop) {}

    /**
     * 수락의 결과. <b>일부만 반영될 수 있다</b> — 대상이 셋인 변경에서 한 건이 이미 지워져 있으면 나머지
     * 둘은 반영하고 그 하나만 {@code failures}에 담는다. 전부 실패하면 200이 아니라 오류가 나간다.
     */
    public record ScheduleProposalAcceptResponse(
            List<ScheduleResponse> schedules, List<FailedTargetResponse> failures) {}

    /** 되돌리기의 결과. 되살린 일정들이고, 지운 순서 그대로다. 지운 그 id다. */
    public record ScheduleProposalUndoResponse(List<ScheduleResponse> schedules) {}

    /** {@code reason}은 사용자에게 그대로 보여 줄 한 줄이다. 예외 이름이나 스택은 담지 않는다. */
    public record FailedTargetResponse(UUID scheduleId, String reason) {}

    private static ScheduleAcceptChoices choicesOf(AcceptScheduleProposalRequest request) {
        return request == null
                ? ScheduleAcceptChoices.none()
                : new ScheduleAcceptChoices(
                        request.categoryId(),
                        request.reminderMinutesBefore(),
                        request.chosenTargets(),
                        request.stepTitles(),
                        Boolean.TRUE.equals(request.checkStale()),
                        request.occurrenceScope(),
                        request.occurrenceDates(),
                        request.inviteAnswer());
    }
}
