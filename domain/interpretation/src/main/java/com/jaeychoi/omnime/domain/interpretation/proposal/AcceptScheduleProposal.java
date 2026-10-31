package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.InviteAnswerMissingException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotEditableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalOccurrenceMismatchException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotATodoException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetUnknownException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedules;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.EditedSteps;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.StepsUndo;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/** 제안을 수락해 확정 일정에 반영한다. 반영한 일정과 반영하지 못한 대상을 함께 돌려준다. */
@RequiredArgsConstructor
public class AcceptScheduleProposal {

    /** 대상이 이미 사라졌다. 없는 일정과 남의 일정을 가르지 않는 이유는 예외 쪽에 적어 뒀다. */
    private static final String TARGET_GONE = "이미 지워졌거나 찾을 수 없는 일정이에요.";

    /** 종일 일정에 분 단위 이동이 왔다. 옮길 시각이 없다. */
    private static final String ALL_DAY_TIME_SHIFT = "종일 일정은 시각을 옮길 수 없어요.";

    /** 이번 회차만 반영하려는데 어느 회차인지 모른다. */
    private static final String OCCURRENCE_UNKNOWN = "어느 회차인지 알 수 없어요.";

    /** 이번 회차만 반영하려는데 그 회차가 이미 지워졌다. */
    private static final String OCCURRENCE_GONE = "이미 지워진 회차예요.";

    /** 이번 회차만 바꾸는데 종류만 바꾸는 변경이다. */
    private static final String OCCURRENCE_CATEGORY = "종류는 회차마다 바꿀 수 없어요.";

    /** 그 밖의 이유. 무엇이 어긋났는지는 로그에 남고, 사용자에게는 무엇이 안 됐는지만 알린다. */
    private static final String NOT_APPLIED = "이 일정에는 반영하지 못했어요.";

    private final ScheduleProposalRepository proposals;
    private final ScheduleCategoryChecker categories;
    private final ConfirmedScheduleCreator schedules;
    private final ConfirmedScheduleMutator mutations;
    private final ScheduleStepsLookup steps;
    private final ChosenTargetLookup chosenTargets;
    private final TargetTimesLookup targetTimes;
    private final CancelledSchedules cancelledSchedules;
    private final UndoWindow undoWindow;
    /** 코스 고치기를 반영하기 직전의 코스를 읽는다. 되돌리기의 재료다. */
    private final ItineraryCourses courses;
    /** 하위 작업 고치기를 잠근 채로 반영하고 앞뒤를 남긴다. 되돌리기의 재료다(2026-10-29). */
    private final EditedSteps editedSteps;

    /** 코스를 모르는 조립(시험). 코스 고치기를 반영하기 직전의 코스를 남기지 못한다. */
    public AcceptScheduleProposal(
            ScheduleProposalRepository proposals,
            ScheduleCategoryChecker categories,
            ConfirmedScheduleCreator schedules,
            ConfirmedScheduleMutator mutations,
            ScheduleStepsLookup steps,
            ChosenTargetLookup chosenTargets,
            TargetTimesLookup targetTimes,
            CancelledSchedules cancelledSchedules,
            UndoWindow undoWindow) {
        this(
                proposals,
                categories,
                schedules,
                mutations,
                steps,
                chosenTargets,
                targetTimes,
                cancelledSchedules,
                undoWindow,
                ItineraryCourses.NONE);
    }

    /** 하위 작업의 앞뒤를 남기지 않는 조립(시험). 고치기 직전 목록만 남겨 하위 작업 고치기를 되돌릴 수 없다. */
    public AcceptScheduleProposal(
            ScheduleProposalRepository proposals,
            ScheduleCategoryChecker categories,
            ConfirmedScheduleCreator schedules,
            ConfirmedScheduleMutator mutations,
            ScheduleStepsLookup steps,
            ChosenTargetLookup chosenTargets,
            TargetTimesLookup targetTimes,
            CancelledSchedules cancelledSchedules,
            UndoWindow undoWindow,
            ItineraryCourses courses) {
        this(
                proposals,
                categories,
                schedules,
                mutations,
                steps,
                chosenTargets,
                targetTimes,
                cancelledSchedules,
                undoWindow,
                courses,
                EditedSteps.readingOnly(steps));
    }

