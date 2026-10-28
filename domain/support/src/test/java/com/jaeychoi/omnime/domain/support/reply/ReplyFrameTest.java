package com.jaeychoi.omnime.domain.support.reply;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 인사·마무리는 코드가 씌운다. 문의는 답 한 번으로 닫히므로 되묻는 조각은 받지 않는다. */
class ReplyFrameTest {

    private final ReplyFrame frame = new ReplyFrame();

    @Test
    void wrapsThePiecesAsParagraphsWithTheFixedGreetingAndClosing() {
        String reply =
                frame.wrap("많이 불편하셨을 것 같습니다.", "다시 연결을 눌러 주세요.", "더 믿고 쓰실 수 있는").orElseThrow();

        assertThat(reply)
                .isEqualTo("안녕하세요. Omnime 운영자입니다.\n\n많이 불편하셨을 것 같습니다.\n\n다시 연결을 눌러 주세요.\n\n"
                        + "감사합니다. 더 믿고 쓰실 수 있는 Omnime가 될 수 있도록 노력하겠습니다.");
    }

    @Test
    void refusesAPieceThatAsksTheUserSomething() {
        assertThat(frame.wrap("불편하셨죠?", "다시 연결을 눌러 주세요.", "더 믿고 쓰실 수 있는")).isEmpty();
        assertThat(frame.wrap("불편하셨을 것 같습니다.", "다른 기기에서도 그런가요？", "더 믿고 쓰실 수 있는"))
                .isEmpty();
    }

    @Test
    void refusesAPieceThatRewritesTheGreetingOrTheClosing() {
        assertThat(frame.wrap("안녕하세요, 김민준 님.", "다시 연결을 눌러 주세요.", "더 믿고 쓰실 수 있는"))
                .isEmpty();
    }

    @Test
    void refusesBlankOrOverlongPieces() {
        assertThat(frame.wrap(" ", "답", "더 좋은")).isEmpty();
        assertThat(frame.wrap("공감", "답", "가".repeat(ReplyFrame.MAX_CLOSING + 1)))
                .isEmpty();
    }
}
