package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.moderation.word.ContentNotAllowedException;

import lombok.RequiredArgsConstructor;

/**
 * 다른 사람에게 보이는 글을 저장하기 전에 금칙어를 본다(Apple 가이드라인 1.2, 기획 2026-10-08 Q3). 걸리면 422
 * {@code CONTENT_NOT_ALLOWED}이고 저장하지 않는다.
 *
 * <p><b>보이는 글만 본다.</b> 모임 이름·설명, 닉네임, 모임 일정·일정 조율 제목은 늘 남에게 보인다. 개인 일정의 제목은 내 캘린더에만
 * 있으면 보지 않는다 — 남에게 보이는 일정인지는 {@link ScheduleTextExposure}가 답한다. 공유 링크를 만드는 순간에도 제목을 본다 — 그때부터
 * 링크를 받은 사람에게 보인다.
 *
 * <p>모임·일정 도메인은 금칙어를 모르고 요청 칸 이름도 모르므로 HTTP 경계에서 본다(요청 검증과 같은 자리).
 */
@Component
@RequiredArgsConstructor
class VisibleTextGuard {

    private final ContentFilter filter;
    private final ScheduleTextExposure exposure;

    /** @throws ContentNotAllowedException {@code field}에 금칙어가 있다 */
    void require(String field, String text) {
        filter.requireAllowed(field, text);
    }

    /** 일정의 새 제목. 남에게 보이는 일정일 때만 본다. 제목을 바꾸지 않으면({@code null}) 볼 것이 없다. */
    void requireScheduleTitle(UUID userId, UUID scheduleId, String title) {
        if (title == null || filter.allows(title)) {
            return;
        }
        if (exposure.visibleToOthers(userId, scheduleId)) {
            throw new ContentNotAllowedException("title");
        }
    }

    /** 공유 링크를 만들기 직전 — 지금 제목이 링크 미리보기로 남에게 보이게 된다. */
    void requireShareableTitle(UUID userId, UUID scheduleId) {
        exposure.titleOf(userId, scheduleId).ifPresent(title -> filter.requireAllowed("title", title));
    }
}
