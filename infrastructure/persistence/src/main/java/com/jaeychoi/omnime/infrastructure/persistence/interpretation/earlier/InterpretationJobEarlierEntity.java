package com.jaeychoi.omnime.infrastructure.persistence.interpretation.earlier;

import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;

/**
 * 요청 하나에 모델이 본 앞 턴의 번호 표. 잡 id가 곧 id다 — 요청 하나에 표 하나이고, 다시 남기면 같은 행을 고친다.
 *
 * <p>{@code items}는 줄의 JSON 배열이다. id만 든다.
 */
@Entity
@Table(name = "interpretation_job_earlier")
class InterpretationJobEarlierEntity {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<StoredItem>> ITEM_LIST = new TypeReference<>() {};

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Column(nullable = false)
    private String items;

    protected InterpretationJobEarlierEntity() {}

    private InterpretationJobEarlierEntity(UUID jobId, String items) {
        this.jobId = jobId;
        this.items = items;
    }

    static InterpretationJobEarlierEntity of(UUID jobId, List<EarlierItem> items) {
        try {
            return new InterpretationJobEarlierEntity(
                    jobId,
                    OBJECT_MAPPER.writeValueAsString(items.stream()
                            .map(item -> new StoredItem(
                                    item.number(), item.kind().name(), item.id().toString()))
                            .toList()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Earlier conversation items could not be serialized", e);
        }
    }

    List<EarlierItem> toDomain() {
        try {
            return OBJECT_MAPPER.readValue(items, ITEM_LIST).stream()
                    .map(item -> new EarlierItem(
                            item.number(), EarlierItemKind.valueOf(item.kind()), UUID.fromString(item.id())))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Earlier conversation items could not be read", e);
        }
    }

    /** 표의 한 줄. */
    private record StoredItem(int number, String kind, String id) {}
}
