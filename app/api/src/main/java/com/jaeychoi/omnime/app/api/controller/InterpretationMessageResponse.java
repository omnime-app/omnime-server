package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;

/**
 * 요청에 담긴 말 한 번 — 보낸 글, 사진 몇 장, 함께 보낸 메모, 고른 모임·일정, 보낸 때. 보관함과 기록이 요청 하나를 말 목록으로
 * 그린다.
 *
 * <p><b>사진은 개수만 준다.</b> 미리보기 주소는 만료되는 presigned GET이라 목록에 실으면 화면을 열어 둔 채 시간이 지났을 때 깨진
 * 그림이 남는다. 기록은 요청 전체의 사진을 {@code inputAssets}로 따로 준다.
 *
 * <p>{@code text}에는 다시 보내며 덧붙인 한 줄의 표식을 싣지 않는다. 표식은 모델에게 교정이라고 알리려는 것이지 사용자가 적은
 * 글이 아니다 — 기록은 그 한 줄을 {@code hint}로 따로 준다. 덧붙인 한 줄만 든 말은 {@code text}가 비어 있다. 덧붙인 한 줄은 글
 * 뒤에 붙으므로 이름표의 자리는 그대로 맞는다.
 *
 * <p>{@code mentions}는 id와 자리만 준다. 이름은 {@code text}의 그 자리에 있다 — 보낸 뒤 모임 이름이 바뀌어도 말풍선은 보낸 그대로다.
 *
 * @param clientMessageId 앱이 이 말에 붙인 id. 앱이 만들지 않은 말(메신저·재시도·분석)에는 없다
 * @param memos 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다. 메모 없이 보낸 말은 빈 배열이다
 * @param mentions 고른 모임·일정. 글 안의 자리 차례다. 고르지 않은 말은 빈 배열이다
 */
public record InterpretationMessageResponse(
        UUID clientMessageId,
        String text,
        int imageCount,
        List<InterpretationMemoResponse> memos,
        List<MentionResponse> mentions,
        Instant sentAt) {

    static List<InterpretationMessageResponse> from(List<InterpretationMessage> messages) {
        return messages.stream()
                .map(message -> new InterpretationMessageResponse(
                        message.clientMessageId(),
                        UserCorrection.split(message.text()).input(),
                        message.objectKeys().size(),
                        InterpretationMemoResponse.from(message.memos()),
                        MentionResponse.from(message.mentions()),
                        message.sentAt()))
                .toList();
    }

    /** 고른 것 하나. {@code start}·{@code length}는 {@code text}의 UTF-16 자리다. */
    public record MentionResponse(MessageMention.Kind kind, UUID id, LocalDate occurrenceDate, int start, int length) {

        static List<MentionResponse> from(List<MessageMention> mentions) {
            return mentions.stream()
                    .map(mention -> new MentionResponse(
                            mention.kind(), mention.id(), mention.occurrenceDate(), mention.start(), mention.length()))
                    .toList();
        }
    }
}
