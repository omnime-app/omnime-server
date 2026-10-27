package com.jaeychoi.omnime.app.api.config;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAnswerNotices;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 문의한 사람에게 "문의에 답변이 왔어요"(기획 2026-10-28 문의함 Q1). 본문은 문의 제목을 따옴표로 인용한 것뿐이고 <b>답 본문은 싣지
 * 않는다</b> — 알림 미리보기는 잠금 화면에도 보이고, 답은 문의함에서 읽는다. 누르면 앱이 {@code inquiryId}의 상세를 연다.
 *
 * <p>갈래는 {@link NotificationCategory#MODERATION}(마스터 스위치만 따른다). <b>문의 하나에 한 번</b>이다 — 답하기가 이미 답한 문의를
 * 막고(409), 장부 키({@link NotificationKey#inquiryAnswered})가 문의 하나라 두 번째 안전망이 된다. 커밋된 뒤에 보낸다.
 *
 * <p><b>정지된 계정에도 간다</b>(기획 2026-10-28) — 다른 알림은 정지된 사람에게 가지 않지만, 정지 사유를 물은 사람이 답이 온 것을 알
 * 길이 이것뿐이다. 그래서 이 알림만 {@link SendPushNotification#sendEvenIfSuspended}로 보낸다. 없는 계정·탈퇴한 계정에는 가지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class InquiryAnsweredPushes implements InquiryAnswerNotices {

    static final String TITLE = "문의에 답변이 왔어요";
    static final String TYPE = "inquiry_answered";

    private final SendPushNotification push;
    private final AfterCommit afterCommit;

    @Override
    public void answered(UUID userId, UUID inquiryId, String title) {
        PushNotification notice = new PushNotification(
                TITLE, new QuotedTitle(title).quoted(), Map.of("type", TYPE, "inquiryId", inquiryId.toString()));
        afterCommit.run(() -> {
            try {
                push.sendEvenIfSuspended(
                        userId, NotificationCategory.MODERATION, NotificationKey.inquiryAnswered(inquiryId), notice);
            } catch (RuntimeException failed) {
                log.warn("inquiry answered push failed: inquiry={}: {}", inquiryId, failed.toString());
            }
        });
    }
}
