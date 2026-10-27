package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalTeam;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * AI 제안은 V1의 {@code interpretations} 테이블에 산다. {@code schedules.interpretation_id}가 이
 * 테이블을 참조하므로 제안과 해석을 다른 테이블로 나누지 않는다.
 *
 * <p>{@code prompt_version} / {@code model} / {@code result}는 이 제안을 만든 지시문의 이름, 답한
 * 모델, 그리고 모델이 돌려준 응답 원문이다. 셋이 함께 있어야 잘못 읽힌 제안의 원인을 추론이 아니라
 * 기록으로 좁힐 수 있다. 기록을 남기기 전에 저장된 행에는 없어서 전부 nullable이다.
 *
 * <p>{@code request}는 여전히 쓰지 않는다. 지시문 원문은 제안마다 거의 같고, 다른 부분(기준 시각)은
 * {@code prompt_version}과 {@code created_at}으로 되살릴 수 있다. 이 제안이 무엇을 보고 만들어졌는지는
 * {@code request}가 아니라 {@code interpretation_assets} 링크가 든다 — 자산은 실재하는 행이라 FK로
 * 지켜야 하고, jsonb에 담으면 자산이 지워진 뒤에도 죽은 id가 남는다.
 */
@Entity
@Table(name = "interpretations")
class ScheduleProposalEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** 같은 입력에서 함께 나온 제안들의 묶음. 한 건짜리 해석에는 묶을 것이 없어 비어 있다. */
    @Column(name = "group_id")
    private UUID groupId;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String status;

    /**
     * 이 제안을 사용자에게 물은 이유. <b>비어 있으면 묻지 않고 반영한 것</b>이다.
     *
     * <p>{@code type}과 다른 축이라 컬럼을 따로 둔다. 예전에는 신뢰도 미달이 {@code type}을
     * {@code NEEDS_REVIEW}로 덮어써서 그 제안이 원래 무엇이었는지가 사라졌다.
     */
    @Column(name = "review_reason")
    private String reviewReason;

    @Column(nullable = false)
    private double confidence;

    /** 입력에 상한보다 많은 일정이 있었는지. 묶음 전체의 성질이라 묶음의 모든 행이 같은 값을 든다. */
    @Column(nullable = false)
    private boolean truncated;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "model")
    private String model;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "result_enc")
    private SealedText resultEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "original_message_enc")
    private SealedText originalMessageEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_title_enc")
    private SealedText proposedTitleEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_description_enc")
    private SealedText proposedDescriptionEnc;

    /**
     * 채울 하위 작업. <b>줄바꿈으로 이어</b> 한 칸에 둔다 — 제목은 한 줄짜리로 다듬어져 저장되므로
     * 구분자가 본문에 섞이지 않고, 배열 타입을 들이는 값보다 싸다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_steps_enc")
    private SealedText proposedSteps;

    /**
     * 있는 하위 작업을 어떻게 고칠지(이름 바꾸기·지우기·체크·체크 풀기). 네 목록이라 JSON 한 칸에 둔다 — 줄
     * 제목은 사용자가 쓴 글이라 다른 본문처럼 봉인한다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "step_edits_enc")
    private SealedText stepEdits;

    /** 해석할 때 남아 있던 자리. 더할 줄보다 적을 때만 있다. */
    @Column(name = "step_room")
    private Integer stepRoom;

    /** 한도를 넘거나 담을 곳이 없어 메모로 보낸 줄 수. */
    @Column(name = "steps_moved_to_note", nullable = false)
    private int stepsMovedToNote;

    /** 반영하기 직전의 하위 작업 목록(제목·해낸 여부). 되돌리기의 재료다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "steps_before_enc")
    private SealedText stepsBefore;

    /**
     * 대상을 찾은 조건과 요청의 출처. <b>다시 찾기의 재료</b>다 — 찾다가 고장 난 제안을 AI를 다시 부르지 않고
     * 같은 조건으로 다시 찾는다. 검색어와 장소는 사용자가 쓴 글이라 봉인한다. 생성과, 이 칸이 생기기 전의
     * 제안에는 없다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "target_reference_enc")
    private SealedText targetReference;

    /** 대상을 왜 못 찾았는지. {@code review_reason}이 {@code TARGET_NOT_FOUND}일 때만 있다. */
    @Column(name = "target_not_found_reason")
    private String targetNotFoundReason;

    /** 비슷한 일정을 말한 기간 밖(앞뒤로 넓힌 기간)에서 찾았는지. */
    @Column(name = "target_search_widened", nullable = false)
    private boolean targetSearchWidened;

    /**
     * 못 찾았을 때 검색어가 가리킨 바꿀 수 없는 일정(공휴일·가져온 일정). JSON이고, 가져온 일정의 제목은 사용자 달력의
     * 글이라 봉인한다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "target_blocked_match_enc")
    private SealedText targetBlockedMatch;

    /** 찾을 때 대상·후보·비슷한 일정 각각의 시각. 수락할 때 그 사이 바뀌었는지 견준다. 시각뿐이라 봉인하지 않는다. */
    @Column(name = "target_snapshots")
    private String targetSnapshots;

    /** "전부" 취소가 상한에서 잘려 남겨 둔 수. 0이면 잘리지 않았다. */
    @Column(name = "target_remaining_count", nullable = false)
    private int targetRemainingCount;

    /** "그거·방금 만든 일정"으로 가리킨 제안에서 서버가 무엇을 보고 대상을 골랐는지. 그 밖에는 비어 있다. */
    @Column(name = "target_picked_by")
    private String targetPickedBy;

    /** 변경이 정해진 대상에서 왜 애매한지. {@code review_reason}이 {@code CHANGE_UNCLEAR}일 때만 있다. */
    @Column(name = "change_unclear_reason")
    private String changeUnclearReason;

    /** 제안으로 지운 일정의 전체 사본들. 되돌리기의 재료다. 사용자가 쓴 글이라 봉인한다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "cancelled_copies_enc")
    private SealedText cancelledCopies;

    /** 되돌릴 수 있는 마지막 시각. 반영할 때 정해 둔다. */
    @Column(name = "undoable_until")
    private OffsetDateTime undoableUntil;

    @Column(name = "reverted_at")
    private OffsetDateTime revertedAt;

    /** 고쳐 말해 새로 생긴 제안. {@code CORRECTED}인 제안에만 있다. */
    @Column(name = "corrected_by_id")
    private UUID correctedById;

    /**
     * 대화에서 "그거 넣지 마"로 이 카드를 닫은 요청(잡). 도메인 모델에 없는 칸이라 <b>저장으로는 쓰지 않는다</b> — 행 전체를 다시 쓰는
     * {@code save}가 비워 버리지 않게 넣기·고치기에서 빼고, 닫는 조건부 UPDATE({@link ScheduleProposalJpaRepository#markDismissed})만
     * 적는다. 대화 목록이 요청마다 닫은 카드를 읽는 데 쓴다.
     */
    @Column(name = "dismissed_by_request_id", insertable = false, updatable = false)
    private UUID dismissedByRequestId;

    @Column(name = "proposed_start_at")
    private OffsetDateTime proposedStartAt;

    /**
     * 날짜만 말한 변경이 옮겨 갈 <b>절대</b> 날짜. 시각은 대상 일정의 것을 그대로 쓰므로 여기에는
     * 날짜만 있고, 컬럼도 {@code TIMESTAMPTZ}가 아니라 {@code DATE}다.
     */
    @Column(name = "proposed_date")
    private LocalDate proposedDate;

    /**
     * <b>상대로</b> 말한 이동 일수. 음수는 앞당김이다.
     *
     * <p>절대 날짜와 따로 두는 이유는 기준이 다르기 때문이다 — 절대 날짜는 대상 전부를 같은 날로
     * 몰지만, 이 값은 대상마다 제 날짜에 더해 서로의 간격을 지킨다. "내일 일정 전부 열흘 뒤로"에서
     * 그 차이가 그대로 드러난다.
     */
    @Column(name = "proposed_date_shift_days")
    private Integer proposedDateShiftDays;

    /**
     * 시각만 말한 변경의 새 시각. 날짜는 대상 일정의 것을 지킨다.
     *
     * <p>이 칸이 없으면 "발표 준비 3시로 옮겨줘"가 통째로 버려진다 — 대상의 날짜를 모르니 모델이
     * {@code startAt}을 만들 수 없기 때문이다.
     */
    @Column(name = "proposed_time_of_day")
    private LocalTime proposedTimeOfDay;

    /**
     * 분 단위로 말한 이동, 음수는 앞당김. 날짜 이동처럼 반영하는 순간 대상의 시각에 더한다. 시작 시각이나 시각만 말한
     * 칸이 함께 있으면 그쪽이 이긴다.
     */
    @Column(name = "proposed_time_shift_minutes")
    private Integer proposedTimeShiftMinutes;

    /** 변경이 바꿀 새 제목. 가리키던 이름({@code proposed_title_enc})과 다른 칸이다. 사용자가 쓴 글이라 봉인한다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_new_title_enc")
    private SealedText proposedNewTitleEnc;

    /** 변경이 말한 종류 이름을 사용자 목록에서 못 맞췄을 때 그 이름. 사용자가 쓴 글이라 봉인한다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_category_miss_enc")
    private SealedText proposedCategoryMissEnc;

    @Column(name = "proposed_end_at")
    private OffsetDateTime proposedEndAt;

    /**
     * 생성이면 종일 여부, 변경이면 종일로/에서 전환하라는 지시다. <b>{@code null}은 "안 바뀐다"</b>는
     * 뜻이라 nullable이어야 한다 — {@code false}는 "종일이 아닌 것으로 바꿔라"라는 다른 말이다.
     */
    @Column(name = "proposed_all_day")
    private Boolean proposedAllDay;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_location_enc")
    private SealedText proposedLocationEnc;

    /** 생성에서는 언제나 비어 있고(수락하며 고른다), 변경에서는 옮겨 갈 종류다 — 모델이 말한 이름을 맞춘 결과. */
    @Column(name = "proposed_category_id")
    private UUID proposedCategoryId;

    /**
     * AI가 읽어낸 <b>성격</b>. 카테고리가 아니다 — 모델은 사용자의 카테고리 목록을 보지 못한다.
     * 이 다섯 낱말 중 하나를 사용자의 카테고리로 옮기는 일은 목록을 들고 있는 쪽이 한다.
     */
    @Column(name = "proposed_kind")
    private String proposedKind;

    @Column(name = "proposed_recurrence", nullable = false)
    private String proposedRecurrence;

    /**
     * 매주 반복이 도는 요일, 1=월..7=일. {@code schedules.recurrence_weekdays}와 같은 모양이라
     * 수락할 때 번역 없이 옮겨 실린다.
     */
    @Column(name = "proposed_recurrence_weekdays")
    private String proposedRecurrenceWeekdays;

    @Column(name = "proposed_anniversary_since_year")
    private Integer proposedAnniversarySinceYear;

    @Column(name = "proposed_recurrence_end_at")
    private OffsetDateTime proposedRecurrenceEndAt;

    /** 새 여정의 코스 — {@link StoredCourseStop} 목록 JSON. 사용자가 말한 곳이라 봉인한다. 여정 제안에만 있다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_course_enc")
    private SealedText proposedCourse;

    /** 모델이 상한보다 많은 곳을 말해 앞의 것만 남겼는지. */
    @Column(name = "proposed_course_truncated", nullable = false)
    private boolean proposedCourseTruncated;

    /**
     * 있는 여정의 코스를 어떻게 고칠지 — 고칠 줄과 찾지 못해 건너뛴 줄({@link StoredCourseEdits}). 사용자가 말한 곳이라 봉인한다.
     * 코스 고치기 제안과, 대기 중인 새 여정을 대화에서 고친 제안에만 있다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "course_edits_enc")
    private SealedText courseEdits;

    /** 코스 고치기를 반영하기 직전의 코스. 되돌리기의 재료다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "course_before_enc")
    private SealedText courseBefore;

    /** 모임 연동에서 나온 제안의 모임. 개인 제안은 비어 있다. 개인 조회는 전부 이 칸이 빈 줄만 본다. */
    @Column(name = "team_id")
    private UUID teamId;

    /** 모임 제안의 출처 사본 — 메신저. 연동이 해제돼도 남는다. */
    @Column(name = "source_provider_key")
    private String sourceProviderKey;

    /** 모임 제안의 출처 사본 — 제공자 안의 방 id. */
    @Column(name = "source_room_id")
    private String sourceRoomId;

    /** 모임 제안의 출처 사본 — 고른 방의 이름. {@code integration_rooms.name}처럼 평문이다. */
    @Column(name = "source_room_name")
    private String sourceRoomName;

    /** 모임 제안을 처리한 멤버. 자동이면 비어 있다. */
    @Column(name = "resolved_by")
    private UUID resolvedBy;

    /**
     * AI 대화에서 고른 모임 — 받아들이면 이 모임의 일정이 된다. {@code team_id}와 달리 요청한 사람만 보는 제안이라 개인 조회에 남는다.
     * 둘 중 하나만 찬다.
     */
    @Column(name = "asked_team_id")
    private UUID askedTeamId;

    /**
     * 고른 모임에 만들 일정의 설정 — 함께할 멤버·못 맞춘 이름·신청·참여자 편집·유형({@link StoredAskedTeamSettings}). 못 맞춘 이름이
     * 사용자가 말한 것이라 봉인한다. 모임을 고른 제안에만 있다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "asked_team_settings_enc")
    private SealedText askedTeamSettings;

    /** 참여 답 카드가 읽은 답(JOIN·DECLINE). 그 밖의 종류와 확신하지 못한 답에는 비어 있다. */
    @Column(name = "proposed_answer")
    private String proposedAnswer;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ScheduleProposalEntity() {}

    private ScheduleProposalEntity(ScheduleProposal proposal) {
        ScheduleDraft draft = proposal.proposedSchedule();
        this.id = proposal.id();
        this.userId = proposal.userId();
        this.groupId = proposal.groupId();
        this.type = proposal.type().name();
        this.status = proposal.status().name();
        this.reviewReason =
                proposal.reviewReason() == null ? null : proposal.reviewReason().name();
        this.confidence = proposal.confidence();
        this.truncated = proposal.truncated();
        this.promptVersion = proposal.trace().promptVersion();
        this.model = proposal.trace().model();
        this.resultEnc = SealedText.of(proposal.trace().rawResponse());
        this.originalMessageEnc = SealedText.of(proposal.originalMessage());
        this.proposedTitleEnc = SealedText.of(draft.title());
        this.proposedSteps = SealedText.of(joinSteps(proposal.proposedSteps()));
        this.stepEdits = proposal.stepEdits().isEmpty() ? null : SealedText.of(toJson(proposal.stepEdits()));
        this.stepRoom = proposal.stepRoom();
        this.stepsMovedToNote = proposal.stepsMovedToNote();
        this.stepsBefore = proposal.stepsBefore().isEmpty() ? null : SealedText.of(toJson(proposal.stepsBefore()));
        TargetSearch search = proposal.targetSearch();
        this.targetReference = search.reference() == null
                ? null
                : SealedText.of(toJson(StoredReference.of(search.reference(), search.origin())));
        this.targetNotFoundReason =
                search.notFoundReason() == null ? null : search.notFoundReason().name();
        this.targetSearchWidened = search.searchWidened();
        this.targetBlockedMatch = search.blockedMatch() == null
                ? null
                : SealedText.of(toJson(StoredBlockedMatch.of(search.blockedMatch())));
        this.targetSnapshots = search.snapshots().isEmpty() ? null : toJson(StoredSnapshot.of(search.snapshots()));
        this.targetRemainingCount = search.remainingCount();
        this.targetPickedBy =
                search.pickedBy() == null ? null : search.pickedBy().name();
        this.changeUnclearReason = search.changeUnclearReason() == null
                ? null
                : search.changeUnclearReason().name();
        UndoRecord undo = proposal.undo();
        this.cancelledCopies = undo.hasCopies() ? SealedText.of(toJson(undo.cancelled())) : null;
        this.undoableUntil =
                undo.undoableUntil() == null ? null : undo.undoableUntil().atOffset(ZoneOffset.UTC);
        this.revertedAt = undo.revertedAt() == null ? null : undo.revertedAt().atOffset(ZoneOffset.UTC);
        this.correctedById = proposal.correctedById();
        this.proposedDescriptionEnc = SealedText.of(draft.description());
        this.proposedStartAt = draft.startAt();
        this.proposedDate = draft.date();
        this.proposedDateShiftDays = draft.dateShiftDays();
        this.proposedTimeOfDay = draft.timeOfDay();
        this.proposedTimeShiftMinutes = draft.timeShiftMinutes();
        this.proposedNewTitleEnc = SealedText.of(draft.newTitle());
        this.proposedCategoryMissEnc = SealedText.of(draft.unmatchedCategory());
        this.proposedEndAt = draft.endAt();
        this.proposedAllDay = draft.allDay();
        this.proposedLocationEnc = SealedText.of(draft.location());
        this.proposedCategoryId = draft.categoryId();
        this.proposedKind = draft.kind().name();
        this.proposedRecurrence = draft.recurrence().name();
        this.proposedRecurrenceWeekdays = joinWeekdays(draft.recurrenceWeekdays());
        this.proposedRecurrenceEndAt = draft.recurrenceEndAt();
        this.proposedAnniversarySinceYear = draft.anniversarySinceYear();
        this.proposedCourse = draft.course().isEmpty()
                ? null
                : SealedText.of(toJson(StoredCourseStop.of(draft.course().stops())));
        this.proposedCourseTruncated = draft.course().truncated();
        String edits = StoredCourseEdits.edits(proposal.courseEdits());
        this.courseEdits = edits == null ? null : SealedText.of(edits);
        String before = StoredCourseEdits.before(proposal.courseEdits());
        this.courseBefore = before == null ? null : SealedText.of(before);
        boolean asked = proposal.team().asked();
        this.teamId = asked ? null : proposal.team().teamId();
        this.askedTeamId = asked ? proposal.team().teamId() : null;
        String settings = asked ? StoredAskedTeamSettings.write(proposal.team().settings()) : null;
        this.proposedAnswer = proposal.inviteAnswer();
        this.askedTeamSettings = settings == null ? null : SealedText.of(settings);
        this.sourceProviderKey = proposal.team().providerKey();
        this.sourceRoomId = proposal.team().roomId();
        this.sourceRoomName = proposal.team().roomName();
        this.resolvedBy = proposal.team().resolvedBy();
    }

    static ScheduleProposalEntity from(ScheduleProposal proposal) {
        return new ScheduleProposalEntity(proposal);
    }

    /** 묶음으로 넓혀 읽을 때 쓴다. 한 건짜리 해석에는 묶을 것이 없어 {@code null}이다. */
    UUID groupId() {
        return groupId;
    }

    UUID id() {
        return id;
    }

    private static String joinSteps(List<String> steps) {
        return steps == null || steps.isEmpty() ? null : String.join("\n", steps);
    }

    private static List<String> splitSteps(String stored) {
        return stored == null || stored.isBlank() ? List.of() : List.of(stored.split("\n"));
    }

    /** {@code schedules}와 같은 모양으로 보관한다 — "1,3". 빈 목록은 컬럼을 비운다. */
    private static String joinWeekdays(List<Integer> weekdays) {
        return weekdays == null || weekdays.isEmpty()
                ? null
                : weekdays.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Integer> splitWeekdays(String stored) {
        return stored == null || stored.isBlank()
                ? List.of()
                : Arrays.stream(stored.split(",")).map(Integer::valueOf).toList();
    }

    /**
     * {@code sourceAssetIds}·{@code targetScheduleIds}·{@code targetCandidateIds}는 링크 테이블에서 따로
     * 읽어 넣는다. 순서는 셋 다 {@code position}이 정한다.
     *
     * <p>대상이 컬럼이 아니라 링크인 이유는 <b>하나가 아니기 때문이다</b>. 한 제안이 여러 일정을 가리킬
     * 수 있고, 고른 순서를 지켜야 실패한 대상을 화면에 보이던 차례로 되짚어 줄 수 있다.
     *
     * <p>비슷한 일정({@code weakCandidateIds})도 후보와 같은 링크 테이블에서 깃발로 갈라 읽는다.
     */
    ScheduleProposal toDomain(
            List<UUID> sourceAssetIds,
            List<UUID> targetScheduleIds,
            List<UUID> targetCandidateIds,
            List<UUID> weakCandidateIds) {
        return new ScheduleProposal(
                id,
                userId,
                groupId,
                ProposalType.valueOf(type),
                targetScheduleIds,
                targetCandidateIds,
                ProposalStatus.valueOf(status),
                reviewReason == null ? null : ProposalReviewReason.valueOf(reviewReason),
                confidence,
                truncated,
                SealedText.textOf(originalMessageEnc),
                sourceAssetIds,
                new ScheduleDraft(
                        SealedText.textOf(proposedTitleEnc),
                        proposedStartAt,
                        proposedDate,
                        proposedDateShiftDays,
                        proposedTimeOfDay,
                        proposedEndAt,
                        proposedAllDay,
                        SealedText.textOf(proposedLocationEnc),
                        SealedText.textOf(proposedDescriptionEnc),
                        proposedCategoryId,
                        // 열거형 밖의 값이 저장돼 있어도 조회가 죽지 않게 관대하게 읽는다. 컬럼에
                        // CHECK을 걸지 않은 것과 짝이다 — 낱말 하나로 목록 조회를 500으로 만들지 않는다.
                        DraftCategoryKind.of(proposedKind),
                        DraftRecurrence.of(proposedRecurrence),
                        splitWeekdays(proposedRecurrenceWeekdays),
                        proposedRecurrenceEndAt,
                        proposedAnniversarySinceYear,
                        proposedTimeShiftMinutes,
                        SealedText.textOf(proposedNewTitleEnc),
                        SealedText.textOf(proposedCategoryMissEnc),
                        new DraftCourse(
                                StoredCourseStop.read(SealedText.textOf(proposedCourse)), proposedCourseTruncated)),
                splitSteps(SealedText.textOf(proposedSteps)),
                new InterpretationTrace(promptVersion, model, SealedText.textOf(resultEnc)),
                readStepEdits(SealedText.textOf(stepEdits)),
                stepRoom,
                stepsMovedToNote,
                readStepLines(SealedText.textOf(stepsBefore)),
                readTargetSearch(weakCandidateIds),
                readUndo(),
                correctedById,
                StoredCourseEdits.read(SealedText.textOf(courseEdits), SealedText.textOf(courseBefore)),
                askedTeamId != null
                        ? ProposalTeam.asked(
                                        askedTeamId, StoredAskedTeamSettings.read(SealedText.textOf(askedTeamSettings)))
                                .resolvedBy(resolvedBy)
                        : new ProposalTeam(teamId, sourceProviderKey, sourceRoomId, sourceRoomName, resolvedBy),
                proposedAnswer);
    }

    /** 못 읽는 사본은 없는 것으로 읽는다. 그 제안은 되돌리지 못할 뿐 목록에는 그대로 나온다. */
    private UndoRecord readUndo() {
        String json = SealedText.textOf(cancelledCopies);
        List<CancelledSchedule> copies = List.of();
        if (json != null && !json.isBlank()) {
            try {
                copies = STEPS_JSON.readValue(json, new TypeReference<List<CancelledSchedule>>() {});
            } catch (JsonProcessingException | IllegalArgumentException e) {
                copies = List.of();
            }
        }
        if (copies.isEmpty() && undoableUntil == null && revertedAt == null) {
            return UndoRecord.none();
        }
        return new UndoRecord(
                copies,
                undoableUntil == null ? null : undoableUntil.toInstant(),
                revertedAt == null ? null : revertedAt.toInstant());
    }

    private TargetSearch readTargetSearch(List<UUID> weakCandidateIds) {
        StoredReference stored = readStoredReference(SealedText.textOf(targetReference));
        TargetNotFoundReason reason = readNotFoundReason(targetNotFoundReason);
        BlockedMatch blocked = readBlockedMatch(SealedText.textOf(targetBlockedMatch));
        Map<UUID, TargetSnapshot> snapshots = StoredSnapshot.read(targetSnapshots);
        TargetPickedBy pickedBy = TargetPickedBy.of(targetPickedBy);
        ChangeUnclearReason unclear = readChangeUnclearReason(changeUnclearReason);
        if (stored == null
                && reason == null
                && weakCandidateIds.isEmpty()
                && !targetSearchWidened
                && blocked == null
                && snapshots.isEmpty()
                && targetRemainingCount == 0
                && pickedBy == null
                && unclear == null) {
            return TargetSearch.none();
        }
        return new TargetSearch(
                stored == null ? null : stored.reference(),
                stored == null ? null : stored.origin(),
                reason,
                weakCandidateIds,
                targetSearchWidened,
                blocked,
                snapshots,
                targetRemainingCount,
                pickedBy,
                unclear);
    }

    /** 모르는 값(뒤에 생긴 까닭을 옛 서버가 읽는 경우)은 비운다 — 칸 하나로 제안 전체를 못 읽게 두지 않는다. */
    private static ChangeUnclearReason readChangeUnclearReason(String stored) {
        if (stored == null) {
            return null;
        }
        try {
            return ChangeUnclearReason.valueOf(stored);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /**
     * 저장하는 시각의 모양. 시각은 ISO-8601 문자열이다 — 오프셋이 그대로 남고 매퍼에 시간 모듈이 필요 없다.
     *
     * <p>{@code occurrence*}는 반복 대상에서 가리킨 회차다(고정한 원래 날짜와 그 회차의 시각). 선택 칸이라 이 칸이 생기기
     * 전에 저장한 제안은 비어 있게 읽힌다 — 마이그레이션이 필요 없다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record StoredSnapshot(
            String startAt,
            String endAt,
            boolean allDay,
            String occurrenceDate,
            String occurrenceStartAt,
            String occurrenceEndAt,
            Boolean occurrenceAllDay) {

        static Map<String, StoredSnapshot> of(Map<UUID, TargetSnapshot> snapshots) {
            Map<String, StoredSnapshot> stored = new LinkedHashMap<>();
            snapshots.forEach((scheduleId, snapshot) -> stored.put(
                    scheduleId.toString(),
                    new StoredSnapshot(
                            textOf(snapshot.startAt()),
                            textOf(snapshot.endAt()),
                            snapshot.allDay(),
                            snapshot.occurrenceDate() == null
                                    ? null
                                    : snapshot.occurrenceDate().toString(),
                            textOf(snapshot.occurrenceStartAt()),
                            textOf(snapshot.occurrenceEndAt()),
                            snapshot.occurrenceAllDay())));
            return stored;
        }

        private static String textOf(OffsetDateTime time) {
            return time == null ? null : time.toString();
        }

        private static OffsetDateTime timeOf(String text) {
            return text == null ? null : OffsetDateTime.parse(text);
        }

        /** 못 읽는 값은 없는 것으로 읽는다. 그 제안은 견주지 않고 지금처럼 반영될 뿐이다. */
        static Map<UUID, TargetSnapshot> read(String json) {
            if (json == null || json.isBlank()) {
                return Map.of();
            }
            try {
                Map<String, StoredSnapshot> stored =
                        STEPS_JSON.readValue(json, new TypeReference<Map<String, StoredSnapshot>>() {});
                Map<UUID, TargetSnapshot> snapshots = new LinkedHashMap<>();
                stored.forEach((scheduleId, snapshot) -> snapshots.put(
                        UUID.fromString(scheduleId),
                        new TargetSnapshot(
                                timeOf(snapshot.startAt()),
                                timeOf(snapshot.endAt()),
                                snapshot.allDay(),
                                snapshot.occurrenceDate() == null
                                        ? null
                                        : java.time.LocalDate.parse(snapshot.occurrenceDate()),
                                timeOf(snapshot.occurrenceStartAt()),
                                timeOf(snapshot.occurrenceEndAt()),
                                snapshot.occurrenceAllDay())));
                return snapshots;
            } catch (JsonProcessingException | IllegalArgumentException | java.time.DateTimeException e) {
                return Map.of();
            }
        }
    }

    /**
     * 저장하는 코스 한 줄의 모양. 날과 시각은 글이다({@code 2026-10-03}, {@code 10:00}) — 매퍼에 시간 모듈을 붙이지 않는다.
     * 도메인 레코드를 그대로 쓰지 않는 이유는 {@link StoredReference}와 같다.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record StoredCourseStop(String day, String time, String title, String location) {

        static List<StoredCourseStop> of(List<DraftCourseStop> stops) {
            return stops.stream()
                    .map(stop -> new StoredCourseStop(
                            stop.day() == null ? null : stop.day().toString(),
                            stop.time() == null ? null : stop.time().toString(),
                            stop.title(),
                            stop.location()))
                    .toList();
        }

        /** 못 읽는 값은 빈 코스로 읽는다. 코스 한 칸 때문에 제안 목록 조회를 500으로 만들지 않는다. */
        static List<DraftCourseStop> read(String json) {
            if (json == null || json.isBlank()) {
                return List.of();
            }
            try {
                return STEPS_JSON.readValue(json, new TypeReference<List<StoredCourseStop>>() {}).stream()
                        .map(stop -> new DraftCourseStop(
                                stop.day() == null ? null : LocalDate.parse(stop.day()),
                                stop.time() == null ? null : LocalTime.parse(stop.time()),
                                stop.title(),
                                stop.location()))
                        .toList();
            } catch (JsonProcessingException | java.time.DateTimeException e) {
                return List.of();
            }
        }
    }

    /** 못 읽는 값은 없는 것으로 읽는다. 알림 한 줄 때문에 목록 조회를 500으로 만들지 않는다. */
    private static BlockedMatch readBlockedMatch(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return STEPS_JSON.readValue(json, StoredBlockedMatch.class).toDomain();
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return null;
        }
    }

    /** 저장하는 모양. 도메인 레코드를 그대로 쓰지 않는 이유는 {@link StoredReference}와 같다. */
    record StoredBlockedMatch(String kind, String title, String provider) {

        static StoredBlockedMatch of(BlockedMatch match) {
            return new StoredBlockedMatch(match.kind().name(), match.title(), match.provider());
        }

        BlockedMatch toDomain() {
            return new BlockedMatch(BlockedMatch.Kind.valueOf(kind), title, provider);
        }
    }

    /** 열거형 밖의 값이면 까닭을 모르는 것으로 읽는다. 낱말 하나로 목록 조회를 500으로 만들지 않는다. */
    private static TargetNotFoundReason readNotFoundReason(String stored) {
        if (stored == null) {
            return null;
        }
        try {
            return TargetNotFoundReason.valueOf(stored);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /** 못 읽는 조건은 없는 것으로 읽는다. 그 제안은 다시 찾지 못할 뿐 목록에는 그대로 나온다. */
    private static StoredReference readStoredReference(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            StoredReference stored = STEPS_JSON.readValue(json, StoredReference.class);
            // 여기서 한 번 풀어 본다. 못 푸는 값이 섞여 있으면 조회할 때마다 터지는 대신 없는 것으로 읽는다.
            stored.reference();
            return stored;
        } catch (JsonProcessingException | IllegalArgumentException | java.time.DateTimeException e) {
            return null;
        }
    }

    /**
     * 저장하는 조건의 모양. 도메인 레코드를 그대로 쓰지 않는 이유는 <b>저장된 JSON이 코드보다 오래 살기 때문이다</b>
     * — 레코드에 칸이 더해지거나 이름이 바뀌어도 이미 쌓인 행을 읽을 수 있어야 한다. 시각은 ISO-8601 문자열로
     * 둔다: 매퍼에 시간 모듈을 붙이지 않아도 되고, 오프셋이 그대로 남는다.
     */
    record StoredReference(
            String scope,
            String query,
            String from,
            String to,
            String location,
            Boolean allDay,
            String originPlatform,
            String originRoom,
            /** "그거·방금 만든 일정"으로 가리켰는지. 다시 찾기도 같은 길(최근 기록)로 가야 한다. 옛 행에는 없다. */
            Boolean recent,
            /** 반복 일정이면 이번 회차만인지 전부인지. 옛 행과 말하지 않은 제안에는 없다. */
            String occurrenceScope,
            /** 서버가 정해 둔 대상(분석한 일정). 다시 찾기도 찾지 않고 이 일정을 본다. 옛 행과 찾아서 정한 제안에는 없다. */
            UUID scheduleId) {

        static StoredReference of(ScheduleReference reference, InterpretationOrigin origin) {
            return new StoredReference(
                    reference.scope().name(),
                    reference.query(),
                    reference.from() == null ? null : reference.from().toString(),
                    reference.to() == null ? null : reference.to().toString(),
                    reference.location(),
                    reference.allDay(),
                    origin == null ? null : origin.platform(),
                    origin == null ? null : origin.room(),
                    reference.recent(),
                    reference.occurrenceScope() == null
                            ? null
                            : reference.occurrenceScope().name(),
                    reference.scheduleId());
        }

        ScheduleReference reference() {
            return new ScheduleReference(
                    scope == null ? null : ReferenceScope.valueOf(scope),
                    query,
                    from == null ? null : OffsetDateTime.parse(from),
                    to == null ? null : OffsetDateTime.parse(to),
                    location,
                    allDay,
                    recent,
                    OccurrenceScope.of(occurrenceScope),
                    scheduleId);
        }

        InterpretationOrigin origin() {
            return InterpretationOrigin.of(originPlatform, originRoom);
        }
    }

    /**
     * 하위 작업 편집·목록·찾던 조건을 적고 읽는다. <b>모르는 칸은 버리고 읽는다</b> — {@code StepEdits.isEmpty()}가 {@code "empty"}로 함께
     * 적혀, 읽을 때 그 칸에 걸려 편집이 통째로 빈 것으로 읽혔다(2026-10-28 실측: "박스 사기 끝냈어"의 체크 제안이 저장 직후 사라졌다).
     * 이미 그렇게 적힌 행도 이것으로 다시 읽힌다.
     */
    private static final ObjectMapper STEPS_JSON =
            new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private static String toJson(Object value) {
        try {
            return STEPS_JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write step edits", e);
        }
    }

    /** 못 읽는 값은 빈 것으로 읽는다. 칸 하나 때문에 제안 목록 조회를 500으로 만들지 않는다. */
    private static StepEdits readStepEdits(String json) {
        if (json == null || json.isBlank()) {
            return StepEdits.none();
        }
        try {
            return STEPS_JSON.readValue(json, StepEdits.class);
        } catch (JsonProcessingException e) {
            return StepEdits.none();
        }
    }

    private static List<StepLine> readStepLines(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return STEPS_JSON.readValue(json, new TypeReference<List<StepLine>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
