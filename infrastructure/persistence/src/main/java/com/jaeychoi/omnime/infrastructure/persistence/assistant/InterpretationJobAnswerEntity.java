package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/** 요청 하나에 에이전트가 한 말 답. 잡 id가 곧 id다 — 다시 돈 시도는 같은 행을 고친다. */
@Entity
@Table(name = "interpretation_job_answers")
class InterpretationJobAnswerEntity {

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "answer_enc", nullable = false)
    private SealedText answerEnc;

    protected InterpretationJobAnswerEntity() {}

    InterpretationJobAnswerEntity(UUID jobId, UUID userId, String answer) {
        this.jobId = jobId;
        this.userId = userId;
        this.answerEnc = SealedText.of(answer);
    }

    UUID jobId() {
        return jobId;
    }

    String answer() {
        return SealedText.textOf(answerEnc);
    }
}
