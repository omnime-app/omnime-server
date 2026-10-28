package com.jaeychoi.omnime.domain.support.ops;

/**
 * 운영 채널의 요청·응답 모양. 서명 확인과 해석, 그 채널이 기대하는 응답 본문, 뒤늦은 한 줄 답을 어댑터가 맡는다.
 */
public interface OpsInteractionGateway {

    /**
     * @throws OpsSignatureException 서명이 서지 않았거나 너무 오래된 요청이다
     */
    OpsInbound parse(byte[] body, java.util.Map<String, String> headers);

    String pong();

    /** "처리 중" — 결과는 {@link #reply}로 누른 사람에게만 보인다. */
    String deferred();

    /** 누른 사람에게만 보이는 한 줄을 바로 돌려준다. */
    String notice(String text);

    /** 글 한 칸짜리 창을 띄운다. */
    String modal(String id, String title, String label, String prefill);

    /** 누른 사람에게만 보이는 한 줄. */
    void reply(String replyRef, String text);
}
