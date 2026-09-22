package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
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

    /**
     * 모델의 응답 원문. 길이를 자른 값이 들어오므로 유효한 JSON이 아닐 수 있고, 그래서 컬럼도 JSONB가
     * 아니라 TEXT다.
     */
    @Column(name = "result")
    private String result;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "result_enc")
    private SealedText resultEnc;

    @Column(name = "original_message")
    private String originalMessage;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "original_message_enc")
    private SealedText originalMessageEnc;

    @Column(name = "proposed_title")
    private String proposedTitle;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_title_enc")
    private SealedText proposedTitleEnc;

    @Column(name = "proposed_description")
    private String proposedDescription;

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

    @Column(name = "proposed_end_at")
    private OffsetDateTime proposedEndAt;

    /**
     * 생성이면 종일 여부, 변경이면 종일로/에서 전환하라는 지시다. <b>{@code null}은 "안 바뀐다"</b>는
     * 뜻이라 nullable이어야 한다 — {@code false}는 "종일이 아닌 것으로 바꿔라"라는 다른 말이다.
     */
    @Column(name = "proposed_all_day")
    private Boolean proposedAllDay;

    @Column(name = "proposed_location")
    private String proposedLocation;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "proposed_location_enc")
    private SealedText proposedLocationEnc;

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
        this.result = proposal.trace().rawResponse();
        this.resultEnc = SealedText.of(proposal.trace().rawResponse());
        this.originalMessage = proposal.originalMessage();
        this.originalMessageEnc = SealedText.of(proposal.originalMessage());
        this.proposedTitle = draft.title();
        this.proposedTitleEnc = SealedText.of(draft.title());
        this.proposedSteps = SealedText.of(joinSteps(proposal.proposedSteps()));
        this.proposedDescription = draft.description();
        this.proposedDescriptionEnc = SealedText.of(draft.description());
        this.proposedStartAt = draft.startAt();
        this.proposedDate = draft.date();
        this.proposedDateShiftDays = draft.dateShiftDays();
        this.proposedTimeOfDay = draft.timeOfDay();
        this.proposedEndAt = draft.endAt();
        this.proposedAllDay = draft.allDay();
        this.proposedLocation = draft.location();
        this.proposedLocationEnc = SealedText.of(draft.location());
        this.proposedCategoryId = draft.categoryId();
        this.proposedKind = draft.kind().name();
        this.proposedRecurrence = draft.recurrence().name();
        this.proposedRecurrenceWeekdays = joinWeekdays(draft.recurrenceWeekdays());
        this.proposedRecurrenceEndAt = draft.recurrenceEndAt();
        this.proposedAnniversarySinceYear = draft.anniversarySinceYear();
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

    /** 잠근 것이 있으면 그것을, 없으면 평문을. 백필이 닿지 않은 옛 행만 뒤로 떨어진다. */
    private static String read(SealedText sealed, String plain) {
        return sealed != null ? sealed.text() : plain;
    }

    /** 백필이 쓴다. 평문을 읽어 잠근 칸만 채운다 — 평문은 건드리지 않는다. */
    void sealText() {
        this.originalMessageEnc = SealedText.of(originalMessage);
        this.proposedTitleEnc = SealedText.of(proposedTitle);
        this.proposedDescriptionEnc = SealedText.of(proposedDescription);
        this.proposedLocationEnc = SealedText.of(proposedLocation);
        this.resultEnc = SealedText.of(result);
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
     */
    ScheduleProposal toDomain(List<UUID> sourceAssetIds, List<UUID> targetScheduleIds, List<UUID> targetCandidateIds) {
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
                read(originalMessageEnc, originalMessage),
                sourceAssetIds,
                new ScheduleDraft(
                        read(proposedTitleEnc, proposedTitle),
                        proposedStartAt,
                        proposedDate,
                        proposedDateShiftDays,
                        proposedTimeOfDay,
                        proposedEndAt,
                        proposedAllDay,
                        read(proposedLocationEnc, proposedLocation),
                        read(proposedDescriptionEnc, proposedDescription),
                        proposedCategoryId,
                        // 열거형 밖의 값이 저장돼 있어도 조회가 죽지 않게 관대하게 읽는다. 컬럼에
                        // CHECK을 걸지 않은 것과 짝이다 — 낱말 하나로 목록 조회를 500으로 만들지 않는다.
                        DraftCategoryKind.of(proposedKind),
                        DraftRecurrence.of(proposedRecurrence),
                        splitWeekdays(proposedRecurrenceWeekdays),
                        proposedRecurrenceEndAt,
                        proposedAnniversarySinceYear),
                splitSteps(SealedText.textOf(proposedSteps)),
                new InterpretationTrace(promptVersion, model, read(resultEnc, result)));
    }
}
