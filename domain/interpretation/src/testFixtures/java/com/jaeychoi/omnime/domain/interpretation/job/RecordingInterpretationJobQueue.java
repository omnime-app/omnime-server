package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 실린 잡 id를 순서대로 기억하는 테스트용 큐. */
public final class RecordingInterpretationJobQueue implements InterpretationJobQueue {

    private final Deque<UUID> queued = new ArrayDeque<>();
    private final List<UUID> enqueued = new java.util.ArrayList<>();

    @Override
    public void enqueue(UUID jobId) {
        queued.addLast(jobId);
        enqueued.add(jobId);
    }

    @Override
    public Optional<UUID> poll(Duration timeout) {
        return Optional.ofNullable(queued.pollFirst());
    }

    /** 지금까지 실린 전부. 꺼내 가도 줄지 않는다. */
    public List<UUID> enqueued() {
        return List.copyOf(enqueued);
    }
}
