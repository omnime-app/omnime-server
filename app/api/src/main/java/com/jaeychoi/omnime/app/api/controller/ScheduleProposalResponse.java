package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.jaeychoi.omnime.app.api.config.ProposalChangePreview;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Candidate;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftLunar;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseUnmatched;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * AI 제안 한 건. 해석 직후({@code InterpretationController})와 인박스 목록이 같은 모양을 쓴다.
 *
 * <p>{@code groupId}는 같은 입력에서 함께 나온 제안들을 묶는다 — 시간표 사진 한 장이 제안 다섯 건이
 * 되면 사용자는 그것을 한 덩어리로 본다. 한 건짜리 해석에는 묶을 것이 없어 비어 있다.
 *
 * <p>{@code truncated}는 입력에 서버 상한보다 많은 일정이 있었다는 뜻이다. 이 값을 내려보내지 않으면
 * 초과분이 조용히 사라지고, 그건 한 건만 뽑던 시절의 버그를 상한만 옮겨 되풀이하는 것이다.
 *
 * <p>{@code targetCandidates}는 <b>사용자가 고를 후보</b>다. 그럴듯한 일정이 둘 이상이라 서버가 하나를
 * 정하지 못했을 때만 차 있고({@code reviewReason}이 {@code TARGET_AMBIGUOUS}), 순서는 그럴듯한 것부터다.
 * 나머지 경우에는 <b>빈 배열</b>이다. 서버가 대상을 정하지 못한 제안은 후보 밖이어도 사용자 본인의 쓰기 가능한
 * 일정이면 수락할 때 고를 수 있다.
 *
 * <p>{@code targetScheduleIds}는 변경·취소가 가리키는 확정 일정들이다. 클라이언트는 이 id들로 지금 값을
 * 가져와 무엇이 어떻게 바뀌는지 그린다. 생성에는 <b>빈 배열</b>이고, 변경·취소인데 비어 있으면 서버가
 * 대상을 정하지 못한 것이라({@code reviewReason}이 {@code TARGET_AMBIGUOUS}) 사용자가 골라야 한다.
 *
 * <p>{@code targetScheduleId}는 그 <b>첫 대상</b>이다(없으면 null). 지금 사용자 폰에 깔린 빌드가 이
 * 필드를 읽어서 남겨 뒀을 뿐이라 <b>곧 지운다</b> — 대상이 여럿인 제안에서는 나머지를 보여주지 못하므로
 * 새 클라이언트는 {@code targetScheduleIds}를 읽는다.
 *
 * <p>{@code type}과 {@code reviewReason}은 서로 다른 축이다. 앞은 <b>무엇을 하자는 제안인지</b>
 * (생성·변경·취소)이고 뒤는 <b>왜 사용자에게 물었는지</b>다. {@code reviewReason}이 비어 있으면 확인
 * 없이 반영된 제안이다. 둘을 한 값으로 합치면 취소 제안이 "확인 필요"로만 내려가 클라이언트가 무엇을
 * 하자는 것인지 알 수 없게 된다.
 *
 * <p>{@code proposedSteps}는 더할 하위 작업이다 — 하위 작업 제안({@code ADD_STEPS}·{@code EDIT_STEPS})과, 하위
 * 작업을 함께 말한 생성에 있다. 다른 조치에서는 빈 배열이다.
 *
 * <p>{@code originalMessage}와 {@code sourceAssets}가 함께 "무엇을 보고 만든 제안인지"를 이룬다 — 앞은
 * 텍스트 근거, 뒤는 이미지 근거다. 텍스트만으로 만든 제안에서는 {@code sourceAssets}가 <b>빈 배열</b>이다
 * (null이 아니다). {@code sourceAssets}에 읽기 주소가 없는 이유는 {@link SourceAssetResponse}에 적어 뒀다.
 */