    /**
     * {@code choices}는 사용자가 이 화면에서 고른 카테고리와 미리 알림이다. 아무것도 고르지 않은
     * 수락도 정상이므로 빈 선택은 그대로 통과한다.
     *
     * <p><b>선택은 생성에만 쓴다.</b> 변경·취소의 대상 일정에는 이미 카테고리와 알림이 붙어 있고,
     * 그것은 사용자가 그 일정을 만들 때 고른 것이다. 메시지 한 줄을 읽고 덮어쓸 이유가 없다.
     */
    public ScheduleProposalAcceptResult accept(UUID userId, UUID proposalId, ScheduleAcceptChoices choices) {
        ScheduleAcceptChoices chosen = choices == null ? ScheduleAcceptChoices.none() : choices;
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                // AI 대화에서 모임을 골라 요청한 제안은 모임 일정이 될 것이라 개인 경로로 넣지 않는다 — 모임 제안 경로가 받는다.
                .filter(found -> !found.ofTeam())
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));

        // 서버가 대상을 정하지 못했으면 사용자가 고른 것을 쓴다. 판정은 제안이 한다 — 서버가 이미 정한
        // 제안에 선택이 오면 거절하고(최근 기록에서 짚은 대상은 바꿀 수 있다), 내민 후보 밖의 일정은 **이 사용자의
        // 쓰기 가능한 일정일 때만** 받는다.
        List<UUID> picked = chosen.targetScheduleIds();
        ScheduleProposal targeted = proposal.targeting(picked, pickableOutsideOffer(proposal, picked))
                .choosingSteps(chosen.stepTitles());
        // 참여 답은 누른 버튼이 AI가 읽은 답을 대신한다. 둘 다 없으면(AI가 확신하지 못했고 버튼도 안 왔다) 무엇으로 답할지 모른다.
        if (targeted.type() == ProposalType.ANSWER_INVITE) {
            String answer = chosen.inviteAnswer() != null ? chosen.inviteAnswer() : targeted.inviteAnswer();
            if (!"JOIN".equals(answer) && !"DECLINE".equals(answer)) {
                throw new InviteAnswerMissingException(proposalId);
            }
            targeted = targeted.withInviteAnswer(answer);
        }

        // 변경·취소는 가리키는 일정이 있어야 반영할 수 있다. 막지 않으면 확정 경로가 생성 하나뿐이라
        // "4시로 변경"이 4시 회의를 새로 만들고 3시 회의를 그대로 남긴다. 제안은 PENDING으로 남으므로
        // 사용자가 대상을 고른 뒤에 다시 수락할 수 있다.
        if (targeted.type() != ProposalType.CREATE
                && targeted.targetScheduleIds().isEmpty()) {
            throw new ScheduleProposalTargetUnknownException(proposalId);
        }

        // 카테고리 확인을 상태 변경보다 먼저 한다. 뒤로 미루면 잘못된 카테고리 하나에 제안이 일정
        // 없이 ACCEPTED로 굳어 다시 수락할 수도 없다. 여기서 막히면 제안은 PENDING 그대로라
        // 사용자가 카테고리만 고쳐 다시 수락할 수 있다.
        if (chosen.categoryId() != null) {
            categories.requireOwned(userId, chosen.categoryId());
        }
        // 이번 회차만이면 대상마다 어느 회차인지 정한다 — 찾을 때 고정한 날짜, 없으면 앱이 보낸 날짜. 고정한 날짜와 다른
        // 날짜가 오면 앱이 오래된 카드를 보고 있는 것이라 반영하지 않는다(대기 그대로).
        Map<UUID, ConfirmedScheduleMutator.Occurrence> occurrences = occurrencesOf(targeted, chosen);
        // 그사이 대상이 옮겨졌는지. 상태를 뒤집기 전에 본다 — 걸리면 제안은 PENDING 그대로라 사용자가 확인하고
        // 다시 수락할 수 있다. 새 앱이 청할 때만 본다.
        if (chosen.checkStale()) {
            requireUnchanged(targeted, occurrences);
        }

        // accepted()가 이미 처리된 제안을 여기서 걸러낸다. 다만 그 판정은 **방금 읽은 값**을 보는
        // 것이라 동시에 온 둘을 모두 통과시킨다 — 진짜 판정은 아래 조건부 UPDATE가 한다.
        ScheduleProposal accepted = targeted.accepted();

        // **반영하기 전에 뒤집는다.** 순서를 바꾸면 중복 수락이 같은 일정을 두 개 남긴다. 뒤집기가
        // PENDING일 때만 성공하므로 이 줄을 지나는 요청은 언제나 하나뿐이고, 진 쪽은 409를 받는다.
        if (!proposals.compareAndSetStatus(accepted.id(), userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED)) {
            throw new ScheduleProposalAlreadyResolvedException(accepted.id());
        }
        if (accepted.type() == ProposalType.CREATE) {
            // 상태는 방금 뒤집었고 생성 제안에는 저장할 링크가 없다(대상도 후보도 비어 있고, 근거
            // 자산은 제안이 만들어질 때 이미 붙었다). 여기서 save를 또 부르면 같은 값을 다시 쓴다.
            return ScheduleProposalAcceptResult.of(createOrReopen(accepted, chosen));
        }
        ScheduleProposalAcceptResult result = applyToEachTarget(accepted, occurrences);
        if (accepted.type() == ProposalType.ANSWER_INVITE) {
            closeOtherAnswers(accepted);
        }
        return result;
    }

    /**
     * 참여 요청에 답했으면 같은 요청의 다른 기다리는 답 카드를 닫는다 — 불참으로 답해도 요청은 시작 전까지 "열려" 있어 형제 카드가
     * 남았다(2026-10-28 점검 C). 닫은 카드는 무시와 같은 상태다.
     */
    private void closeOtherAnswers(ScheduleProposal answered) {
        for (UUID scheduleId : answered.targetScheduleIds()) {
            proposals.findByUserIdAndStatus(answered.userId(), ProposalStatus.PENDING).stream()
                    .filter(other -> !other.id().equals(answered.id()))
                    .filter(other -> other.answersInvite(scheduleId))
                    .forEach(other -> proposals.compareAndSetStatus(
                            other.id(), answered.userId(), ProposalStatus.PENDING, ProposalStatus.REJECTED));
        }
    }

    /**
     * 새 일정 제안을 <b>사용자가 고친 모양으로</b> 수락한다(카드의 "고쳐서 추가"). 무엇을 만들지는 {@code create}가 정한다 — 앱이 만들기
     * 화면에서 저장한 값이고, 그 매핑은 일정을 아는 {@code app:api}의 몫이다. 제안은 그 값으로 만든 일정의 원본으로 남는다(출처가 AI
     * 요청으로 이어지고 기록에는 추가한 것으로 남는다).
     *
     * <p>차례는 {@link #accept}와 같다 — 상태를 먼저 뒤집어 동시에 온 둘 중 하나만 지나게 하고, 만들기가 실패하면 PENDING으로
     * 되돌린다({@link #createOrReopen}). 지금까지 앱은 일정을 따로 만든 뒤 제안을 거절로 닫아, 기록에 "무시"로 남고 둘 사이에서
     * 실패하면 일정만 생기고 카드가 남았다.
     */
    public ScheduleProposalAcceptResult acceptEdited(
            UUID userId, UUID proposalId, Function<ScheduleProposal, UUID> create) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                // AI 대화에서 모임을 골라 요청한 제안은 모임 일정이 될 것이라 개인 경로로 넣지 않는다 — 모임 제안 경로가 받는다.
                .filter(found -> !found.ofTeam())
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (proposal.type() != ProposalType.CREATE) {
            throw new ScheduleProposalNotEditableException(proposalId);
        }
        return acceptEditedWith(proposal, create);
    }

    /**
     * 변경 제안을 <b>사용자가 고친 모양으로</b> 수락한다(변경 카드의 "수정하기"). 대상이 하나로 정해진 변경만 받는다 — 일정 수정 화면은
     * 일정 하나를 연다. 무엇을 적을지는 {@code update}가 정한다(앱이 수정 화면에서 저장한 값, 그 대상 일정 id를 받는다). 차례와 되돌리기는
     * {@link #acceptEdited}와 같다.
     */
    public ScheduleProposalAcceptResult acceptEditedChange(UUID userId, UUID proposalId, Function<UUID, UUID> update) {
        return acceptEditedOnTarget(userId, proposalId, type -> type == ProposalType.UPDATE, update);
    }

    /**
     * 하위 작업 제안({@link ProposalType#ADD_STEPS}·{@link ProposalType#EDIT_STEPS})을 <b>사용자가 고친 모양으로</b> 수락한다(카드의
     * "수정하기" → 하위 작업 편집 화면에서 저장). 대상이 하나로 정해진 제안만 받는다. 무엇을 적을지는 {@code write}가 정한다 — 앱이 편집
     * 화면에서 저장한 목록을 앱의 하위 작업 저장과 같은 길로 적고 그 일정 id를 돌려준다. 차례와 되돌리기는 {@link #acceptEdited}와 같다.
     *
     * <p>제안이 말한 줄은 반영하지 않는다(화면이 얹어 보냈다). 되돌리기 기록도 남기지 않는다 — 사람이 화면에서 직접 고친 것이다.
     */
    public ScheduleProposalAcceptResult acceptEditedSteps(UUID userId, UUID proposalId, Function<UUID, UUID> write) {
        return acceptEditedOnTarget(userId, proposalId, ProposalType::touchesSteps, write);
    }

    /**
     * 코스 고치기 제안({@link ProposalType#EDIT_COURSE})을 <b>사용자가 고친 모양으로</b> 수락한다(카드의 "수정하기" → 코스 편집 화면에서
     * 저장). 대상이 하나로 정해진 제안만 받는다. 무엇을 적을지는 {@code write}가 정한다. 차례는 {@link #acceptEditedSteps}와 같다.
     */
    public ScheduleProposalAcceptResult acceptEditedCourse(UUID userId, UUID proposalId, Function<UUID, UUID> write) {
        return acceptEditedOnTarget(userId, proposalId, ProposalType::touchesCourse, write);
    }

    /**
     * 대상이 하나로 정해진 제안을 고친 모양으로 수락한다. 남의 제안·모임 제안은 없는 것으로(404), 종류가 맞지 않거나 대상이 하나가 아닌
     * 제안은 고칠 화면이 없는 것으로(409 {@code NOT_EDITABLE}), 이미 정해진 제안은 {@link #acceptEditedWith}가 거절한다. 판정은 모두
     * 서버가 저장된 제안으로 한다 — 앱이 보낸 것은 적을 값뿐이고, 그 값은 {@code write}가 앱의 저장과 같은 규칙으로 다시 본다.
     */
    private ScheduleProposalAcceptResult acceptEditedOnTarget(
            UUID userId, UUID proposalId, Predicate<ProposalType> editable, Function<UUID, UUID> write) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                // AI 대화에서 모임을 골라 요청한 제안은 모임 일정이 될 것이라 개인 경로로 넣지 않는다 — 모임 제안 경로가 받는다.
                .filter(found -> !found.ofTeam())
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (!editable.test(proposal.type()) || proposal.targetScheduleIds().size() != 1) {
            throw new ScheduleProposalNotEditableException(proposalId);
        }
        UUID targetId = proposal.targetScheduleIds().getFirst();
        return acceptEditedWith(proposal, accepted -> write.apply(targetId));
    }

    private ScheduleProposalAcceptResult acceptEditedWith(
            ScheduleProposal proposal, Function<ScheduleProposal, UUID> write) {
        ScheduleProposal accepted = proposal.accepted();
        // 고쳐서 넣었다는 사실을 수락과 한 문장으로 적는다. 운영 지표의 "고쳐서 등록"이 이것을 센다.
        if (!proposals.acceptEdited(accepted.id(), accepted.userId())) {
            throw new ScheduleProposalAlreadyResolvedException(accepted.id());
        }
        try {
            return ScheduleProposalAcceptResult.of(write.apply(accepted));
        } catch (RuntimeException e) {
            proposals.compareAndSetStatus(
                    accepted.id(), accepted.userId(), ProposalStatus.ACCEPTED, ProposalStatus.PENDING);
            throw e;
        }
    }

    /**
     * 대상마다 반영할 회차. 수락 본문이 이번 회차만({@code THIS})을 고르지 않았으면(옛 앱 포함) 모두 계열이다. 하위 작업
     * 제안에는 회차 범위가 서지 않는다.
     *
     * <p><b>반복 계열에 날짜를 못 박은 변경({@link ChangeUnclearReason#SERIES_DATE_FIXED})은 본문에 범위가 없으면 이번 회차만이다</b>
     * (2026-09-29 결정 11) — 계열 전체로 옮기면 그 앞 회차가 사라진다. 옛 앱도 이 길이다. {@code ALL}을 보내면 계열 전체다.
     *
     * <p>날짜는 찾을 때 고정한 것 → 앱이 보낸 것 → (둘 다 없으면) 제안 조건의 기간 안 첫 회차, 없으면 지금 이후 다음
     * 회차({@link ConfirmedScheduleMutator#occurrenceFor}) 차례다. 앱이 보낸 날짜가 언제나 이긴다(고정한 날짜와 다르면 거절).
     */
    private Map<UUID, ConfirmedScheduleMutator.Occurrence> occurrencesOf(
            ScheduleProposal proposal, ScheduleAcceptChoices chosen) {
        Map<UUID, ConfirmedScheduleMutator.Occurrence> occurrences = new HashMap<>();
        boolean seriesDateFixed = proposal.reviewReason() == ProposalReviewReason.CHANGE_UNCLEAR
                && proposal.targetSearch().changeUnclearReason() == ChangeUnclearReason.SERIES_DATE_FIXED;
        boolean thisOnly = (chosen.thisOccurrenceOnly() || (chosen.occurrenceScope() == null && seriesDateFixed))
                && (proposal.type() == ProposalType.UPDATE || proposal.type() == ProposalType.CANCEL);
        for (UUID targetId : proposal.targetScheduleIds()) {
            if (!thisOnly) {
                occurrences.put(targetId, ConfirmedScheduleMutator.Occurrence.series());
                continue;
            }
            TargetSnapshot snapshot = proposal.targetSearch().snapshots().get(targetId);
            LocalDate pinned = snapshot == null ? null : snapshot.occurrenceDate();
            LocalDate sent = chosen.occurrenceDates().get(targetId);
            if (pinned != null && sent != null && !pinned.equals(sent)) {
                throw new ScheduleProposalOccurrenceMismatchException(proposal.id(), targetId, pinned, sent);
            }
            LocalDate date = pinned != null ? pinned : sent;
            if (date == null) {
                date = mutations.occurrenceFor(proposal, targetId).orElse(null);
            }
            occurrences.put(targetId, new ConfirmedScheduleMutator.Occurrence(true, date));
        }
        return occurrences;
    }

    /**
     * 일정을 만들지 못하면 제안을 PENDING으로 되돌리고 그 실패를 그대로 올린다.
     *
     * <p><b>뒤집기가 반영보다 앞에 오면서 생긴 틈이다.</b> 만들기가 실패해도 제안은 ACCEPTED로 남아, 일정은
     * 없는데 다시 수락할 길도 없었다 — 사용자에게는 보낸 말이 사라진 것으로 보인다. 변경·취소가 전부 실패했을
     * 때 되돌리는 것과 같은 자리다.
     *
     * <p><b>트랜잭션으로 묶지 않는다.</b> 이 유스케이스는 변경·취소에서 대상 몇 개가 실패해도 나머지를 반영하도록
     * 짜여 있어, 바깥을 한 트랜잭션으로 감싸면 안쪽의 부분 실패가 전체를 되돌린다. 생성은 저장 한 번이라
     * 그것이 실패하면 남는 것이 없고, 되돌릴 것은 상태 한 칸뿐이다.
     */
    private UUID createOrReopen(ScheduleProposal accepted, ScheduleAcceptChoices chosen) {
        try {
            return schedules.createFrom(accepted, chosen);
        } catch (RuntimeException e) {
            proposals.compareAndSetStatus(
                    accepted.id(), accepted.userId(), ProposalStatus.ACCEPTED, ProposalStatus.PENDING);
            throw e;
        }
    }

    /**
     * 대상마다 한 번씩 같은 명령을 적용한다. SQL로 치면 {@code WHERE id IN (...)}이다.
     *
     * <p><b>한 대상의 실패가 나머지를 막지 않는다.</b> 셋 중 하나가 이미 지워졌다고 전부 되돌리면
     * 사용자는 아무것도 못 한 채 같은 화면으로 돌아온다.
     *
     * <p><b>전부 실패했으면 첫 예외를 그대로 다시 던지고 제안을 PENDING으로 되돌린다.</b> 그러지
     * 않으면 클라이언트가 200에 빈 목록을 받고 성공으로 오해한다. 그리고 아무 일도 일어나지 않았는데
     * 제안만 소진되면 사용자가 다시 시도할 곳이 없다.
     *
     * <p><b>되돌리기가 뒤집기와 짝이 된 것은 뒤집기가 앞으로 왔기 때문이다.</b> 예전에는 반영한 뒤에
     * 저장했다 — 실패하면 저장을 건너뛰는 것만으로 PENDING이 유지됐지만, 그 창에서 동시에 온 수락이
     * 전부 통과했다. 지금은 이기는 요청이 하나뿐인 대신 진 자리를 스스로 치운다.
     */
    private ScheduleProposalAcceptResult applyToEachTarget(
            ScheduleProposal accepted, Map<UUID, ConfirmedScheduleMutator.Occurrence> occurrences) {
        List<UUID> applied = new ArrayList<>();
        List<FailedScheduleTarget> failures = new ArrayList<>();
        List<CancelledSchedule> records = new ArrayList<>();
        StepsUndo stepsUndo = null;
        DomainException firstFailure = null;
        for (UUID targetId : accepted.targetScheduleIds()) {
            try {
                ConfirmedScheduleMutator.Occurrence occurrence =
                        occurrences.getOrDefault(targetId, ConfirmedScheduleMutator.Occurrence.series());
                // 하위 작업은 잠근 채로 고치기 직전 목록을 뜨고 반영하고 고친 뒤 모습을 뜬다. 되돌리기의 재료다 — 지운 줄과
                // 풀린 체크는 반영한 뒤에는 어디에도 없다. 하위 작업 제안의 대상은 하나다.
                if (accepted.type().touchesSteps()) {
                    ScheduleProposal editing = accepted;
                    EditedSteps.Edit edit =
                            editedSteps.edit(editing, targetId, () -> applyTo(editing, targetId, occurrence));
                    accepted = accepted.withStepsBefore(edit.before());
                    stepsUndo = edit.undo().orElse(null);
                    applied.add(targetId);
                    continue;
                }
                // 코스도 같다 — 뺀 곳과 바꾸기 전의 날·시각은 반영한 뒤에는 어디에도 없다.
                if (accepted.type().touchesCourse()) {
                    accepted = accepted.withCourseEdits(accepted.courseEdits()
                            .withBefore(courses.courseOf(accepted.userId(), targetId)
                                    .map(ItineraryCourse::stops)
                                    .orElse(List.of())));
                }
                // 되돌릴 기록을 지우기 직전에 남긴다(일정째면 id, 이번 회차만이면 그 회차의 예외가 어땠는지). 지우기가
                // 실패하면 버린다.
                CancelledSchedule record = accepted.type() == ProposalType.CANCEL
                        ? undoRecordBeforeCancel(accepted.userId(), targetId, occurrence)
                        : null;
                applied.add(applyTo(accepted, targetId, occurrence));
                if (record != null) {
                    records.add(record);
                }
            } catch (DomainException e) {
                // 도메인이 알아본 거절만 건너뛴다. 그 밖의 오류는 우리 쪽 결함이라 삼키지 않고 올린다.
                firstFailure = firstFailure == null ? e : firstFailure;
                failures.add(new FailedScheduleTarget(targetId, reasonOf(e)));
            }
        }
        if (applied.isEmpty()) {
            proposals.compareAndSetStatus(
                    accepted.id(), accepted.userId(), ProposalStatus.ACCEPTED, ProposalStatus.PENDING);
            throw firstFailure;
        }
        if (!records.isEmpty()) {
            accepted = accepted.withUndo(UndoRecord.of(records, undoWindow.untilFromNow()));
        }
        if (stepsUndo != null) {
            accepted = accepted.withUndo(UndoRecord.ofSteps(stepsUndo, undoWindow.untilFromNow()));
        }
        proposals.save(accepted);
        return new ScheduleProposalAcceptResult(applied, failures);
    }

    /**
     * 내민 후보 밖에서 고른 일정 중 받아도 되는 것. 서버가 대상을 이미 정한 제안이면 묻지 않는다 — 선택
     * 자체를 제안이 거절한다.
     *
     * <p><b>소유와 쓰기 가능만 본다.</b> 없는 일정·남의 일정·가져온 일정은 여기 들지 못해 제안이 "내놓지 않은
     * 일정"으로 거절한다. 셋을 가르면 남의 일정이 있는지를 알려 주게 된다.
     *
     * <p>하위 작업 제안이면 <b>고른 것 전부</b>가 작업이어야 한다. 걸리면 제안은 대기 그대로이고, 앱은 종류를 바꾼 뒤
     * 다시 수락한다.
     */
    private List<UUID> pickableOutsideOffer(ScheduleProposal proposal, List<UUID> picked) {
        if (picked == null || picked.isEmpty() || !proposal.targetScheduleIds().isEmpty()) {
            return List.of();
        }
        boolean steps = proposal.type().touchesSteps();
        List<UUID> asked = picked.stream()
                .filter(scheduleId -> steps || !proposal.offers(scheduleId))
                .distinct()
                .toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        Map<UUID, ChosenTargetLookup.ChosenTarget> found = chosenTargets.findAll(proposal.userId(), asked);
        if (steps) {
            // 내민 후보가 그 사이 지워졌으면 여기서 걸지 않는다. 반영하는 자리가 "이미 지워진 일정"으로 알린다.
            asked.stream()
                    .filter(found::containsKey)
                    .filter(scheduleId -> !found.get(scheduleId).todo())
                    .findFirst()
                    .ifPresent(scheduleId -> {
                        throw new ScheduleProposalTargetNotATodoException(proposal.id(), scheduleId);
                    });
        }
        // 함께하는 일정은 고칠 수는 있지만 지우기는 소유자만이다. 취소에 고른 것은 없는 것으로 친다.
        boolean cancel = proposal.type() == ProposalType.CANCEL;
        return asked.stream()
                .filter(scheduleId -> found.containsKey(scheduleId)
                        && found.get(scheduleId).writable()
                        && !(cancel && found.get(scheduleId).shared()))
                .toList();
    }

    private CancelledSchedule undoRecordBeforeCancel(
            UUID userId, UUID targetId, ConfirmedScheduleMutator.Occurrence occurrence) {
        return occurrence.thisOnly() && occurrence.date() != null
                ? cancelledSchedules.recordOfOccurrence(userId, targetId, occurrence.date())
                : cancelledSchedules.recordOf(userId, targetId);
    }

    /**
     * 찾을 때 시각을 남겨 둔 대상 중 지금 시각이 다른 것이 있으면 거절한다. 시각을 남기지 않은 대상(이 칸이 생기기
     * 전의 제안, 검색에서 직접 고른 일정, 최근 기록에서 짚은 대상 대신 고른 일정)과 이미 지워진 대상은 견줄 수 없어 넘어간다 — 지워진 것은 반영하는 자리가
     * 알린다.
     */
    private void requireUnchanged(
            ScheduleProposal proposal, Map<UUID, ConfirmedScheduleMutator.Occurrence> occurrences) {
        Map<UUID, TargetSnapshot> before = proposal.targetSearch().snapshots();
        List<UUID> compared = proposal.targetScheduleIds().stream()
                .filter(before::containsKey)
                .toList();
        if (compared.isEmpty()) {
            return;
        }
        // 이번 회차만이고 찾을 때 회차를 고정한 대상은 회차 단위로 견준다. 계열의 다른 회차가 바뀐 것은 이 제안과 상관없다.
        Map<UUID, LocalDate> pinned = new HashMap<>();
        for (UUID scheduleId : compared) {
            ConfirmedScheduleMutator.Occurrence occurrence = occurrences.get(scheduleId);
            if (occurrence != null
                    && occurrence.thisOnly()
                    && before.get(scheduleId).occurrence().isPresent()) {
                pinned.put(scheduleId, before.get(scheduleId).occurrenceDate());
            }
        }
        List<UUID> series = compared.stream()
                .filter(scheduleId -> !pinned.containsKey(scheduleId))
                .toList();
        List<TargetChange> changes = new ArrayList<>();
        if (!series.isEmpty()) {
            Map<UUID, TargetSnapshot> now = targetTimes.timesOf(proposal.userId(), series);
            series.stream()
                    .filter(now::containsKey)
                    .filter(scheduleId -> !before.get(scheduleId).sameAs(now.get(scheduleId)))
                    .map(scheduleId -> new TargetChange(scheduleId, before.get(scheduleId), now.get(scheduleId)))
                    .forEach(changes::add);
        }
        if (!pinned.isEmpty()) {
            Map<UUID, Optional<TargetSnapshot>> now = targetTimes.occurrenceTimesOf(proposal.userId(), pinned);
            pinned.forEach((scheduleId, date) -> {
                if (!now.containsKey(scheduleId)) {
                    return;
                }
                TargetSnapshot was = before.get(scheduleId).occurrence().orElseThrow();
                Optional<TargetSnapshot> is = now.get(scheduleId);
                if (is.isEmpty()) {
                    // 그 회차가 그사이 지워졌다. 취소 제안이면 바라던 상태라 묻지 않는다 — 반영이 성공으로 친다.
                    if (proposal.type() != ProposalType.CANCEL) {
                        changes.add(new TargetChange(scheduleId, was, null, date, true));
                    }
                } else if (!was.sameAs(is.get())) {
                    changes.add(new TargetChange(scheduleId, was, is.get(), date, false));
                }
            });
        }
        if (!changes.isEmpty()) {
            throw new ScheduleProposalTargetChangedException(proposal.id(), changes);
        }
    }

    private UUID applyTo(ScheduleProposal accepted, UUID targetId, ConfirmedScheduleMutator.Occurrence occurrence) {
        boolean thisOnly = occurrence.thisOnly();
        return switch (accepted.type()) {
            case CREATE -> throw new IllegalStateException("CREATE has no target to apply to");
            case UPDATE -> thisOnly
                    ? mutations.update(accepted, targetId, occurrence)
                    : mutations.update(accepted, targetId);
            case CANCEL -> thisOnly
                    ? mutations.cancel(accepted, targetId, occurrence)
                    : mutations.cancel(accepted, targetId);
            case ADD_STEPS -> mutations.addSteps(accepted, targetId);
            case EDIT_STEPS -> mutations.editSteps(accepted, targetId);
            case EDIT_COURSE -> mutations.editCourse(accepted, targetId);
            case ANSWER_INVITE -> mutations.answerInvite(accepted, targetId);
        };
    }

    private static String reasonOf(DomainException e) {
        if (e instanceof ScheduleTargetGoneException) {
            return TARGET_GONE;
        }
        if (e instanceof OccurrenceTargetException occurrence) {
            return switch (occurrence.kind()) {
                case UNKNOWN -> OCCURRENCE_UNKNOWN;
                case GONE -> OCCURRENCE_GONE;
                case CATEGORY_ONLY -> OCCURRENCE_CATEGORY;
            };
        }
        return e instanceof AllDayTimeShiftException ? ALL_DAY_TIME_SHIFT : NOT_APPLIED;
    }
}
