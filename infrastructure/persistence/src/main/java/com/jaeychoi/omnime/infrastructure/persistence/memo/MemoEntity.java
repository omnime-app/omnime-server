package com.jaeychoi.omnime.infrastructure.persistence.memo;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/** 메모장 메모 한 장. 글은 잠가 둔다 — 질의는 사용자와 쓴 시각으로만 건다. */
@Entity
@Table(name = "memos")
class MemoEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "text_enc", nullable = false)
    private SealedText textEnc;

    @Column(name = "written_at", nullable = false)
    private OffsetDateTime writtenAt;

    protected MemoEntity() {}

    static MemoEntity from(Memo memo) {
        MemoEntity entity = new MemoEntity();
        entity.id = memo.id();
        entity.userId = memo.userId();
        entity.textEnc = SealedText.of(memo.text());
        entity.writtenAt = memo.writtenAt().atOffset(ZoneOffset.UTC);
        return entity;
    }

    void edit(String text, OffsetDateTime writtenAt) {
        this.textEnc = SealedText.of(text);
        this.writtenAt = writtenAt;
    }

    Memo toDomain() {
        return new Memo(id, userId, SealedText.textOf(textEnc), writtenAt.toInstant());
    }
}
