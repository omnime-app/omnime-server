package com.jaeychoi.omnime.infrastructure.ops;

import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;
import com.jaeychoi.omnime.domain.support.ops.OpsInteractionGateway;
import com.jaeychoi.omnime.domain.support.ops.OpsSignatureException;

/** 운영 채널 설정이 없을 때. 아무것도 올리지 않고, 들어오는 요청은 모두 서명이 서지 않은 것으로 본다. */
final class DisabledOps implements OpsChannel, OpsInteractionGateway {

    @Override
    public Optional<String> post(CaseKind kind, OpsCaseView view) {
        return Optional.empty();
    }

    @Override
    public void update(String messageRef, OpsCaseView view) {}

    @Override
    public void thread(String messageRef, OpsCaseView view) {}

    @Override
    public OpsInbound parse(byte[] body, Map<String, String> headers) {
        throw new OpsSignatureException("ops channel is not configured");
    }

    @Override
    public String pong() {
        return "";
    }

    @Override
    public String deferred() {
        return "";
    }

    @Override
    public String notice(String text) {
        return "";
    }

    @Override
    public String modal(String id, String title, String label, String prefill) {
        return "";
    }

    @Override
    public void reply(String replyRef, String text) {}
}
