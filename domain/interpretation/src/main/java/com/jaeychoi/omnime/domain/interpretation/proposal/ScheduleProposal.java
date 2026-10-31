package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 저장된 AI 제안 한 건. AI Inbox가 보는 단위다.
 *
 * <p>{@code groupId}는 같은 입력에서 함께 나온 제안들을 묶는다. 시간표 사진 한 장이 제안 다섯 건이
 * 되면 사용자는 그것을 한 덩어리로 본다. 한 건뿐이면 묶을 것이 없어 비어 있고, 이 값이 생기기 전에
 * 쌓인 행도 마찬가지라 두 경우가 자연스럽게 같은 모양이다.
 *
 * <p>{@code truncated}는 입력에 상한보다 많은 일정이 있었다는 뜻이다. 묶음 전체의 성질이라 묶음의 모든
 * 행이 같은 값을 든다 — 초과분이 아무 신호 없이 사라지면 한 건만 뽑던 시절의 버그를 상한만 옮겨
 * 되풀이하는 것이다.
 *
 * <p>{@code confidence}는 초안이 아니라 이 제안 하나에 대한 해석의 확신이라 이 레벨에 둔다. 한 입력에서
 * 제안이 여럿 나오면 값도 제각각이다 — 둘은 확실하고 셋은 흐릿할 수 있다. {@code originalMessage}는
 * 사용자가 판단할 때 원문을 되짚어 볼 수 있게 남긴다.
 *
 * <p>{@code sourceAssetIds}는 이 제안이 <b>무엇을 보고</b> 만들어졌는지다. 원문({@code originalMessage})이
 * 텍스트 쪽 근거라면 이쪽은 이미지 쪽 근거이고, 둘이 함께 있어야 "이 일정 어디서 나왔지"에 답할 수
 * 있다. 앱이 한 번에 세 장까지 올릴 수 있으므로 목록이고, <b>순서는 사용자가 고른 순서</b>라 보존한다.
 * 텍스트만으로 만든 제안에서는 비어 있다.
 *
 * <p>같은 입력에서 나온 제안들은 근거도 같지만 <b>묶음이 아니라 행마다</b> 붙인다. 묶음 id는 한 건짜리
 * 해석에서 비어 있어(그리고 어느 테이블의 키도 아니어서) 링크를 걸 대상이 되지 못한다 — 묶음에 걸려면
 * 부모 행을 새로 만들어야 하고, 그러면 한 건짜리 해석마다 실체 없는 부모가 하나씩 생긴다. 행마다
 * 붙이면 한 건짜리와 여러 건짜리가 같은 모양이고, 조회는 언제나 조인 하나로 끝난다.
 *
 * <p>{@code trace}는 이 제안을 만들어 낸 지시문·모델·모델의 답이다. 같은 입력이라도 지시문이나
 * 모델이 바뀌면 다르게 읽히므로, 잘못 읽힌 제안을 나중에 볼 때 무엇이 만든 것인지 알 수 있어야 한다.
 *
 * <p>{@code targetCandidateIds}는 <b>사용자가 고를 후보</b>다. 그럴듯한 일정이 둘 이상이라 서버가
 * 하나를 정하지 못했을 때만 차 있고({@code TARGET_AMBIGUOUS}), 나머지 경우에는 비어 있다. 순서는
 * 점수가 높은 것부터다.
 *
 * <p>{@code targetScheduleIds}는 변경·취소가 가리키는 확정 일정들이다. 생성에는 가리킬 것이 없어 비어
 * 있고, 변경·취소인데도 비어 있으면 <b>대상을 정하지 못한 것</b>이라 사용자가 골라야 한다. 비어 있으면
 * 수락이 거절된다 — 확정 경로가 생성 하나뿐이라 그냥 수락하면 일정이 새로 만들어진다.
 *
 * <p><b>대상이 여럿일 수 있다.</b> "이번 주 회의 전부 4시로"처럼 한 마디가 여러 일정을 가리키는 일은
 * 흔하고, 같은 명령을 대상마다 한 번씩 적용하면 그대로 성립한다 — 변경은 초안이 말한 값만 얹으므로
 * 장소만 바뀐 초안이 대상들의 시각을 건드리지 않고, 종료 시각을 말해 주지 않은 변경은 대상마다 그
 * 일정의 길이를 지킨다. 순서는 사용자가 고른 순서다.
 *
 * <p>{@code type}과 {@code reviewReason}은 <b>서로 다른 축</b>이다. 앞은 무엇을 하자는 제안인지이고
 * 뒤는 왜 사용자에게 묻는지다. 예전에는 신뢰도 미달이 {@code type}을 덮어써서 그 제안이 원래
 * 생성이었는지 취소였는지가 사라졌다 — 취소 제안에 "추가하기"가 붙는 자리가 거기다.
 * {@code reviewReason}이 비어 있으면 확인 없이 반영된 제안이다.
 *
 * <p>제안이 성립하는 조건은 <b>조치마다 다르다</b>({@link ScheduleDraft#describesSchedule(ProposalType)}).
 * 생성은 시작 시각이 있어야 하고, 변경은 바꿀 것이 하나는 있어야 하며, 취소는 대상을 가리킬 수만
 * 있으면 된다. 못 채운 해석 결과는 생성자가 막으므로 인박스에도 응답에도 나타나지 않는다.
 *
 * <p>하위 작업 칸 넷은 {@link ProposalType#touchesSteps()}인 제안과, 하위 작업을 함께 말한 생성에서만
 * 찬다. {@code stepEdits}는 있는 줄을 어떻게 고칠지, {@code stepRoom}은 해석할 때 남아 있던 자리(더할
 * 줄보다 적을 때만 — 사용자가 골라 넣는다), {@code stepsMovedToNote}는 한도를 넘거나 담을 곳이 없어 메모로
 * 보낸 줄 수, {@code stepsBefore}는 반영하기 직전의 목록이다. 마지막은 되돌리기의 재료로 남긴다.
 */
public record ScheduleProposal(
        UUID id,
        UUID userId,
        UUID groupId,
        ProposalType type,
        List<UUID> targetScheduleIds,
        List<UUID> targetCandidateIds,
        ProposalStatus status,
        ProposalReviewReason reviewReason,
        double confidence,
        boolean truncated,
        String originalMessage,
        List<UUID> sourceAssetIds,
        ScheduleDraft proposedSchedule,
        /**
         * 더할 하위 작업. {@link ProposalType#ADD_STEPS}·{@link ProposalType#EDIT_STEPS}, 그리고 하위 작업을
         * 함께 말한 {@link ProposalType#CREATE}에만 있고 나머지에는 <b>빈 목록</b>이다.
         *
         * <p><b>초안이 아니라 여기 있는 이유</b>는 초안이 "일정 하나가 어떤 모양인가"를 말하는 자리이기
         * 때문이다. 하위 작업은 일정의 모양이 아니라 <b>이미 있는 일정에 얹을 것</b>이라,
         * {@code targetScheduleIds}와 같은 층에 있어야 뜻이 맞는다.
         */
        List<String> proposedSteps,
        InterpretationTrace trace,
        StepEdits stepEdits,
        Integer stepRoom,
        int stepsMovedToNote,
        List<StepLine> stepsBefore,
        /**
         * 대상을 어떻게 가리켰는지 — 가리킨 조건, 정할 때의 시각, 변경이 애매한 까닭. 생성에는 비어 있다
         * ({@link TargetSearch#none()}).
         */
        TargetSearch targetSearch,
        /**
         * 제안으로 지운 일정을 되돌릴 기록과 기한. 반영된 취소에만 있고 나머지는 {@link UndoRecord#none()}이다.
         */
        UndoRecord undo,
        /**
         * 이 제안을 <b>고쳐 말해 새로 생긴 제안</b>. 대기 중인 새 일정 제안을 대화에서 "아니 4시로"처럼 고치면 고친 값으로 새 제안이
         * 생기고 이 제안은 {@link ProposalStatus#CORRECTED}가 된다. 그런 제안에만 있다.
         */
        UUID correctedById,
        /**
         * 여정의 코스를 어떻게 고칠지({@link ProposalType#EDIT_COURSE}) — 반영할 줄, 찾지 못해 건너뛴 줄, 반영하기 직전의 코스. 그 밖에는
         * {@link CourseEdits#none()}이다. 대기 중인 새 여정 제안을 대화에서 고친 생성 제안이면 건너뛴 줄만 든다.
         */
        CourseEdits courseEdits,
        /**
         * 모임 연동에서 나온 제안이면 그 모임과 출처 사본, 처리한 멤버. 개인 제안은 {@link ProposalTeam#none()}이다. 모임 제안은
         * 새 일정만 있다(제안 P1).
         */
        ProposalTeam team,
        /**
         * 참여 답({@link ProposalType#ANSWER_INVITE})이 읽은 답 — {@code JOIN}·{@code DECLINE}. 확신하지 못했으면 비어 있고, 카드가 두
         * 버튼을 다 둔다. 받아들일 때 사용자가 누른 답이 이것을 대신한다. 그 밖의 종류에는 없다.
         */
        String inviteAnswer,
        /**
         * 사람이 앱 화면에서 <b>고친 값으로</b> 받아들였다 — 카드의 [수정하기]로 연 화면에서 저장했다({@code accept-edited*}). 그냥 받아들인
         * 것과 같은 {@link ProposalStatus#ACCEPTED}이고 이 표시로만 가른다. 상태로 가르지 않는 까닭은 이미 나간 앱이 모르는 상태를 대기로
         * 읽기 때문이다. 대기로 돌아가면(반영하다 실패해 되돌림) 함께 지워진다. 저장으로는 쓰지 않는다 — 수락과 한 문장으로만 적힌다
         * ({@link ScheduleProposalRepository#acceptEdited}).
         */
        boolean acceptedEdited) {

    /**
     * 한 번에 채울 하위 작업 수의 안전 상한. 사용자마다의 한도(요금제)는 해석이 먼저 자르고, 여기는 모델이
     * 지시를 어겨 수백 줄을 보내는 경우만 막는다.
     */
    private static final int MAX_STEPS = 50;

    public ScheduleProposal {
        if (proposedSchedule == null || !proposedSchedule.describesSchedule(type)) {
            // 변경이 걸린 것은 시각을 못 푼 것이 아니라 바꿀 내용이 없었던 것이다. 사용자가 고쳐 말할
            // 것이 달라서 사유를 가른다.
            throw new NoScheduleFoundException(
                    type == ProposalType.UPDATE
                            ? InterpretationFailureReason.NOTHING_TO_CHANGE
                            : InterpretationFailureReason.TIME_UNRESOLVED);
        }
        trace = trace == null ? InterpretationTrace.unknown() : trace;
        team = team == null ? ProposalTeam.none() : team;
        targetScheduleIds = targetScheduleIds == null ? List.of() : List.copyOf(targetScheduleIds);
        targetCandidateIds = targetCandidateIds == null ? List.of() : List.copyOf(targetCandidateIds);
        sourceAssetIds = sourceAssetIds == null ? List.of() : List.copyOf(sourceAssetIds);
        proposedSteps = normalizedSteps(proposedSteps);
        // 나눌 것이 없는데 "나눠 드릴까요"를 띄우면 눌러 보고 빈손이 된다. 모델이 아무것도 못 찾은
        // 경우가 여기 걸리고, 그때 사용자에게 할 말은 제안이 아니라 "나눌 것이 없었어요"다.
        if (type == ProposalType.ADD_STEPS && proposedSteps.isEmpty()) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        stepEdits = stepEdits == null ? StepEdits.none() : stepEdits;
        if (type == ProposalType.EDIT_STEPS && stepEdits.isEmpty() && proposedSteps.isEmpty()) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        stepsBefore = stepsBefore == null ? List.of() : List.copyOf(stepsBefore);
        targetSearch = targetSearch == null ? TargetSearch.none() : targetSearch;
        undo = undo == null ? UndoRecord.none() : undo;
        courseEdits = courseEdits == null ? CourseEdits.none() : courseEdits;
        // 반영할 줄이 하나도 없는 코스 고치기는 카드가 될 수 없다 — 하위 작업 고치기와 같다.
        if (type == ProposalType.EDIT_COURSE && courseEdits.isEmpty()) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
    }

    /** 고쳐서 받아들임 표시가 생기기 전의 모양 — 표시가 없다(새 제안, 시험). */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace,
            StepEdits stepEdits,
            Integer stepRoom,
            int stepsMovedToNote,
            List<StepLine> stepsBefore,
            TargetSearch targetSearch,
            UndoRecord undo,
            UUID correctedById,
            CourseEdits courseEdits,
            ProposalTeam team,
            String inviteAnswer) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                false);
    }

    /** 참여 답 칸이 생기기 전의 모양. */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace,
            StepEdits stepEdits,
            Integer stepRoom,
            int stepsMovedToNote,
            List<StepLine> stepsBefore,
            TargetSearch targetSearch,
            UndoRecord undo,
            UUID correctedById,
            CourseEdits courseEdits,
            ProposalTeam team) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                null);
    }

    /** 모임 칸이 생기기 전의 모양 — 개인 제안. */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace,
            StepEdits stepEdits,
            Integer stepRoom,
            int stepsMovedToNote,
            List<StepLine> stepsBefore,
            TargetSearch targetSearch,
            UndoRecord undo,
            UUID correctedById,
            CourseEdits courseEdits) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                ProposalTeam.none(),
                null);
    }

    /** 코스 칸이 생기기 전의 모양. 코스를 건드리지 않는 제안은 이것으로 만들어도 같다. */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace,
            StepEdits stepEdits,
            Integer stepRoom,
            int stepsMovedToNote,
            List<StepLine> stepsBefore,
            TargetSearch targetSearch,
            UndoRecord undo,
            UUID correctedById) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                CourseEdits.none());
    }

    /** 되돌리기 재료가 생기기 전의 모양. */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace,
            StepEdits stepEdits,
            Integer stepRoom,
            int stepsMovedToNote,
            List<StepLine> stepsBefore,
            TargetSearch targetSearch) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                UndoRecord.none(),
                null,
                CourseEdits.none());
    }

    /** 하위 작업 칸이 생기기 전의 모양. 하위 작업을 건드리지 않는 제안은 모두 이것으로 만든다. */
    public ScheduleProposal(
            UUID id,
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalStatus status,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft proposedSchedule,
            List<String> proposedSteps,
            InterpretationTrace trace) {
        this(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                StepEdits.none(),
                null,
                0,
                List.of(),
                TargetSearch.none());
    }

    /**
     * 빈 줄을 버리고, 앞뒤 공백을 떼고, 같은 제목을 하나로 하고, <b>상한에서 자른다.</b>
     *
     * <p>상한이 있는 이유는 모델이 긴 메모를 문장마다 한 줄로 쪼개는 일이 있어서다 — 스무 줄짜리
     * 목록은 나눠 준 것이 아니라 옮겨 적은 것이다.
     */
    private static List<String> normalizedSteps(List<String> steps) {
        if (steps == null) {
            return List.of();
        }
        return steps.stream()
                .filter(step -> step != null && !step.isBlank())
                .map(String::strip)
                .distinct()
                .limit(MAX_STEPS)
                .toList();
    }

    public static ScheduleProposal pending(
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft draft,
            InterpretationTrace trace) {
        return pending(
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                draft,
                trace,
                List.of(),
                StepEdits.none(),
                null,
                0);
    }

    /** 하위 작업 칸까지 채운 새 제안. 더하기만 있는 제안은 줄이 없으면 성립하지 않아 처음부터 함께 넣는다. */
    public static ScheduleProposal pending(
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft draft,
            InterpretationTrace trace,
            List<String> additions,
            StepEdits edits,
            Integer room,
            int movedToNote) {
        return pending(
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                draft,
                trace,
                additions,
                edits,
                room,
                movedToNote,
                CourseEdits.none());
    }

    /** 코스 고치기까지 채운 새 제안. 코스 고치기는 반영할 줄이 없으면 성립하지 않아 처음부터 함께 넣는다. */
    public static ScheduleProposal pending(
            UUID userId,
            UUID groupId,
            ProposalType type,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            ProposalReviewReason reviewReason,
            double confidence,
            boolean truncated,
            String originalMessage,
            List<UUID> sourceAssetIds,
            ScheduleDraft draft,
            InterpretationTrace trace,
            List<String> additions,
            StepEdits edits,
            Integer room,
            int movedToNote,
            CourseEdits courseEdits) {
        return new ScheduleProposal(
                UuidV7.generate(),
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                ProposalStatus.PENDING,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                draft,
                additions,
                trace,
                edits,
                room,
                movedToNote,
                List.of(),
                TargetSearch.none(),
                UndoRecord.none(),
                null,
                courseEdits,
                ProposalTeam.none(),
                null);
    }

    public ScheduleProposal accepted() {
        return resolvedAs(ProposalStatus.ACCEPTED);
    }

    /** 모임 연동에서 나온 제안으로 적는다. 해석이 저장하기 전에 부른다. */
    public ScheduleProposal forTeam(ProposalTeam team) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /**
     * 나에게 온 모임 일정 참여 요청에 답하는 카드. 대상이 정해졌으면 {@code targets}, 애매하면 고를 후보 {@code candidates}(대상
     * 고르기 그대로). 늘 확인 받는다 — 불참은 만든 사람에게 알림이 간다. 초안은 카드에 보일 제목·때일 뿐이다.
     *
     * @param answer {@code JOIN}·{@code DECLINE}, 확신하지 못했으면 비어 있다
     */
    public static ScheduleProposal answeringInvite(
            UUID userId,
            UUID groupId,
            List<UUID> targets,
            List<UUID> candidates,
            String answer,
            ProposalReviewReason reason,
            double confidence,
            String originalMessage,
            ScheduleDraft shown,
            InterpretationTrace trace) {
        return pending(
                        userId,
                        groupId,
                        ProposalType.ANSWER_INVITE,
                        targets,
                        candidates,
                        reason,
                        confidence,
                        false,
                        originalMessage,
                        List.of(),
                        shown,
                        trace)
                .withInviteAnswer(answer);
    }

    /** 답을 바꾼 사본 — 받아들일 때 사용자가 누른 버튼. */
    public ScheduleProposal withInviteAnswer(String answer) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                answer,
                acceptedEdited);
    }

    /** 원문을 뺀 사본 — 모임 방 턴을 대화에 실을 때 쓴다. 방의 글은 남이 쓴 것이라 대화에는 싣지 않는다(2026-10-28 Q1). */
    public ScheduleProposal withoutOriginalMessage() {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                null,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /** 모임 제안인지. 개인 경로(수락·거절·되돌리기)는 모임 제안을 찾지 못한다. */
    /** 이 모임 일정 참여 요청에 답하는 카드인가. */
    public boolean answersInvite(UUID scheduleId) {
        return type == ProposalType.ANSWER_INVITE && targetScheduleIds.contains(scheduleId);
    }

    public boolean ofTeam() {
        return team.present();
    }

    /**
     * 사용자가 후보 중에서 대상을 고른 제안. 서버가 정하지 못한 것을 사람이 정한 것이므로 후보 목록은
     * 더 이상 의미가 없어 비운다.
     *
     * <p><b>여러 개를 고를 수 있다.</b> 고른 대상 전부에 같은 명령이 적용된다.
     *
     * <p>이미 대상이 정해진 제안에는 쓰지 않는다 — 고를 이유가 없었던 것을 뒤늦게 바꾸는 길이 되면,
     * 사용자가 본 화면과 실제로 반영되는 일정이 어긋날 수 있다.
     *
     * <p>내놓지 않은 일정은 하나라도 섞여 있으면 통째로 거절한다. 걸러 내고 나머지만 반영하면 사용자가
     * 무엇이 반영됐는지 모른 채 화면을 떠나게 되고, 남의 일정 id를 실어 보내는 시도가 조용히 지나간다.
     */
    public ScheduleProposal targeting(List<UUID> chosen) {
        return targeting(chosen, List.of());
    }

    /**
     * {@link #targeting(List)}에 <b>내놓지 않았어도 고를 수 있는 일정</b>을 더한다. 서버가 대상을 정하지
     * 못한 제안에서는 사용자가 검색이나 그날 일정에서 직접 고를 수 있어야 한다 — 후보가 비었거나 빗나갔을 때
     * 갈 곳이 없으면 카드는 막다른 길이 된다.
     *
     * <p>{@code alsoPickable}은 <b>이 사용자의 쓰기 가능한 일정인지 이미 확인한 id</b>여야 한다. 그 확인은
     * 이 레코드가 할 수 없어 부르는 쪽({@link AcceptScheduleProposal})이 한다. 내놓은 후보는 처음부터 이 사용자의
     * 일정으로만 추려졌으므로 따로 확인하지 않는다.
     */
    public ScheduleProposal targeting(List<UUID> chosen, java.util.Collection<UUID> alsoPickable) {
        // 고른 것이 없으면 고를 것이 없었던 제안이다. 서버가 이미 대상을 정한 제안도 여기로 오므로
        // 아래 검사보다 먼저 빠져나간다 — 고르지 않은 수락이 "이미 골랐다"로 거절되면 안 된다.
        if (chosen == null || chosen.isEmpty()) {
            return this;
        }
        if (!targetScheduleIds.isEmpty()) {
            throw new ScheduleProposalTargetAlreadyChosenException(id);
        }
        chosen.stream()
                .filter(scheduleId -> !offers(scheduleId) && !alsoPickable.contains(scheduleId))
                .findFirst()
                .ifPresent(scheduleId -> {
                    throw new ScheduleProposalTargetNotOfferedException(id, scheduleId);
                });
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                chosen,
                List.of(),
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /** 서버가 내민 고를 후보인지. */
    public boolean offers(UUID scheduleId) {
        return targetCandidateIds.contains(scheduleId);
    }

    /** 대상을 어떻게 가리켰는지를 붙인 사본. 제안을 만든 직후에 쓴다. */
    public ScheduleProposal withTargetSearch(TargetSearch search) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                search,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /**
     * 자리가 모자라 사용자가 <b>더할 줄을 골라</b> 받아들인 제안. 고른 것이 없으면 내놓은 그대로다.
     *
     * <p>내놓지 않은 줄은 하나라도 섞이면 통째로 거절한다 — 대상 고르기({@link #targeting})와 같은 이유다.
     */
    public ScheduleProposal choosingSteps(List<String> chosen) {
        if (chosen == null || chosen.isEmpty() || !type.touchesSteps()) {
            return this;
        }
        List<String> picked = chosen.stream()
                .filter(step -> step != null && !step.isBlank())
                .map(String::strip)
                .distinct()
                .toList();
        if (!proposedSteps.containsAll(picked)) {
            throw new ScheduleProposalStepNotOfferedException(id);
        }
        return withSteps(picked, stepEdits, stepRoom, stepsMovedToNote);
    }

    /** 하위 작업 칸을 채운 사본. 해석이 제안을 만든 직후에 쓴다. */
    public ScheduleProposal withSteps(List<String> additions, StepEdits edits, Integer room, int movedToNote) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                additions,
                trace,
                edits,
                room,
                movedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /** 반영하기 직전의 하위 작업 목록을 남긴 사본. 되돌리기의 재료다. */
    public ScheduleProposal withStepsBefore(List<StepLine> before) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                before,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /**
     * 지운 일정의 기록과 되돌리기 기한을 붙인 사본. 취소를 반영한 직후에 쓴다. 지운 것이 없으면 그대로다.
     */
    public ScheduleProposal withUndo(UndoRecord record) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                record,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /**
     * 되돌린 제안. 반영된 취소만 되돌릴 수 있다 — 판정과 기한은 {@code UndoScheduleProposal}이 하고, 여기서는 상태와
     * 되돌린 때만 옮긴다.
     */
    public ScheduleProposal reverted(java.time.Instant at) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                ProposalStatus.REVERTED,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo.reverted(at),
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /** 묶음에 넣은 사본. 혼자였던 제안에 이어서 불러온 제안이 붙을 때 쓴다. */
    public ScheduleProposal inGroup(UUID group) {
        return new ScheduleProposal(
                id,
                userId,
                group,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    /** 코스 고치기를 채운 사본. 해석이 제안을 만든 직후와, 반영하기 직전의 코스를 남길 때 쓴다. */
    public ScheduleProposal withCourseEdits(CourseEdits edits) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                status,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                edits,
                team,
                inviteAnswer,
                acceptedEdited);
    }

    public ScheduleProposal rejected() {
        return resolvedAs(ProposalStatus.REJECTED);
    }

    private ScheduleProposal resolvedAs(ProposalStatus resolution) {
        if (status != ProposalStatus.PENDING) {
            throw new ScheduleProposalAlreadyResolvedException(id, status);
        }
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                type,
                targetScheduleIds,
                targetCandidateIds,
                resolution,
                reviewReason,
                confidence,
                truncated,
                originalMessage,
                sourceAssetIds,
                proposedSchedule,
                // **채울 하위 작업을 들고 간다.** 상태만 바꾸는 사본이 이것을 비우면, ADD_STEPS 제안은
                // 나눌 것이 없다는 뜻이 되어 생성자가 막는다 — 수락도 무시도 422로 떨어졌다.
                proposedSteps,
                trace,
                stepEdits,
                stepRoom,
                stepsMovedToNote,
                stepsBefore,
                targetSearch,
                undo,
                correctedById,
                courseEdits,
                team,
                inviteAnswer,
                acceptedEdited);
    }
}
