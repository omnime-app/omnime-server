package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 해석에 넘기는 말 한 번 — 보낸 글과 함께 보낸 메모, 그리고 <b>보낸 때</b>. 해석은 이것을 보낸 차례대로 받아 대화를 읽듯
 * 읽는다.
 *
 * <p>잡이 든 말({@code InterpretationMessage})을 그대로 받지 않는 까닭은 사진이다. 잡은 객체 키를 들고, 해석은 실행할 때
 * 발급한 주소를 받는다 — 사진은 요청 전체의 목록으로 따로 넘긴다. 이 타입은 해석이 읽는 것만 든다.
 *
 * @param text 보낸 글. 비어 있을 수 있다. 다시 보내며 덧붙인 한 줄이면 {@link UserCorrection}의 표식이 붙어 있다
 * @param memos 함께 보낸 메모. 적은 차례로 정렬된다
 * @param sentAt 이 말을 보낸 때. 글 속 "내일"을 이 시각으로 푼다. 방 글이면 방에 올라온 때다
 * @param speaker 메신저 방에서 말한 사람의 가명(A, B, C …). 사용자가 보낸 말에는 없다
 */
public record SentMessage(String text, List<WrittenNote> memos, Instant sentAt, String speaker) {

    public SentMessage {
        memos = WrittenNote.inWrittenOrder(memos);
        Objects.requireNonNull(sentAt, "sentAt");
    }

    /** 사용자가 보낸 말 — 말한 사람을 가를 필요가 없다. */
    public SentMessage(String text, List<WrittenNote> memos, Instant sentAt) {
        this(text, memos, sentAt, null);
    }
}
