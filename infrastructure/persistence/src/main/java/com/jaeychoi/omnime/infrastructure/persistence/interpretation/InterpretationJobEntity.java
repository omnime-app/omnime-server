package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 해석 대기열의 한 줄.
 *
 * <p>{@code input_object_keys}는 객체 키의 JSON 배열이다. 배열의 원소로 질의할 일이 없어 별도 테이블도
 * JSONB도 쓰지 않는다 — 읽는 쪽은 언제나 잡 하나를 통째로 가져간다.
 */
@Entity
@Table(name = "interpretation_jobs")
class InterpretationJobEntity {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> OBJECT_KEY_LIST = new TypeReference<>() {};
    private static final TypeReference<List<StoredMemo>> MEMO_LIST = new TypeReference<>() {};

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "input_source", nullable = false)
    private String inputSource;

    /** 무엇을 하는 잡인지. 비어 있으면 해석이다 — 지금까지 쌓인 행이 전부 그렇다. */
    @Column(name = "purpose")
    private String purpose;

    /** 하위 작업을 나눌 대상. SPLIT_STEPS에만 있다. */
    @Column(name = "target_schedule_id")
    private UUID targetScheduleId;

    /** 보낸 앱이 하위 작업을 고치는 제안을 그릴 줄 아는가. 이 칸이 생기기 전 행은 거짓이다. */
    @Column(name = "accepts_step_edits", nullable = false)
    private boolean acceptsStepEdits;

    /** 보낸 앱이 변경 제안의 새 칸(분 이동·새 제목·종류)을 그릴 줄 아는가. 이 칸이 생기기 전 행은 거짓이다. */
    @Column(name = "accepts_renames", nullable = false)
    private boolean acceptsRenames;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "input_text_enc")
    private SealedText inputTextEnc;

    @Column(name = "input_object_keys")
    private String inputObjectKeys;

    /**
     * 함께 보낸 메모. {@code [{"text":…,"writtenAt":"…Z"}]} JSON 배열을 칸째로 잠근다 — 메모 글은 입력 글과 같은 사용자 글이다.
     * 메모 없이 보낸 요청은 비어 있다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "input_memos_enc")
    private SealedText inputMemosEnc;

    @Column(name = "source_message_id")
    private UUID sourceMessageId;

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

    protected InterpretationJobEntity() {}

    private InterpretationJobEntity(InterpretationJob job) {
        this.id = job.id();
        this.userId = job.userId();
        this.inputSource = job.inputSource();
        this.purpose = job.purpose().name();
        this.targetScheduleId = job.targetScheduleId();
        this.acceptsStepEdits = job.acceptsStepEdits();
        this.acceptsRenames = job.acceptsRenames();
        this.inputTextEnc = SealedText.of(job.inputText());
        this.inputObjectKeys = writeObjectKeys(job.inputObjectKeys());
        this.inputMemosEnc = SealedText.of(writeMemos(job.inputMemos()));
        this.sourceMessageId = job.sourceMessageId();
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
    }

    static InterpretationJobEntity from(InterpretationJob job) {
        return new InterpretationJobEntity(job);
    }

    InterpretationJob toDomain() {
        return new InterpretationJob(
                id,
                userId,
                inputSource,
                SealedText.textOf(inputTextEnc),
                readObjectKeys(inputObjectKeys),
                sourceMessageId,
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
                readMemos(SealedText.textOf(inputMemosEnc)));
    }

    private static String writeMemos(List<WrittenNote> memos) {
        if (memos == null || memos.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(memos.stream()
                    .map(memo -> new StoredMemo(memo.text(), memo.writtenAt().toString()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation job memos could not be serialized", e);
        }
    }

    private static List<WrittenNote> readMemos(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, MEMO_LIST).stream()
                    .map(memo -> new WrittenNote(memo.text(), Instant.parse(memo.writtenAt())))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation job memos could not be read", e);
        }
    }

    /** 잠근 칸 안의 메모 한 장. 쓴 시각은 ISO-8601 UTC 글자다 — 매퍼에 시간 모듈을 달지 않으려고. */
    private record StoredMemo(String text, String writtenAt) {}

    private static String writeObjectKeys(List<String> objectKeys) {
        if (objectKeys == null || objectKeys.isEmpty()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(objectKeys);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation job object keys could not be serialized", e);
        }
    }

    private static List<String> readObjectKeys(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(json, OBJECT_KEY_LIST);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Interpretation job object keys could not be read", e);
        }
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
