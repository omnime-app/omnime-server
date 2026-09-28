package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;

/**
 * 요청에 담긴 말 한 번 — 사용자가 <b>한 번 보낸 것</b>. 적은 글·올린 사진·함께 고른 메모와 그것을 보낸 때를 든다.
 *
 * <p><b>요청 하나가 말 여러 번을 담는다.</b> AI가 앞의 요청을 읽는 동안 사용자가 이어 보낸 말은 새 요청이 아니라 기다리는
 * 묶음에 붙는다 — 대화처럼 "아 그리고 장소는 강남" 같은 덧붙임이 따로 해석되면 앞뒤가 끊겨 반쪽짜리 제안 둘이 된다. 그래서
 * 잡은 말 목록을 보낸 차례로 들고, 해석은 그것을 대화를 읽듯 차례로 읽는다.
 *
 * <p>{@code sentAt}이 말마다 따로 있는 까닭은 상대 날짜다. 밤 11시 59분에 보낸 "내일"과 자정을 넘겨 이어 보낸 "내일"은 다른
 * 날이다. 메모는 여기에 더해 저마다 <b>적은 때</b>를 든다({@link WrittenNote}).
 *
 * <p>{@code clientMessageId}는 앱이 보내기 전에 만든 id다. 응답을 못 받은 앱이 같은 말을 다시 보내도 요청이 두 번 생기지
 * 않게 하는 열쇠이고, 앱이 만들지 않은 말(메신저·재시도·분석)에는 없다.
 *
 * @param text 직접 적은 글. 비어 있을 수 있다 — 사진만, 메모만 보내는 흐름이 있다
 * @param objectKeys 올린 사진의 객체 키. 올린 차례다
 * @param memos 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다
 */
public record InterpretationMessage(
        UUID clientMessageId, String text, List<String> objectKeys, List<WrittenNote> memos, Instant sentAt) {

    public InterpretationMessage {
        objectKeys = objectKeys == null ? List.of() : List.copyOf(objectKeys);
        memos = WrittenNote.inWrittenOrder(memos);
        Objects.requireNonNull(sentAt, "sentAt");
    }

    /** 글 한 줄뿐인 말. 앱이 만든 id가 없는 자리(메신저·분석·재시도의 덧붙임)에서 쓴다. */
    public static InterpretationMessage ofText(String text, Instant sentAt) {
        return new InterpretationMessage(null, text, List.of(), List.of(), sentAt);
    }

    /**
     * 앱이 붙인 id를 뗀 사본. 다시 보낸 요청이 원본의 말을 옮겨 담을 때 쓴다 — 그 id는 <b>처음 보낸 그 한 번</b>을 가리키고,
     * 사람마다 유일해야 같은 말을 다시 보낸 앱에게 원본 요청을 돌려줄 수 있다.
     */
    public InterpretationMessage withoutClientMessageId() {
        return new InterpretationMessage(null, text, objectKeys, memos, sentAt);
    }

    /** 글·사진·메모가 모두 비었다 — 읽을 것이 없다. */
    public boolean isEmpty() {
        return (text == null || text.isBlank()) && objectKeys.isEmpty() && memos.isEmpty();
    }
}
