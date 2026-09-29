package com.jaeychoi.omnime.domain.admin.activity;

import java.time.Instant;

/**
 * 저장소가 읽어 온 활동 한 건. 요약 문장은 도메인이 만든다({@link UserActivity#of}) — 저장소는 사실만 칸으로 준다.
 *
 * <ul>
 *   <li>{@code subject} — 종류마다의 대상. 요청은 보낸 방식({@code text}·{@code image}·{@code memo}·{@code analysis}·
 *       {@code messenger}…), 등록·거절은 제안 조치({@code CREATE}·{@code UPDATE}…) 또는 손으로 만든 일정이면 {@code MANUAL},
 *       설정은 {@code automation}·{@code calendar_import}·{@code integration}.
 *   <li>{@code detail} — 요청은 결과({@code found}·{@code no_schedule}·{@code failed}·{@code held}·{@code answered}·
 *       {@code in_progress}), 등록은 어떻게 들어갔나({@code tapped}·{@code automatic}·{@code edited}·{@code manual}), 설정은 값
 *       (자동화 모드, 제공자 키). 거절은 비어 있다.
 *   <li>{@code found}·{@code registered} — 요청이 남긴 제안 수와 그중 캘린더에 들어간 수. 요청이 아니면 0이다.
 * </ul>
 *
 * <p>{@code key}는 같은 시각의 줄을 가르는 정렬 열쇠이자 커서의 일부다(종류 접두사 + 원본 id).
 */
public record ActivityRecord(
        Instant at, ActivityKind kind, String key, String subject, String detail, long found, long registered) {}
