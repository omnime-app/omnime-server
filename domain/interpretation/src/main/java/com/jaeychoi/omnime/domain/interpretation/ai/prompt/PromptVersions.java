package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * DB에 올린 지시문 판과 켠 기록. 판은 열쇠와 판 이름으로 하나이고, 켠 기록은 쌓기만 한다 — 열쇠마다 가장 늦게 켠 판이 지금 쓰는 판이다.
 * 되돌리기도 켜기 한 줄이라 이력이 한 표에 남는다.
 */
public interface PromptVersions {

    /**
     * 판을 올린다. 같은 판이 이미 있고 글이 같으면 아무것도 하지 않는다. 글이 다르면(판 이름을 올리지 않고 글을 고쳤다) 새 글로 덮는다.
     */
    Registration register(PromptTemplate template, Instant at);

    /** 그 판을 켠다. */
    PromptActivation activate(String key, String version, UUID activatedBy, Instant at);

    /** 열쇠마다 지금 켜진 판. 켠 적이 없는 열쇠는 없다. */
    List<PromptTemplate> active();

    Optional<PromptTemplate> find(String key, String version);

    /** 올린 판 전부, 열쇠·올린 차례로. 글은 싣지 않는다. */
    List<StoredPromptVersion> versions();

    /** 그 열쇠의 켠 기록, 최근 것부터. */
    List<PromptActivation> activations(String key);

    enum Registration {
        /** 처음 올렸다. */
        NEW,
        /** 같은 판, 같은 글. */
        SAME,
        /** 같은 판인데 글이 달라 새 글로 덮었다. */
        REPLACED
    }

    /**
     * @param sha256 글의 SHA-256(16진)
     * @param length 글자 수(끼우는 값을 채우기 전)
     */
    record StoredPromptVersion(
            String key,
            String version,
            int schema,
            String sha256,
            int length,
            Instant registeredAt,
            Instant updatedAt) {}

    /** @param activatedBy 켠 운영자. 서버가 스스로 켰으면(처음 배포·읽을 수 없는 판) {@code null} */
    record PromptActivation(UUID id, String key, String version, UUID activatedBy, Instant activatedAt) {}
}
