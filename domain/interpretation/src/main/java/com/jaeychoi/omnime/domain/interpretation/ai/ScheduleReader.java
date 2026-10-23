package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 입력을 AI에게 읽혀 <b>해석 결과 JSON</b>을 받는 자리. 해석 서비스는 이 JSON을 읽어 대상 찾기·제안 만들기를 한다.
 *
 * <p>구현은 {@code SplitScheduleReader} — 가르기 → 할 일별 지시문으로 나눠 읽는다. 답은 {@code {"events":[...],"truncated":bool}}
 * 모양이고, 해석 서비스의 뒤쪽은 이 모양만 안다. 달력에 물은 말이 있었으면 그 찾기 조건이 {@code "view":{...}}로 곁들여진다. 시험은 이 자리에 답을 그대로 돌려주는 리더를 끼운다.
 */
public interface ScheduleReader {

    Reading read(Input input);

    /**
     * @param now 직접 보낸 글과 사진의 기준 시각(사용자 시간대) — 그것을 말한 때(메시지가 올라온 시각, 사용자가 보낸 시각)
     * @param messages 읽을 말. <b>차례대로</b> — 메모가 적은 차례로 먼저, 직접 보낸 글이 마지막이다. 말마다 제 기준 시각을 든다
     * @param hint 다시 보내며 덧붙인 한 줄(HINT). 없으면 비어 있다
     * @param automatic 메신저에서 저절로 읽은 것인지(사용량 장부가 가른다)
     * @param earlier 대화의 앞 턴(EARLIER 블록 글, {@code EarlierConversation#block}). 대화 요청이 아니거나 앞 턴이 없으면 빈 글이다.
     *     가르기와 변경 지시문에만 싣는다
     * @param previous 메신저 방 묶음 앞의 말(PREVIOUS). 앞 묶음에서 이미 읽었거나 관문에서 떨어진 말이라 문맥으로만 읽는다 — 가르기에만
     *     싣는다. 방 묶음이 아니면 비어 있다
     * @param picked 이번 말에서 {@code #}으로 고른 일정의 EARLIER 번호({@code EarlierConversation#pickedNumbers}). 변경 조각은 이
     *     번호들을 가리킨다 — 가르기가 하나만 골랐어도("#치과 #회의 날짜 바꿔") 고른 것 전부다. 고르지 않았으면 비어 있다
     */
    record Input(
            UUID userId,
            ZonedDateTime now,
            List<Message> messages,
            String hint,
            List<URI> imageUrls,
            boolean automatic,
            String earlier,
            List<Message> previous,
            List<Integer> picked,
            /**
             * AI 대화에서 {@code @}으로 고른 모임의 멤버 이름(나 빼고, 여럿을 골랐으면 합친 것). 비어 있지 않으면 새 일정에 모임 조각을
             * 붙이고 REFERENCE에 이 이름들을 한 줄로 준다 — "민수랑"의 "민수"가 사람인지 곳인지 가리게. 이름을 멤버에 맞추는 것은 서버다.
             */
            List<String> teamMembers,
            /** 새 일정에 모임 조각을 붙인다 — AI 대화에서 만들 수 있는 모임을 하나 이상 골랐다. */
            boolean forTeam) {

        public Input {
            messages = messages == null ? List.of() : List.copyOf(messages);
            previous = previous == null ? List.of() : List.copyOf(previous);
            imageUrls = imageUrls == null ? List.of() : List.copyOf(imageUrls);
            earlier = earlier == null ? "" : earlier;
            picked = picked == null ? List.of() : List.copyOf(picked);
            teamMembers = teamMembers == null ? List.of() : List.copyOf(teamMembers);
        }

        public Input(
                UUID userId,
                ZonedDateTime now,
                List<Message> messages,
                String hint,
                List<URI> imageUrls,
                boolean automatic,
                String earlier,
                List<Message> previous,
                List<Integer> picked) {
            this(userId, now, messages, hint, imageUrls, automatic, earlier, previous, picked, List.of(), false);
        }

        /** 고른 일정이 없는 입력. */
        public Input(
                UUID userId,
                ZonedDateTime now,
                List<Message> messages,
                String hint,
                List<URI> imageUrls,
                boolean automatic,
                String earlier,
                List<Message> previous) {
            this(userId, now, messages, hint, imageUrls, automatic, earlier, previous, List.of());
        }

        /** 보낸 글 하나(와 덧붙인 한 줄). 메모도 앞 턴도 없이 온 입력의 모양이다. */
        public Input(
                UUID userId, ZonedDateTime now, UserCorrection.Split split, List<URI> imageUrls, boolean automatic) {
            this(
                    userId,
                    now,
                    split.input() == null || split.input().isBlank()
                            ? List.of()
                            : List.of(Message.sent(split.input(), now)),
                    split.hint(),
                    imageUrls,
                    automatic,
                    "",
                    List.of());
        }

        /** 말을 차례대로 이은 글. 지시문 없이 답을 돌려주는 시험용 리더가 쓴다. */
        public String text() {
            return messages.stream().map(Message::text).collect(Collectors.joining("\n"));
        }
    }

    /**
     * 읽을 말 한 마디.
     *
     * @param saidAt 이 말의 기준 시각(사용자 시간대). 메모는 적은 때, 보낸 글은 보낸 때, 방 글은 방에 올라온 때다
     * @param speaker 메신저 방에서 말한 사람의 가명(A, B, C …). 사용자가 보낸 말과 메모에는 없다
     */
    record Message(String text, MessageKind kind, ZonedDateTime saidAt, String speaker) {

        public static Message written(String text, ZonedDateTime writtenAt) {
            return new Message(text, MessageKind.WRITTEN, writtenAt, null);
        }

        public static Message sent(String text, ZonedDateTime sentAt) {
            return new Message(text, MessageKind.SENT, sentAt, null);
        }

        /** 메신저 방에 올라온 글. 누가 말했는지는 가명으로만 든다. */
        public static Message posted(String text, String speaker, ZonedDateTime postedAt) {
            return new Message(text, MessageKind.SENT, postedAt, speaker);
        }
    }

    /** 말이 어떻게 들어왔는지. 지시문의 REFERENCE 줄에 그대로 적힌다. */
    enum MessageKind {
        /** 메모장에 적어 두었다가 함께 보낸 메모. */
        WRITTEN("written"),
        /** 지금 직접 보낸 글. */
        SENT("sent");

        private final String label;

        MessageKind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * @param json 해석 결과. 지금 지시문의 답과 같은 모양이다
     * @param model 답한 모델. 여러 번 불렀으면 쉼표로 잇는다
     * @param promptVersion 지시문 판. 여러 지시문이면 그 판들
     */
    record Reading(String json, String model, String promptVersion) {}
}
