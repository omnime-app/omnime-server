package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 푸시 본문은 마침표로 끝난다 — 이미 문장부호로 끝나면 그대로 둔다. */
class PushBodiesTest {

    @Test
    void endsTheBodyWithAPeriod() {
        assertThat(PushBodies.sentence("민지 님이 ‘회의’ 참여를 요청했어요")).isEqualTo("민지 님이 ‘회의’ 참여를 요청했어요.");
    }

    @Test
    void keepsABodyThatAlreadyEndsWithPunctuation() {
        assertThat(PushBodies.sentence("응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요.")).isEqualTo("응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요.");
        assertThat(PushBodies.sentence("나도 도전해 볼까요?")).isEqualTo("나도 도전해 볼까요?");
        assertThat(PushBodies.sentence("다시 알려 주세요 ")).isEqualTo("다시 알려 주세요.");
    }
}
