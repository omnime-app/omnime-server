package com.jaeychoi.omnime.infrastructure.observability;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 실제 슬랙 대신 세우는 가짜 웹훅. 무엇을 보내려 했는지를 본문 그대로 들여다본다. */
final class RecordingSlackWebhookSender implements SlackWebhookSender {

    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private final IOException failure;
    private Runnable beforeSend = () -> {};

    RecordingSlackWebhookSender() {
        this(null);
    }

    RecordingSlackWebhookSender(IOException failure) {
        this.failure = failure;
    }

    /** 전송 도중에 무슨 일이 벌어지는 상황을 만든다 — 예를 들면 HTTP 클라이언트가 스스로 남기는 로그. */
    void onSend(Runnable beforeSend) {
        this.beforeSend = beforeSend;
    }

    @Override
    public void send(String jsonBody) throws IOException {
        beforeSend.run();
        if (failure != null) {
            throw failure;
        }
        bodies.add(jsonBody);
    }

    List<String> bodies() {
        return List.copyOf(bodies);
    }
}