public record ScheduleProposalResponse(
        UUID id,
        /** 이 제안을 낳은 요청. 인박스에서 다시 보낼 때 이 id로 건다. 못 찾으면 비어 있다. */
        UUID requestId,
        /**
         * 그 요청을 <b>지금 다시 보낼 수 있는지.</b> 판정은 기록 화면이 쓰는 것과 같다 — 끝난
         * 요청이고, 그 자체가 재시도가 아니며, 아직 다시 보내지 않았을 때만 참이다.
         *
         * <p><b>이 값이 없으면 앱이 버튼을 지울 근거가 없다.</b> 재시도는 한 요청에 한 번뿐인데
         * 제안 카드는 그것을 모른 채 버튼을 계속 그렸고, 누를 때마다 409가 돌아왔다. 사용자에게는
         * 빠져나갈 길이 없는 카드가 남는다.
         */
        boolean retryable,
        UUID groupId,
        ProposalType type,
        List<UUID> targetScheduleIds,
        /** 첫 대상만 담는 옛 필드. 앱이 targetScheduleIds로 넘어가면 지운다. */
        UUID targetScheduleId,
        List<TargetCandidateResponse> targetCandidates,
        /**
         * 변경이 대상에서 왜 애매한지. {@code reviewReason}이 {@code CHANGE_UNCLEAR}일 때만 있다(그 밖에는 비어 있다). 옛 앱은
         * {@code reviewReason}만 보고 일반 확인 카드를 그리고, 새 앱이 이것으로 문구를 가른다 — {@code END_BEFORE_START}(끝이 시작보다 앞,
         * 수락해도 반영되지 않음) · {@code SERIES_DATE_FIXED}(반복 계열에 날짜를 못 박음, 범위를 보내지 않으면 이번 회차만 반영) ·
         * {@code OCCURRENCE_COLLIDES}(옮길 날에 같은 계열의 회차가 이미 있음) · {@code ANNIVERSARY_TIME}(기념일에 시각, 종일로 남김) ·
         * {@code MULTI_DAY_ALL_DAY_TIME}(여러 날 종일에 시각, 첫날 한 시간) · {@code NO_TIME_GIVEN}(시각 없이 종일 풀기, 0시부터 한 시간).
         * 수락하면 무엇이 되는지는 {@code targetAfter}가 보여 준다.
         */
        ChangeUnclearReason changeUnclearReason,
        /**
         * 정해진 대상({@code targetScheduleIds}) 중 반복 계열이 있는지. 새 앱은 "이번 회차만 / 모든 회차" 선택을 붙이고, 옛
         * 앱은 "모든 회차가 함께 바뀌어요" 경고를 붙인다 — 그런 제안은 자동 반영되지 않고 확인을 받는다.
         */
        boolean targetRecurring,
        /**
         * 반복 계열을 가리킨 변경·취소가 <b>이번 회차만</b>({@code THIS})인지 <b>전부</b>({@code ALL})인지 — 모델이 읽은 값.
         * 대상이 반복 계열일 때만 있고, 말하지 않았으면 {@code THIS}다(2026-09-24 결정 Q6). 그 밖에는 비어 있다.
         *
         * <p><b>반영은 수락 본문의 {@code occurrenceScope}가 정한다.</b> 새 앱(1.8.0~)은 이 값을 카드의 기본 선택으로 보여 주고
         * 사용자가 고른 값을 수락 본문에 실어 보낸다 — {@code THIS}면 {@code occurrenceDate}의 회차 하나에만 반영한다. 본문에 그
         * 칸이 없으면(옛 앱) 모든 회차에 반영한다. 이런 제안은 자동 반영되지 않고 언제나 확인을 받는다.
         */
        OccurrenceScope occurrenceScope,
        /**
         * {@code occurrenceScope}가 가리키는 회차의 <b>원래 날짜</b>(사용자 시간대) — 회차 예외의 키. 서버가 대상을 정할 때
         * 고정해 둔 날짜이고(읽을 때마다 다시 세지 않는다), "이번 회차만" 수락이 이 회차에 반영한다. 고정하기 전의 옛 제안은
         * 기간을 말했으면 그 안의 첫 회차, 아니면 지금 이후 다음 회차로 센다(회차 예외 반영). 대상이 반복 계열일 때만 있다.
         */
        LocalDate occurrenceDate,
        /**
         * 대기 중인 변경({@code UPDATE}) 제안을 반영하면 <b>대상이 어떻게 되는지</b> — 서버가 반영과 같은 계산으로 센 시작·끝·종일이다.
         * 카드의 "바뀐 뒤" 줄은 이 값을 그대로 그린다(스스로 계산하지 않는다 — 끝·종일·시간대·여정 접기가 어긋났다, 2026-09-29).
         *
         * <p>원소는 일정({@code scheduleId})마다, 반복 계열이면 범위({@code occurrenceScope})마다 하나다. 대상({@code targetScheduleIds})과
         * 고를 후보 모두 있다 — 사용자가 고른 일정의 바뀐 뒤도 바로 그린다. 반복 계열은 {@code ALL}(모든 회차에 반영했을 때
         * 가리킨 회차의 모습)과 {@code THIS}(이번 회차만)가 함께 오고, 앱은 사용자가 고른 범위의 원소를 그린다. 반복이 아니면 범위가
         * 비어 있는 원소 하나다.
         *
         * <p>시각을 바꾸지 않는 변경(이름·장소만), 이미 정해진 제안, 변경이 아닌 제안에는 <b>빈 배열</b>이다. 종류만 바꾸는 변경은 여정
         * 종류로 옮겨 하루 종일로 접힐 때만 온다. 옛 앱은 이 칸을 모른다.
         */
        @NotNull List<TargetAfterResponse> targetAfter,
        /**
         * 변경이 말한 종류 이름을 사용자의 종류에서 <b>찾지 못했을 때</b> 그 이름. 그 항목만 빼고 나머지를 제안한다 — 앱은
         * "‘{이름}’ 종류를 찾지 못했어요."를 붙인다. 찾았으면 {@code proposedSchedule.newCategoryId}가 차고 이 칸은 비어 있다.
         */
        String categoryNotFound,
        /**
         * 처리 상태. <b>{@code REVERTED}는 싣지 않는다</b> — 이미 나가 있는 앱이 모르는 상태를 대기로 읽어 기록에 "대기
         * 중"을 그리기 때문이다. 되돌린 제안은 {@code REJECTED}로 나가고 {@link #revertedAt}이 찬다.
         *
         * <p>{@code CORRECTED}는 대기 중인 새 일정 제안을 AI 대화에서 고쳐 말해("아니 4시로") <b>고친 제안이 새로 생긴</b> 옛 제안이다.
         * 새 제안은 {@link #correctedById}다. 수락·무시할 수 없고(409 {@code PROPOSAL_ALREADY_RESOLVED}) 대기 목록에 나오지 않으며,
         * 대화({@code GET /v1/ai-conversation})에는 남는다 — 앱이 "고쳐졌어요"로 접는다.
         */
        ProposalStatus status,
        /**
         * 사람이 카드의 [수정하기]로 연 앱 화면에서 <b>고친 값으로</b> 받아들였는지 — {@code accept-edited}(새 일정)·
         * {@code accept-edited-change}(변경)·{@code accept-edited-steps}(하위 작업)·{@code accept-edited-course}(코스)로 수락했다. 그때만
         * 참이고 {@code status}는 그냥 받아들인 것과 같은 {@code ACCEPTED}다(옛 앱이 모르는 상태를 대기로 읽어 상태로 가르지 않는다). 앱은 이
         * 값으로 접힌 줄에 "화면에서 저장했어요"를 띄운다. 다시 불러와도, 대화·받은함·제안 모음 어디서 읽어도 같다.
         */
        boolean acceptedEdited,
        /** 제안으로 지운 일정을 되돌린 때. 되돌린 제안에만 있다 — 이 값이 있으면 {@code status}의 REJECTED는 "되돌림"이다. */
        Instant revertedAt,
        /**
         * 이 제안을 언제까지 되돌릴 수 있는지({@code POST /{id}/undo}). <b>반영된 취소</b>(지운 일정의 기록이 있을 때)와 <b>반영된 하위
         * 작업 더하기·고치기</b>({@code ADD_STEPS}·{@code EDIT_STEPS}, 고친 뒤 모습을 남겼을 때 — 2026-10-29부터 반영한 것)에만 있다.
         * 기한이 지났어도 싣는다(앱이 지금과 견준다). 되돌린 뒤·반영 전·다른 조치에는 비어 있다.
         *
         * <p>하위 작업은 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤으면(체크 포함) 되돌리기가 409 {@code STEPS_CHANGED}로 거절된다 — 이
         * 칸은 그것까지 미리 보지 않는다.
         */
        Instant undoableUntil,
        /** 이 제안을 고쳐 말해 새로 생긴 제안의 id. {@code status}가 {@code CORRECTED}일 때만 있다. */
        UUID correctedById,
        ProposalReviewReason reviewReason,
        double confidence,
        boolean truncated,
        /**
         * 이 제안을 만든 입력. <b>다시 보내며 덧붙인 한 줄은 여기 없다</b> — 저장된 원문에는 표식과
         * 함께 남아 있지만, 그 표식은 모델에게 하는 말이라 화면에 그대로 뜨면
         * {@code USER CORRECTION:}이 사용자에게 보인다.
         */
        String originalMessage,
        /** 다시 보내며 덧붙인 한 줄. 처음 보낸 요청에는 없다. */
        String hint,
        /**
         * {@code hint}와 같은 값이다 — 이 제안이 "다시 보내기"로 생긴 요청에서 나왔으면 사용자가 보탠 설명이고,
         * 아니면 비어 있다. 앱이 "다시 찾아본 결과" 카드에 보탠 설명을 칩으로 붙일 때 읽는 이름이다.
         * {@code hint}는 이미 나가 있는 앱을 위해 남긴다.
         */
        String userCorrection,
        List<SourceAssetResponse> sourceAssets,
        UUID scheduleId,
        /**
         * 이 제안에 <b>추천하는 종류</b>. AI가 읽어낸 성격에 맞는 사용자 종류를 서버가 고른 것이고,
         * 고를 근거가 모자라면 비어 있다 — 빗나간 추천은 없는 추천보다 나쁘다.
         *
         * <p>{@code proposedSchedule.categoryId}와 다른 칸인 이유는 뜻이 다르기 때문이다. 저쪽은
         * <b>AI가 말한 것</b>이라 언제나 비어 있고(모델은 사용자 종류를 보지 못한다), 이쪽은
         * <b>서버가 권하는 것</b>이다. 수락할 때 실제로 쓰이는 값은 사용자가 고른 것이다.
         *
         * <p><b>저장된 값이 아니라 지금 계산한 값이다.</b> 해석한 뒤에 종류를 지우거나 이름을 바꿀 수
         * 있어서, 박아 두면 없는 종류를 가리키는 추천이 인박스에 남는다.
         */
        UUID recommendedCategoryId,
        /**
         * 더할 하위 작업. 하위 작업 제안과, 하위 작업을 함께 말한 생성에만 차 있고 나머지에는 <b>빈 배열</b>이다.
         *
         * <p><b>초안이 아니라 여기 있는 이유</b>는 초안이 "일정 하나가 어떤 모양인가"를 말하는 자리이기
         * 때문이다. 하위 작업은 일정의 모양이 아니라 <b>이미 있는 일정에 얹을 것</b>이라
         * {@code targetScheduleIds}와 같은 층에 있어야 뜻이 맞는다.
         *
         * <p>이 칸이 없으면 앱은 "하위 작업을 추가할까요"라고만 묻고 <b>무엇을 추가하는지 보여주지
         * 못한다.</b> 내용을 모른 채 누르는 수락은 수락이 아니다.
         */
        @NotNull List<String> proposedSteps,
        /**
         * 있는 하위 작업을 어떻게 고칠지. {@link ProposalType#EDIT_STEPS}에만 차 있다. 줄은 <b>제목으로</b>
         * 가리킨다 — 줄의 id는 저장할 때마다 바뀐다.
         */
        @NotNull StepEditsResponse stepEdits,
        /**
         * 해석할 때 남아 있던 자리. <b>더할 줄보다 적을 때만</b> 있다 — 그때 앱은 넣을 줄을 이만큼 고르게 하고,
         * 고른 것을 수락 본문의 {@code stepTitles}로 보낸다. 0이면 더하기는 빠졌다.
         */
        Integer stepRoom,
        /** 한도를 넘거나 담을 곳이 없어 메모로 보낸 줄 수. 카드가 "n개는 메모에 적어 둘게요"라고 알린다. */
        int stepsMovedToNote,
        /**
         * 여정의 코스를 어떻게 고칠지. {@link ProposalType#EDIT_COURSE}에 차 있다 — 카드가 "＋ 더한 곳", "→ 바꾼 곳(전 → 후)",
         * "－ 뺀 곳"과, 찾지 못해 건너뛴 줄("‘카페’가 둘이라 고르지 못했어요", "‘경포대’를 찾지 못했어요")을 그린다. 대기 중인 새 여정을
         * 대화에서 고친 생성 제안이면 건너뛴 줄만 있다(고친 코스는 {@code proposedSchedule.courseStops}다). 그 밖에는 네 목록 모두
         * 빈 배열이다.
         */
        @NotNull CourseEditsResponse courseEdits,
        ProposedScheduleResponse proposedSchedule,
        /**
         * 모임 연동에서 온 제안이면 그 모임(카드 맨 위 꼬리표 — 이름·색). 개인 제안은 비어 있다. 모임 제안은 새 일정만 있고 "모임 일정으로"를
         * 누르면 {@code POST /v1/teams/{teamId}/proposals/{id}/accept}로 저장한다(개인 수락 경로는 404).
         *
         * <p>AI 대화에서 {@code @}으로 모임을 골라 요청한 새 일정도 이 꼬리표를 단다 — 개인 목록·대화에 나오지만 요청한 사람만 보고,
         * 받아들이는 길은 위와 같다. 고른 모임이 여럿이면 모임마다 제안 하나다(같은 묶음). 그사이 모임을 나갔거나 모임이 끝났으면
         * {@code name}은 빈 글이고 {@code color}는 비어 있다. 이때 {@code source}는 비어 있다.
         */
        TeamTagResponse team,
        /** 모임 제안의 출처 — 메신저와 방 이름(카드의 "Slack · general"). 개인 제안은 비어 있다. */
        ProposalSourceResponse source,
        /**
         * 참여 답 카드({@code type = ANSWER_INVITE}, "토요일 러닝 갈게")가 읽은 답 — {@code JOIN}·{@code DECLINE}. 비어 있으면 AI가
         * 확신하지 못했다(두 버튼을 다 둔다). 받아들이기는 개인 수락과 같은 주소에 누른 답({@code inviteAnswer})을 싣는다.
         */
        String inviteAnswer,
        /**
         * 참여 답 카드가 가리키는 참여 요청 — 정해졌으면 하나, 어느 것인지 정하지 못했으면 고를 후보 여럿(고른 것을
         * {@code targetScheduleIds}로 싣는다). 이 카드에는 {@code proposedSchedule}이 없다 — 옛 앱은 모르는 종류를 새 일정으로 읽어
         * 초안이 있으면 만들기 카드로 그린다. 다른 카드에는 비어 있다.
         */
        List<InviteRefResponse> invites) {

    /**
     * 참여 요청 하나 — 카드에 보일 제목·때와 모임. 처리한 카드는 그때 본 제목·때이고 모임은 비어 있을 수 있다.
     */
    public record InviteRefResponse(
            UUID scheduleId, String title, OffsetDateTime startAt, boolean allDay, TeamTagResponse team) {}

    /**
     * @param settings AI 대화에서 고른 모임에 만들 일정의 설정(말에서 읽고 서버가 멤버에 맞춘 것). 모임 연동 제안·설정이 생기기 전의
     *     제안에는 없다 — 그때 앱은 확인 시트를 연다
     */
    public record TeamTagResponse(UUID id, String name, String color, AskedTeamSettingsResponse settings) {

        public TeamTagResponse(UUID id, String name, String color) {
            this(id, name, color, null);
        }
    }

    /**
     * 카드가 그대로 보여 주고 [보내기]가 그대로 보내는 모임 설정. 본문은 받아들이기({@code POST /v1/teams/{teamId}/proposals/{id}/accept})의
     * {@code categoryType}·{@code audience}·{@code targetUserIds}·{@code applyOpen}·{@code participantsCanEdit}로 옮기면 된다.
     *
     * @param audience {@code ALL} 모든 멤버 · {@code SELECTED} 고른 멤버({@code members})
     * @param members 고른 멤버와 지금 별명. 모든 멤버면 비어 있다
     * @param unmatchedNames 모임 멤버에 맞추지 못한 이름(말한 그대로). 있으면 {@code sendable}이 거짓 — [수정하기]에서 고른다
     * @param sendable 카드에서 [보내기]로 그대로 보낼 수 있다
     */
    public record AskedTeamSettingsResponse(
            String categoryType,
            String audience,
            List<MemberRef> members,
            List<String> unmatchedNames,
            boolean applyOpen,
            boolean participantsCanEdit,
            boolean sendable) {}

    /** 이름은 지금 별명. 그사이 탈퇴해 이름을 모르면 빈 글이다. */
    public record MemberRef(UUID id, String name) {}

    /** 모임 제안이 어느 메신저의 어느 방에서 왔는지. 방 이름은 못 찾았으면 비어 있다. */
    public record ProposalSourceResponse(String providerKey, String roomName) {}

    /** 이름 바꾸기·지우기·체크·체크 풀기. 비었으면 네 목록 모두 빈 배열이다. */
    public record StepEditsResponse(
            @NotNull List<StepRenameResponse> renames,
            @NotNull List<String> removals,
            @NotNull List<String> checks,
            @NotNull List<String> unchecks) {

        static StepEditsResponse from(StepEdits edits) {
            return new StepEditsResponse(
                    edits.renames().stream()
                            .map(rename -> new StepRenameResponse(rename.from(), rename.to()))
                            .toList(),
                    edits.removals(),
                    edits.checks(),
                    edits.unchecks());
        }
    }

    public record StepRenameResponse(String from, String to) {}

    /**
     * 코스 고치기. 목록마다 사용자가 말한 차례다.
     *
     * <p><b>여정이 정해지기 전</b>({@code reviewReason}이 {@code TARGET_*})에는 곳을 아직 코스에 맞추지 않았다 — {@code stopId}·
     * {@code before}·{@code after}가 비고 {@code said}·{@code set}만 있다. 사용자가 여정을 고르면 수락하는 순간 그 코스에서 찾는다.
     * 여정이 정해졌으면 맞춘 줄마다 {@code before}·{@code after}가 있고, 못 맞춘 줄은 {@code unmatched}로 빠져 있다.
     */
    public record CourseEditsResponse(
            /** 더할 곳. 날을 말하지 않았으면 여정의 첫 날, 시각 없음. 기간 밖의 날도 온다(앱이 "기간 밖 코스"로 보여 준다). */
            @NotNull List<CourseStopEditResponse> added,
            @NotNull List<CourseChangeResponse> changed,
            @NotNull List<CourseRemovalResponse> removed,
            /** 찾지 못해 건너뛴 줄. 있으면 {@code reviewReason}이 {@code COURSE_UNMATCHED}다. */
            @NotNull List<CourseUnmatchedResponse> unmatched) {

        static CourseEditsResponse from(CourseEdits edits) {
            return new CourseEditsResponse(
                    edits.lines().stream()
                            .filter(line -> line.kind() == CourseEdit.Kind.ADD)
                            .map(line -> CourseStopEditResponse.of(line.set()))
                            .toList(),
                    edits.lines().stream()
                            .filter(line -> line.kind() == CourseEdit.Kind.CHANGE)
                            .map(line -> new CourseChangeResponse(
                                    line.stopId(),
                                    CourseSaidResponse.of(line.said()),
                                    CourseStopEditResponse.of(line.set()),
                                    CourseStopEditResponse.of(line.before()),
                                    CourseStopEditResponse.of(line.after())))
                            .toList(),
                    edits.lines().stream()
                            .filter(line -> line.kind() == CourseEdit.Kind.REMOVE)
                            .map(line -> new CourseRemovalResponse(
                                    line.stopId(),
                                    CourseSaidResponse.of(line.said()),
                                    CourseStopEditResponse.of(line.before())))
                            .toList(),
                    edits.unmatched().stream()
                            .map(missed -> new CourseUnmatchedResponse(
                                    missed.kind(), CourseSaidResponse.of(missed.said()), missed.reason()))
                            .toList());
        }
    }

    /**
     * 코스의 곳 하나, 또는 바꿀 칸. 바꿀 칸({@code set})에서 빈 칸은 "안 바뀐다"이다. {@code tripDay}는 여정의 몇째 날(1이 첫 날)로,
     * 여정을 정하기 전이라 날짜로 풀지 못했을 때만 있다.
     */
    public record CourseStopEditResponse(
            LocalDate day,
            Integer tripDay,
            /** {@code HH:mm}. 없으면 그날의 "시간 미정"(또는 바꾸지 않음)이다. */
            @JsonFormat(pattern = "HH:mm") LocalTime time,
            String title,
            String location) {

        static CourseStopEditResponse of(CourseStopSet set) {
            return set == null
                    ? null
                    : new CourseStopEditResponse(set.day(), set.tripDay(), set.time(), set.title(), set.location());
        }

        static CourseStopEditResponse of(DraftCourseStop stop) {
            return stop == null
                    ? null
                    : new CourseStopEditResponse(stop.day(), null, stop.time(), stop.title(), stop.location());
        }
    }

    /** 사용자가 곳을 가리킨 말 — 이름과, 말했으면 날·시각. 카드가 "‘{title}’"로 인용한다. */
    public record CourseSaidResponse(
            @NotBlank String title, LocalDate day, Integer tripDay, @JsonFormat(pattern = "HH:mm") LocalTime time) {

        static CourseSaidResponse of(CourseStopWords said) {
            return said == null ? null : new CourseSaidResponse(said.title(), said.day(), said.tripDay(), said.time());
        }
    }

    /**
     * 바꿀 곳. {@code stopId}·{@code before}·{@code after}는 코스에서 찾아 맞췄을 때만 있다 — {@code before} → {@code after}가 카드의
     * "→" 줄이다. {@code set}은 바꾸는 칸만이다.
     */
    public record CourseChangeResponse(
            UUID stopId,
            @NotNull CourseSaidResponse said,
            @NotNull CourseStopEditResponse set,
            CourseStopEditResponse before,
            CourseStopEditResponse after) {}

    /** 뺄 곳. {@code stopId}·{@code before}는 코스에서 찾아 맞췄을 때만 있다. */
    public record CourseRemovalResponse(UUID stopId, @NotNull CourseSaidResponse said, CourseStopEditResponse before) {}

    /**
     * 찾지 못해 건너뛴 줄. {@code reason}이 {@code NOT_FOUND}면 "‘{title}’을 찾지 못했어요", {@code MANY}면 "‘{title}’이 둘 이상이라
     * 고르지 못했어요"다.
     */
    public record CourseUnmatchedResponse(
            @NotNull CourseEdit.Kind kind, @NotNull CourseSaidResponse said, @NotNull CourseUnmatched.Reason reason) {}

    /**
     * 대상 하나가 한 범위로 반영된 뒤. 앱은 {@code scheduleId} + {@code occurrenceScope}(반복이 아니면 비어 있음)로 찾는다.
     * {@code occurrenceDate}는 반복이면 이 모습이 가리키는 회차의 <b>바뀌기 전</b> 원래 날짜다 — 응답의 {@code occurrenceDate}·후보의
     * {@code occurrenceDate}와 같은 키이고, 계열을 날짜째 옮겨도 이 값은 바뀌지 않는다(시각은 옮겨 간 회차의 것이다).
     *
     * <p>{@code issue}가 있으면 이 범위로는 반영되지 않거나(종일에 분 이동, 끝이 시작보다 앞, 그 회차가 없음) 그 회차가 바뀐 계열에 남지
     * 않는다. 그때 {@code startAt}·{@code endAt}·{@code allDay}는 비어 있다. 끝은 끝을 적지 않은 종일 일정이면 비어 있을 수 있다.
     */
    public record TargetAfterResponse(
            @NotNull UUID scheduleId,
            OccurrenceScope occurrenceScope,
            LocalDate occurrenceDate,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            ProposalChangePreview.Issue issue) {

        static List<TargetAfterResponse> from(List<ProposalChangePreview.After> after) {
            return after.stream()
                    .map(one -> new TargetAfterResponse(
                            one.scheduleId(),
                            one.occurrenceScope(),
                            one.occurrenceDate(),
                            one.startAt(),
                            one.endAt(),
                            one.allDay(),
                            one.issue()))
                    .toList();
        }
    }

    static ScheduleProposalResponse from(
            ScheduleProposal proposal, List<Asset> sourceAssets, Targets targets, ProposalRequestState request) {
        return from(proposal, sourceAssets, targets, request, null, null);
    }

    /**
     * {@code scheduleId}는 수락한 제안이 실제로 무엇이 되었는지다. 제안은 자기가 무엇이 되었는지 알지
     * 못하고 링크는 일정 쪽에만 있어서, 이 값이 없으면 기록에서 확정된 일정으로 건너갈 수 없다.
     * 아직 수락하지 않은 제안에는 비어 있다.
     */
    static ScheduleProposalResponse from(
            ScheduleProposal proposal,
            List<Asset> sourceAssets,
            Targets targets,
            ProposalRequestState request,
            UUID scheduleId,
            UUID recommendedCategoryId) {
        return from(proposal, sourceAssets, targets, request, scheduleId, recommendedCategoryId, null);
    }

    /** 모임 제안이면 {@code team}에 모임 꼬리표를 싣는다. 개인 제안에는 비어 있다. */
    static ScheduleProposalResponse from(
            ScheduleProposal proposal,
            List<Asset> sourceAssets,
            Targets targets,
            ProposalRequestState request,
            UUID scheduleId,
            UUID recommendedCategoryId,
            TeamTagResponse team) {
        return from(proposal, sourceAssets, targets, request, scheduleId, recommendedCategoryId, team, null);
    }

    /** @param invites 참여 답 카드가 가리키는 참여 요청({@link InviteCards}). 다른 카드에는 비어 있다 */
    static ScheduleProposalResponse from(
            ScheduleProposal proposal,
            List<Asset> sourceAssets,
            Targets targets,
            ProposalRequestState request,
            UUID scheduleId,
            UUID recommendedCategoryId,
            TeamTagResponse team,
            List<InviteRefResponse> invites) {
        Targets found = targets == null ? Targets.NONE : targets;
        boolean answering = proposal.type() == ProposalType.ANSWER_INVITE;
        UserCorrection.Split said = UserCorrection.split(proposal.originalMessage());
        // 해석이 옛 앱 요청에서 새 칸을 이미 뺀다. 여기서 한 번 더 가리는 것은 그 약속이 어디서 새더라도 옛 앱에
        // "바뀌는 것 없음" 카드가 가지 않게 하려는 것이다. 요청을 찾지 못한 제안도 옛 앱 것으로 본다.
        boolean newFields = request != null && request.acceptsRenames();
        return new ScheduleProposalResponse(
                proposal.id(),
                request == null ? null : request.requestId(),
                request != null && request.retryable(),
                proposal.groupId(),
                proposal.type(),
                proposal.targetScheduleIds(),
                firstTargetOf(proposal),
                TargetCandidateResponse.from(found.candidates()),
                proposal.reviewReason() == ProposalReviewReason.CHANGE_UNCLEAR
                        ? proposal.targetSearch().changeUnclearReason()
                        : null,
                found.targetRecurring(),
                occurrenceScopeOf(proposal, found),
                found.targetRecurring() ? found.targetOccurrenceDate() : null,
                TargetAfterResponse.from(found.after()),
                proposal.type() == ProposalType.UPDATE && newFields
                        ? proposal.proposedSchedule().unmatchedCategory()
                        : null,
                proposal.status() == ProposalStatus.REVERTED ? ProposalStatus.REJECTED : proposal.status(),
                proposal.acceptedEdited(),
                proposal.undo().revertedAt(),
                undoableUntilOf(proposal),
                proposal.correctedById(),
                proposal.reviewReason(),
                proposal.confidence(),
                proposal.truncated(),
                said.input(),
                said.hint(),
                said.hint(),
                SourceAssetResponse.from(sourceAssets),
                scheduleId,
                recommendedCategoryId,
                proposal.proposedSteps(),
                StepEditsResponse.from(proposal.stepEdits()),
                proposal.stepRoom(),
                proposal.stepsMovedToNote(),
                CourseEditsResponse.from(proposal.courseEdits()),
                answering
                        ? null
                        : ProposedScheduleResponse.from(proposal.type(), proposal.proposedSchedule(), newFields),
                proposal.ofTeam() ? team : null,
                // AI 대화에서 고른 모임의 제안에는 메신저 출처가 없다.
                proposal.team().shared()
                        ? new ProposalSourceResponse(
                                proposal.team().providerKey(), proposal.team().roomName())
                        : null,
                answering ? proposal.inviteAnswer() : null,
                answering ? (invites == null ? List.of() : invites) : null);
    }

    /**
     * 반복 대상이면 말한 범위, 말하지 않았으면 이번 회차만. 반복 대상이 아니면 비어 있다. 반복 계열에 날짜를 못 박은 변경
     * ({@code SERIES_DATE_FIXED})은 이번 회차만이다 — 범위 없이 수락하면 그렇게 반영된다.
     */
    private static OccurrenceScope occurrenceScopeOf(ScheduleProposal proposal, Targets found) {
        if (!found.targetRecurring()
                || (proposal.type() != ProposalType.UPDATE && proposal.type() != ProposalType.CANCEL)) {
            return null;
        }
        if (proposal.reviewReason() == ProposalReviewReason.CHANGE_UNCLEAR
                && proposal.targetSearch().changeUnclearReason() == ChangeUnclearReason.SERIES_DATE_FIXED) {
            return OccurrenceScope.THIS;
        }
        ScheduleReference reference = proposal.targetSearch().reference();
        OccurrenceScope said = reference == null ? null : reference.occurrenceScope();
        return said == null ? OccurrenceScope.THIS : said;
    }

    private static Instant undoableUntilOf(ScheduleProposal proposal) {
        return UndoScheduleProposal.undoable(proposal) ? proposal.undo().undoableUntil() : null;
    }

    /** 옛 단수 필드를 채운다. 대상이 없으면 {@code null}이라 예전과 모양이 같다. */
    private static UUID firstTargetOf(ScheduleProposal proposal) {
        return proposal.targetScheduleIds().isEmpty()
                ? null
                : proposal.targetScheduleIds().getFirst();
    }

    /**
     * 확정 전 초안이라 대부분의 칸이 비어 있을 수 있다.
     *
     * <p><b>{@code title}조차 항상 있지는 않다.</b> 생성이면 만들 일정의 이름이지만, 변경·취소면
     * 대상을 가리키던 이름이고 "내일 일정 전부 미뤄줘"에는 댈 이름이 없다. 그때 화면이 보여줄 것은
     * 대상 일정 자신의 제목이거나 원문이다.
     *
     * <p><b>시각을 바꾸는 칸이 넷인 이유는 사용자가 아는 것이 네 가지이기 때문이다.</b> 날짜와 시각을
     * 둘 다 말했으면 {@code startAt}, 날짜만 절대로 말했으면 {@code date}, 날짜를 상대로 말했으면
     * {@code dateShiftDays}, 시각만 말했으면 {@code timeOfDay}다. <b>빈 칸은 "안 바뀐다"</b>는 뜻이라,
     * 그 값을 채우는 것은 반영 시점에 읽는 대상 일정이다. {@code allDay}가 {@code Boolean}인 것도
     * 같은 이유다 — {@code false}는 "종일이 아닌 것으로 바꿔라"라는 지시이지 무응답이 아니다.
     *
     * <p>{@code recurrence}는 사용자가 수락을 판단하는 근거라 응답에 싣는다. {@code startAt}은 반복
     * 일정에서 첫 회차를 가리킨다.
     *
     * <p><b>{@code kind}는 카테고리가 아니라 성격이다.</b> 모델은 사용자의 카테고리 목록을 보지 못하므로
     * {@code categoryId}는 여기서 언제나 비어 있고, 이 성격에 맞는 카테고리를 고르는 일은 목록을 들고
     * 있는 쪽이 한다. {@code PLAIN}은 "특별할 것 없음"이라 그 종류가 하나뿐일 때만 추천한다.
     */
    public record ProposedScheduleResponse(
            String title,
            OffsetDateTime startAt,
            /** 날짜만 바뀌는 변경이 옮겨 갈 절대 날짜. 시각은 대상 일정의 것을 그대로 지킨다. */
            LocalDate date,
            /** 상대로 말한 이동 일수. 음수는 앞당김. 대상마다 제 날짜에 더한다. */
            Integer dateShiftDays,
            /** 시각만 바뀌는 변경의 새 시각. 날짜는 대상 일정의 것을 지킨다. */
            LocalTime timeOfDay,
            /**
             * 분 단위로 말한 이동("30분 뒤로"는 30, "15분 당겨"는 −15). 반영하는 순간 대상의 시각에 더한다. {@code startAt}이나
             * {@code timeOfDay}가 함께 있으면 그쪽이 이긴다. 종일 일정에는 반영되지 않는다({@code ALL_DAY_TIME_SHIFT}).
             * 새 앱({@code acceptsRenames})에만 온다.
             */
            Integer timeShiftMinutes,
            /** 변경이 바꿀 새 제목. {@code title}(가리키던 이름)과 다르다. 새 앱({@code acceptsRenames})에만 온다. */
            String newTitle,
            /**
             * 변경이 옮겨 갈 종류 — 사용자가 말한 이름을 서버가 사용자 종류에서 맞춘 것. 새 앱({@code acceptsRenames})에만
             * 온다. 생성에는 없다(생성의 종류는 {@code recommendedCategoryId}로 권한다).
             */
            UUID newCategoryId,
            OffsetDateTime endAt,
            Boolean allDay,
            String location,
            String description,
            UUID categoryId,
            @NotNull DraftCategoryKind kind,
            @NotNull DraftRecurrence recurrence,
            /** 매주 반복이 도는 요일, 1=월..7=일. 매주가 아니면 빈 배열이다. */
            @NotNull List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            /** 기념일이 처음 있었던 해. 입력이 말하지 않았으면 비어 있고, 그때는 D-수만 보인다. */
            Integer anniversarySinceYear,
            /**
             * 새 여정({@code kind}가 {@code ITINERARY})이 함께 말한 코스, 입력이 말한 차례. 그 밖에는 <b>빈 배열</b>이다. 날을 대지 않은
             * 곳은 여정의 첫 날에 시각 없이 선다. <b>여정 기간 밖의 날도 그대로 온다</b> — 앱은 "기간 밖 코스"로 보여 주고, 수락해도
             * 그대로 저장된다. 수락하며 여정 종류를 고르지 않으면(여정 종류가 없거나 다른 종류를 고르면) 코스는 메모 줄로 들어간다.
             */
            @NotNull List<ProposedCourseStopResponse> courseStops,
            /** 모델이 상한보다 많은 곳을 말해 앞의 것만 담았는지. 앱이 "코스가 더 있었어요"라고 알린다. */
            boolean courseTruncated,
            /**
             * 변경({@code UPDATE})이 함께 바꾸는 설정 — 알림·메모·색·시간대·카테고리 빼기·반복 끝 지우기·기념일 칸·모임 일정의 성격과 참여자
             * 편집, 그리고 종류를 바꿔 사라지는 것. 그런 것이 없는 제안에는 비어 있다. 요청의 {@code acceptsRenames}와 상관없이 온다 — 더한 칸이라
             * 옛 앱은 모르는 칸으로 건너뛴다. 카드의 "전 → 후"는 대상 일정의 지금 값과 이 값으로 그린다.
             */
            ProposedSettingsResponse settings,
            /**
             * 사람이 음력으로 말한 날 — 일정 응답의 {@code lunar}와 같은 모양({@code calendar}·{@code month}·{@code day}·{@code leap}, 해는
             * 없다). 음력이 아니면 비어 있다. 생성({@code CREATE})이면 만들 일정의 음력 날이고 {@code startAt}이 그 날의 양력이다 — 첫 회차와 반복에
             * 맞춘 값이라(한 번뿐이면 그 날 정확히, 매년은 말한 그대로, 매월은 그 달) 앱은 상세의 "(음력 9월 20일)"과 폼 채우기에 그대로 쓴다. 수락하면
             * 일정이 이 음력 날을 갖는다. 변경({@code UPDATE})이면 "{@code date}로 옮겨 이 음력 날의 음력 일정으로"다(반영할 때 대상의 반복에
             * 맞춘다). 모임 일정 카드의 [수정하기]·보내기는 이 값을 {@code POST /v1/teams/{teamId}/schedules}의 {@code lunar}로 그대로 싣는다.
             */
            ScheduleController.LunarBody lunar) {

        /**
         * {@code newFields}가 거짓이면(옛 앱이 보낸 요청) 변경 제안의 새 칸(분 이동·새 제목·종류)을 싣지 않는다. 설정({@code settings})은
         * 이 표시와 상관없이 싣는다 — 에이전트가 낸 설정 바꾸기는 요청의 표시를 보지 않고 만들어지고, 그 칸만 가리면 새 앱이 "바뀌는 것
         * 없음" 카드를 그린다(2026-10-28 실측: 설정 문항 18건이 모두 빈 카드).
         */
        static ProposedScheduleResponse from(ProposalType type, ScheduleDraft draft, boolean newFields) {
            boolean change = type == ProposalType.UPDATE;
            boolean newChange = change && newFields;
            return new ProposedScheduleResponse(
                    draft.title(),
                    draft.startAt(),
                    draft.date(),
                    draft.dateShiftDays(),
                    draft.timeOfDay(),
                    newChange ? draft.timeShiftMinutes() : null,
                    newChange ? draft.newTitle() : null,
                    newChange ? draft.categoryId() : null,
                    draft.endAt(),
                    draft.allDay(),
                    draft.location(),
                    draft.description(),
                    change ? null : draft.categoryId(),
                    draft.kind(),
                    draft.recurrence(),
                    draft.recurrenceWeekdays(),
                    draft.recurrenceEndAt(),
                    draft.anniversarySinceYear(),
                    draft.course().stops().stream()
                            .map(ProposedCourseStopResponse::of)
                            .toList(),
                    draft.course().truncated(),
                    change ? ProposedSettingsResponse.of(draft.settings()) : null,
                    lunarOf(draft.lunar()));
        }

        private static ScheduleController.LunarBody lunarOf(DraftLunar lunar) {
            return lunar == null
                    ? null
                    : new ScheduleController.LunarBody(lunar.calendar(), lunar.month(), lunar.day(), lunar.leap());
        }
    }

    /**
     * 변경이 함께 바꾸는 설정. <b>빈 칸은 "그대로"다</b> — 온 칸만 카드에 "전 → 후" 줄로 그린다. 알림·색·메모·성격처럼 회차마다 다를 수
     * 없는 칸이라 반복 일정의 "이번 회차만"으로 받아들여도 계열 전체에 적는다.
     *
     * <p>{@code drops}는 종류(성격)를 바꾸면 보이지 않게 되는 것이다 — 카드가 빨간 경고 줄로 알린다. 값은 {@code STEPS}(하위 작업) ·
     * {@code COURSE_HIDDEN}(여정 코스) · {@code RECURRENCE}(반복이 끊김) · {@code STREAK}(연속 기록) · {@code CHECK}(체크칸)이고, 앱이 모르는
     * 값이 오면 건너뛴다. 지우는 것이 아니다 — 하위 작업은 할 일로, 코스는 여정으로 되돌리면 다시 보인다(모임 일정의 하위 작업은 메모로 옮긴다).
     */
    public record ProposedSettingsResponse(
            /** 바꾼 뒤의 알림 목록(시작 몇 분 전, 음수는 종일 일정의 그날 시각). 빈 배열이면 알림을 끈다. 지금 목록에 더한 것도 합친 뒤다. */
            List<Integer> reminderMinutesBeforeList,
            /** 메모(일정 설명) 끝에 붙일 글. */
            String notesAppend,
            /** 메모를 갈아 끼울 글. {@code notesAppend}와 함께 오면 갈아 끼운 뒤 붙인다. */
            String notesReplace,
            /** 일정 색, {@code #RRGGBB}. */
            String color,
            /** 일정의 시간대(IANA 이름, {@code America/New_York}). */
            String timezone,
            /** 참이면 카테고리를 뺀다. 아니면 비어 있다. */
            Boolean clearCategory,
            /** 참이면 반복이 끝나는 날을 지운다(계속 반복). 아니면 비어 있다. */
            Boolean clearRecurrenceEndAt,
            /** 기념일이 처음 있었던 해. */
            Integer anniversarySinceYear,
            /** 기념일의 며칠째 알림(100, 1000 …). 빈 배열이면 끈다. */
            List<Integer> milestoneDays,
            /** 모임 일정의 새 유형({@code PLAIN}·{@code TODO}·{@code CHALLENGE}·{@code ITINERARY}). 개인 일정의 종류는 {@code newCategoryId}다. */
            DraftCategoryKind teamCategoryType,
            /** 모임 일정의 "참여자도 수정할 수 있어요". */
            Boolean participantsCanEdit,
            /** 종류를 바꾸면 보이지 않게 되는 것. 없으면 빈 배열이다. */
            @NotNull List<String> drops) {

        static ProposedSettingsResponse of(DraftSettings settings) {
            if (settings.isEmpty() && settings.drops().isEmpty()) {
                return null;
            }
            return new ProposedSettingsResponse(
                    settings.reminders(),
                    settings.notesAppend(),
                    settings.notesReplace(),
                    settings.color(),
                    settings.timezone(),
                    settings.clearCategory() ? true : null,
                    settings.clearRepeatUntil() ? true : null,
                    settings.anniversarySinceYear(),
                    settings.milestoneDays(),
                    settings.teamKind(),
                    settings.participantsCanEdit(),
                    settings.drops());
        }
    }

    /**
     * 제안이 담은 코스 한 곳. 확정 코스({@code ScheduleController.CourseStopResponse})와 같은 모양이되 아직 저장한 줄이 아니라
     * id와 메모가 없다.
     */
    public record ProposedCourseStopResponse(
            @NotNull LocalDate day,
            /** {@code HH:mm}. 없으면 그날의 "시간 미정"이다. */
            @JsonFormat(pattern = "HH:mm") LocalTime time,
            @NotBlank String title,
            String location) {

        static ProposedCourseStopResponse of(DraftCourseStop stop) {
            return new ProposedCourseStopResponse(stop.day(), stop.time(), stop.title(), stop.location());
        }
    }

    /**
     * 고를 후보 하나. 사용자가 어느 일정인지 가리려면 제목과 시각이면 충분하다 — 목록에 일정의 모든
     * 필드를 실어 보낼 이유가 없다.
     *
     * <p>{@code recurring}과 {@code categoryKind}는 고르기 전에 알아야 하는 것이다. 반복 계열을 고르면 모든
     * 회차가 바뀌고, 하위 작업은 할 일({@code TODO}) 종류에만 넣을 수 있다 — 앱은 할 일이 아닌 일정을 흐리게 그리고
     * 고르면 "할 일로 바꿀까요?"를 묻는다. 종류가 없는 일정이면 {@code categoryKind}가 비어 있다.
     *
     * <p>반복 계열의 {@code startAt}·{@code endAt}은 <b>계열의 첫 회차가 아니라 가리킨 회차</b>다 — 제안이 기간을
     * 말했으면 그 안의 첫 회차, 아니면 지금 이후 다음 회차(계열이 끝났으면 첫 회차). 길이는 계열과 같다.
     *
     * <p>{@code completed}는 해낸 할 일인지다 — 회차가 하나뿐인 할 일(TODO 종류)에 완료 기록이 있으면 참이다. 앱은
     * 줄 설명에 "완료"를 붙인다. 날짜를 말하지 않은 요청에서는 이런 일정의 점수가 낮아 뒤로 간다.
     */
    public record TargetCandidateResponse(
            @NotNull UUID id,
            @NotBlank String title,
            @NotNull OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean recurring,
            CategoryType categoryKind,
            boolean completed,
            /**
             * 반복 계열이면 이 후보가 가리킨 회차의 원래 날짜({@code startAt}이 그 회차의 시각이다 — 옮긴 회차면 옮긴 시각).
             * 이 후보를 골라 "이번 회차만" 수락하면 수락 본문의 {@code occurrenceDates}에 이 값을 싣는다. 반복이 아니면 비어 있다.
             */
            LocalDate occurrenceDate) {

        static List<TargetCandidateResponse> from(List<Candidate> candidates) {
            return candidates == null
                    ? List.of()
                    : candidates.stream()
                            .map(candidate -> new TargetCandidateResponse(
                                    candidate.schedule().id(),
                                    candidate.schedule().title(),
                                    candidate.startAt(),
                                    candidate.endAt(),
                                    candidate.schedule().recurrence() != ScheduleRecurrence.NONE,
                                    candidate.categoryKind(),
                                    candidate.completed(),
                                    candidate.occurrenceDate()))
                            .toList();
        }
    }
}
