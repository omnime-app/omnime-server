package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;

/**
 * 해석 대기열의 한 줄. 담긴 말(글·사진·메모)은 {@link InterpretationJobMessageEntity}에 따로 있다.
 */
@Entity
@Table(name = "interpretation_jobs")
class InterpretationJobEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "input_source", nullable = false)
    private String inputSource;

    /** 무엇을 하는 잡인지. 비어 있으면 해석이다 — 지금까지 쌓인 행이 전부 그렇다. */
    @Column(name = "purpose")
    private String purpose;

    /** 분석할 대상. ANALYZE에만 있다. */
    @Column(name = "target_schedule_id")
    private UUID targetScheduleId;

    /** 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 아는가. 이 칸이 생기기 전 행은 거짓이다. */
    @Column(name = "accepts_step_edits", nullable = false)
    private boolean acceptsStepEdits;

    /** 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 아는가. 이 칸이 생기기 전 행은 거짓이다. */
    @Column(name = "accepts_renames", nullable = false)
    private boolean acceptsRenames;

    /** 메신저에서 온 요청의 연동. 연동이 지워지면 요청도 지워진다. 사용자가 보낸 요청에는 없다. */
    @Column(name = "source_connection_id")
    private UUID sourceConnectionId;

    /** 메신저에서 온 요청의 방. 연동과 함께 있거나 함께 없다. */
    @Column(name = "source_room_id")
    private String sourceRoomId;

    /** 방 묶음. 묶지 않는 글(네이버 밴드)과 사용자가 보낸 요청에는 없다. */
    @Column(name = "source_bundle_id")
    private UUID sourceBundleId;

    /** 모임 연동에서 온 요청의 모임. 이 요청의 제안은 모임의 것이 된다. */
    @Column(name = "team_id")
    private UUID teamId;

    /** 무엇의 재시도인지. 재시도가 아니면 비어 있다. */
    @Column(name = "retried_from_job_id")
    private UUID retriedFromJobId;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error")
    private String lastError;

    /** 빈손으로 끝난 이유. 사용자 안내가 이 값으로 갈린다. 성공한 잡에는 없다. */
    @Column(name = "failure_reason")
    private String failureReason;

    /** 원본에서 몇 번째 재시도인지. 사슬이 끝없이 이어지는 것을 막는 데만 쓴다. */
    @Column(name = "retry_depth", nullable = false)
    private int retryDepth;

    @Column(name = "interpretation_id")
    private UUID interpretationId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /** 한도를 깎은 때. 비어 있으면 아직 깎지 않았다 — 연동 유입이거나 붙잡아 둔 요청이다. */
    @Column(name = "charged_at")
    private OffsetDateTime chargedAt;

    /** 워커를 기다리기 시작한 때. 시간 예산은 이 값에서 잰다. 붙잡아 둔 요청은 비어 있다. */
    @Column(name = "queued_at")
    private OffsetDateTime queuedAt;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    /** 이 요청이 이어 찾은 앞 요청(사진 이어 찾기). 한 요청은 한 번만 이어진다 — 부분 유일 색인. 만들 때 정해지고 바뀌지 않는다. */
    @Column(name = "continues_request_id", updatable = false)
    private UUID continuesRequestId;

    /**
     * 사진에서 다 만들지 못한 데의 기준. 실행이 끝날 때 따로 적으므로({@code recordContinueAfter}) 잡을 다시 저장해도 덮지 않는다 — 보관함에서
     * 풀 때처럼 옛 모습으로 저장하는 길이 적어 둔 기준을 지우지 않게.
     */
    @Column(name = "continue_after", insertable = false, updatable = false)
    private OffsetDateTime continueAfter;

    protected InterpretationJobEntity() {}

    private InterpretationJobEntity(InterpretationJob job) {
        this.id = job.id();
        this.userId = job.userId();
        this.inputSource = job.inputSource();
        this.purpose = job.purpose().name();
        this.targetScheduleId = job.targetScheduleId();
        this.acceptsStepEdits = job.acceptsStepEdits();
        this.acceptsRenames = job.acceptsRenames();
        RoomOrigin room = job.roomOrigin();
        this.sourceConnectionId = room == null ? null : room.connectionId();
        this.sourceRoomId = room == null ? null : room.externalRoomId();
        this.sourceBundleId = room == null ? null : room.bundleId();
        this.teamId = room == null ? null : room.teamId();
        this.retriedFromJobId = job.retriedFromJobId();
        this.retryDepth = job.retryDepth();
        this.status = job.status().name();
        this.attempts = job.attempts();
        this.lastError = job.lastError();
        this.failureReason =
                job.failureReason() == null ? null : job.failureReason().name();
        this.interpretationId = job.interpretationId();
        this.createdAt = atUtc(job.createdAt());
        this.chargedAt = atUtc(job.chargedAt());
        this.queuedAt = atUtc(job.queuedAt());
        this.startedAt = atUtc(job.startedAt());
        this.finishedAt = atUtc(job.finishedAt());
        this.continuesRequestId = job.continuesRequestId();
    }

    static InterpretationJobEntity from(InterpretationJob job) {
        return new InterpretationJobEntity(job);
    }

    UUID id() {
        return id;
    }

    /** 말은 따로 읽어 온다 — 목록은 잡 여럿의 말을 한 번에 읽는다({@link InterpretationJobMessageJpaRepository#findByJobIds}). */
    InterpretationJob toDomain(List<InterpretationMessage> messages) {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                messages,
                sourceConnectionId == null
                        ? null
                        : new RoomOrigin(sourceConnectionId, sourceRoomId, sourceBundleId, teamId),
                retriedFromJobId,
                retryDepth,
                InterpretationJobStatus.valueOf(status),
                attempts,
                lastError,
                failureReason == null ? null : InterpretationFailureReason.valueOf(failureReason),
                interpretationId,
                toInstant(createdAt),
                toInstant(chargedAt),
                toInstant(queuedAt),
                toInstant(startedAt),
                toInstant(finishedAt),
                InterpretationPurpose.of(purpose),
                targetScheduleId,
                acceptsStepEdits,
                acceptsRenames,
                continuesRequestId,
                toInstant(continueAfter));
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
