package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;

/**
 * 요청에 담긴 말 한 번 — 보낸 글, 사진 몇 장, 함께 보낸 메모, 보낸 때. 보관함과 기록이 요청 하나를 말 목록으로 그린다.
 *
 * <p><b>사진은 개수만 준다.</b> 미리보기 주소는 만료되는 presigned GET이라 목록에 실으면 화면을 열어 둔 채 시간이 지났을 때 깨진
 * 그림이 남는다. 기록은 요청 전체의 사진을 {@code inputAssets}로 따로 준다.
 *
 * <p>{@code text}에는 다시 보내며 덧붙인 한 줄의 표식을 싣지 않는다. 표식은 모델에게 교정이라고 알리려는 것이지 사용자가 적은
 * 글이 아니다 — 기록은 그 한 줄을 {@code hint}로 따로 준다. 덧붙인 한 줄만 든 말은 {@code text}가 비어 있다.
 *
 * @param clientMessageId 앱이 이 말에 붙인 id. 앱이 만들지 않은 말(메신저·재시도·분석)에는 없다
 * @param memos 함께 보낸 메모. 적은 차례(오래된 것이 먼저)다. 메모 없이 보낸 말은 빈 배열이다
 */
public record InterpretationMessageResponse(
        UUID clientMessageId, String text, int imageCount, List<InterpretationMemoResponse> memos, Instant sentAt) {

    static List<InterpretationMessageResponse> from(List<InterpretationMessage> messages) {
        return messages.stream()
                .map(message -> new InterpretationMessageResponse(
                        message.clientMessageId(),
                        UserCorrection.split(message.text()).input(),
                        message.objectKeys().size(),
                        InterpretationMemoResponse.from(message.memos()),
                        message.sentAt()))
                .toList();
    }
}
