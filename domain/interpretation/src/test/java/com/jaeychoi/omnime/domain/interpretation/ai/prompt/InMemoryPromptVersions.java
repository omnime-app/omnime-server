package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 판 표와 켠 기록을 메모리에. 켠 기록은 쌓기만 하고, 같은 때면 나중에 넣은 줄이 늦은 줄이다(JDBC 어댑터의 id 차례와 같다). */
final class InMemoryPromptVersions implements PromptVersions {

    private final Map<String, Stored> versions = new LinkedHashMap<>();
    private final List<PromptActivation> activations = new ArrayList<>();

    @Override
    public synchronized Registration register(PromptTemplate template, Instant at) {
        String id = template.key() + " " + template.version();
        Stored stored = versions.get(id);
        if (stored == null) {
            versions.put(id, new Stored(template, at, at));
            return Registration.NEW;
        }
        if (stored.template().equals(template)) {
            return Registration.SAME;
        }
        versions.put(id, new Stored(template, stored.registeredAt(), at));
        return Registration.REPLACED;
    }

    @Override
    public synchronized PromptActivation activate(String key, String version, UUID activatedBy, Instant at) {
        if (!versions.containsKey(key + " " + version)) {
            throw new IllegalStateException("no such version: " + key + " " + version);
        }
        PromptActivation activation = new PromptActivation(UUID.randomUUID(), key, version, activatedBy, at);
        activations.add(activation);
        return activation;
    }

    @Override
    public synchronized List<PromptTemplate> active() {
        Map<String, PromptActivation> latest = new LinkedHashMap<>();
        activations.forEach(activation -> latest.put(activation.key(), activation));
        return latest.values().stream()
                .map(activation -> versions.get(activation.key() + " " + activation.version())
                        .template())
                .toList();
    }

    @Override
    public synchronized Optional<PromptTemplate> find(String key, String version) {
        return Optional.ofNullable(versions.get(key + " " + version)).map(Stored::template);
    }

    @Override
    public synchronized List<StoredPromptVersion> versions() {
        return versions.values().stream()
                .sorted(Comparator.comparing(
                        (Stored stored) -> stored.template().key()))
                .map(stored -> new StoredPromptVersion(
                        stored.template().key(),
                        stored.template().version(),
                        stored.template().schema(),
                        stored.template().sha256(),
                        stored.template().text().length(),
                        stored.registeredAt(),
                        stored.updatedAt()))
                .toList();
    }

    @Override
    public synchronized List<PromptActivation> activations(String key) {
        List<PromptActivation> history = new ArrayList<>(activations.stream()
                .filter(activation -> activation.key().equals(key))
                .toList());
        Collections.reverse(history);
        return history;
    }

    /** 서버 밖에서(다른 서버·지난 배포) 올린 판. */
    void put(PromptTemplate template, Instant at) {
        register(template, at);
    }

    private record Stored(PromptTemplate template, Instant registeredAt, Instant updatedAt) {}
}
