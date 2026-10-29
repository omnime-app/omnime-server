package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * <p>{@code post}는 이 말이 <b>메신저 방에 올라온 글</b>일 때만 있다({@link RoomPost}) — 받아 둔 메시지와 말한 사람의 가명.
 * 그때 {@code sentAt}은 <b>방에 올라온 시각</b>(제공자가 알려 준 것)이다. 받아 둔 때로 두면 수신이나 묶음이 밀린 만큼 "내일"이
 * 늦게 읽힌다. 방 묶음은 여러 사람의 말을 담으므로 말마다 제 올라온 시각을 든다.
 *
 * @param text 직접 적은 글. 비어 있을 수 있다 — 사진만, 메모만 보내는 흐름이 있다
 * @param objectKeys 올린 사진의 객체 키. 올린 차례다
 * @param memos 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다
 * <p>{@code mentions}는 AI 대화 입력창에서 고른 모임·일정의 이름표다({@link MessageMention}). 이름표는 {@code text}의 자리를
 * 가리키므로 글 밖으로 나가거나 서로 겹치지 않는다. 모임은 여럿(한 일정을 여러 모임에), 일정도 여럿("#일정1 #일정2 날짜
 * 바꿔 줘")일 수 있고 종류마다 {@link MessageMention#MAX_PER_KIND}개까지다. 같은 것을 두 번 고르지 않는다. 고르지 않은 말(메신저·분석·재시도의
 * 덧붙임 포함)은 비어 있다.
 *
 * <p>{@code device}는 앱이 이 말과 함께 실은 기기 문맥이다({@link DeviceContext}) — 기기에만 있는 화면 설정 등. 말과 함께 남아 늦게 도는
 * 턴·재시도도 보낸 때의 값을 읽는다. 앱이 싣지 않은 말(메신저·분석·옛 요청)에는 없다.
 *
 * @param post 메신저 방에 올라온 글의 표식. 사용자가 보낸 말에는 없다
 * @param mentions 고른 모임·일정. 글 안의 자리 차례다
 * @param device 앱이 실은 기기 문맥. 싣지 않았으면 비어 있다
 */
public record InterpretationMessage(
        UUID clientMessageId,
        String text,
        List<String> objectKeys,
        List<WrittenNote> memos,
        Instant sentAt,
        RoomPost post,
        List<MessageMention> mentions,
        Optional<DeviceContext> device) {

    public InterpretationMessage {
        objectKeys = objectKeys == null ? List.of() : List.copyOf(objectKeys);
        memos = WrittenNote.inWrittenOrder(memos);
        Objects.requireNonNull(sentAt, "sentAt");
        mentions = placed(text, mentions);
        device = device == null ? Optional.empty() : device.filter(context -> !context.isEmpty());
    }

    /** 기기 문맥이 없는 말. */
    public InterpretationMessage(
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            Instant sentAt,
            RoomPost post,
            List<MessageMention> mentions) {
        this(clientMessageId, text, objectKeys, memos, sentAt, post, mentions, Optional.empty());
    }

    /** 고른 것이 없는 말. */
    public InterpretationMessage(
            UUID clientMessageId,
            String text,
            List<String> objectKeys,
            List<WrittenNote> memos,
            Instant sentAt,
            RoomPost post) {
        this(clientMessageId, text, objectKeys, memos, sentAt, post, List.of());
    }

    /** 글 한 줄뿐인 말. 앱이 만든 id가 없는 자리(메신저·분석·재시도의 덧붙임)에서 쓴다. */
    public static InterpretationMessage ofText(String text, Instant sentAt) {
        return new InterpretationMessage(null, text, List.of(), List.of(), sentAt, null);
    }

    /** 메신저 방에 올라온 글 하나. {@code postedAt}은 방에 올라온 시각이다. */
    public static InterpretationMessage posted(String text, Instant postedAt, RoomPost post) {
        return new InterpretationMessage(
                null, text, List.of(), List.of(), postedAt, Objects.requireNonNull(post, "post"));
    }

    /**
     * 다시 보낸 요청이 원본의 말을 옮겨 담은 사본 — 앱이 붙인 id와 방 글의 표식을 뗀다. 고른 것과 기기 문맥은 그대로 둔다 — 같은 말을
     * 다시 읽는 것이라 무엇을 집었는지도, 그때 기기가 어땠는지도 같다.
     *
     * <p>앱이 붙인 id는 <b>처음 보낸 그 한 번</b>을 가리키고, 사람마다 유일해야 같은 말을 다시 보낸 앱에게 원본 요청을 돌려줄 수
     * 있다. 방 글의 표식도 같다 — 받아 둔 메시지 하나는 요청 하나에만 담기고(유니크), 다시 보낸 것은 제공자가 아니라 사용자다.
     * 글과 올라온 시각은 그대로라 "내일"은 여전히 방에서 말한 때를 기준으로 읽힌다.
     */
    public InterpretationMessage resent() {
        return new InterpretationMessage(null, text, objectKeys, memos, sentAt, null, mentions, device);
    }

    /** 모임이나 일정을 골라 보낸 말이다. */
    public boolean hasMentions() {
        return !mentions.isEmpty();
    }

    /** 글·사진·메모가 모두 비었다 — 읽을 것이 없다. */
    public boolean isEmpty() {
        return (text == null || text.isBlank()) && objectKeys.isEmpty() && memos.isEmpty();
    }

    /** 이름표를 글 안의 자리 차례로 세운다. 글 밖을 가리키거나, 겹치거나, 같은 것을 두 번 골랐거나, 한 종류가 너무 많으면 받지 않는다. */
    private static List<MessageMention> placed(String text, List<MessageMention> mentions) {
        if (mentions == null || mentions.isEmpty()) {
            return List.of();
        }
        int textLength = text == null ? 0 : text.length();
        List<MessageMention> ordered = mentions.stream()
                .sorted(Comparator.comparingInt(MessageMention::start))
                .toList();
        Map<MessageMention.Kind, Integer> counts = new EnumMap<>(MessageMention.Kind.class);
        Set<MessageMention.Picked> picked = new HashSet<>();
        int taken = 0;
        for (MessageMention mention : ordered) {
            if (mention.end() > textLength) {
                throw new InvalidMessageMentionException("A mention points outside the text");
            }
            if (mention.start() < taken) {
                throw new InvalidMessageMentionException("Mentions must not overlap");
            }
            if (!picked.add(mention.picked())) {
                throw new InvalidMessageMentionException("The same thing is mentioned twice");
            }
            if (counts.merge(mention.kind(), 1, Integer::sum) > MessageMention.MAX_PER_KIND) {
                throw new InvalidMessageMentionException(
                        "At most " + MessageMention.MAX_PER_KIND + " mentions of each kind are allowed");
            }
            taken = mention.end();
        }
        return ordered;
    }
}
