package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * AI 제안은 V1의 {@code interpretations} 테이블에 산다. {@code schedules.interpretation_id}가 이
 * 테이블을 참조하므로 제안과 해석을 다른 테이블로 나누지 않는다.
 *
 * <p>{@code prompt_version}은 이 제안을 만든 지시문의 이름이다. 지시문을 고치면 같은 입력에서 다른
 * 결과가 나오므로 어느 지시문이 만든 제안인지 남긴다. 지시문에 이름을 붙이기 전에 저장된 행에는 없어서
 * nullable이다.
 *
 * <p>{@code model}/{@code request}/{@code result}는 아직 쓰지 않아 매핑하지 않는다.
 */
@Entity
@Table(name = "interpretations")
class ScheduleProposalEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private double confidence;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "original_message")
    private String originalMessage;

    @Column(name = "proposed_title")
    private String proposedTitle;

    @Column(name = "proposed_description")
    private String proposedDescription;

    @Column(name = "proposed_start_at")
    private OffsetDateTime proposedStartAt;

    @Column(name = "proposed_end_at")
    private OffsetDateTime proposedEndAt;

    @Column(name = "proposed_all_day", nullable = false)
    private boolean proposedAllDay;

    @Column(name = "proposed_location")
    private String proposedLocation;

    @Column(name = "proposed_category_id")
    private UUID proposedCategoryId;

    @Column(name = "proposed_recurrence", nullable = false)
    private String proposedRecurrence;

    @Column(name = "proposed_recurrence_end_at")
    private OffsetDateTime proposedRecurrenceEndAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ScheduleProposalEntity() {}

    private ScheduleProposalEntity(ScheduleProposal proposal) {
        ScheduleDraft draft = proposal.proposedSchedule();
        this.id = proposal.id();
        this.userId = proposal.userId();
        this.type = proposal.type().name();
        this.status = proposal.status().name();
        this.confidence = proposal.confidence();
        this.promptVersion = proposal.promptVersion();
        this.originalMessage = proposal.originalMessage();
        this.proposedTitle = draft.title();
        this.proposedDescription = draft.description();
        this.proposedStartAt = draft.startAt();
        this.proposedEndAt = draft.endAt();
        this.proposedAllDay = draft.allDay();
        this.proposedLocation = draft.location();
        this.proposedCategoryId = draft.categoryId();
        this.proposedRecurrence = draft.recurrence().name();
        this.proposedRecurrenceEndAt = draft.recurrenceEndAt();
    }

    static ScheduleProposalEntity from(ScheduleProposal proposal) {
        return new ScheduleProposalEntity(proposal);
    }

    ScheduleProposal toDomain() {
        return new ScheduleProposal(
                id,
                userId,
                ProposalType.valueOf(type),
                ProposalStatus.valueOf(status),
                confidence,
                promptVersion,
                originalMessage,
                new ScheduleDraft(
                        proposedTitle,
                        proposedStartAt,
                        proposedEndAt,
                        proposedAllDay,
                        proposedLocation,
                        proposedDescription,
                        proposedCategoryId,
                        // 열거형 밖의 값이 저장돼 있어도 조회가 죽지 않게 여기서도 NONE으로 떨어뜨린다.
                        DraftRecurrence.of(proposedRecurrence),
                        proposedRecurrenceEndAt));
    }
}
