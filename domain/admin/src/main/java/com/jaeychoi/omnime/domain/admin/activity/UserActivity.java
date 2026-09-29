package com.jaeychoi.omnime.domain.admin.activity;

import java.time.Instant;
import java.util.Map;

/**
 * 회원 상세의 최근 활동 한 줄. {@code kind}는 {@code request}·{@code registration}·{@code rejection}·{@code setting}이고
 * ({@link ActivityKind}), {@code summary}는 운영자가 읽는 한 줄 요약이다. 일정 제목·요청 글 같은 사용자 내용은 싣지 않는다 —
 * 보낸 방식·결과·개수만 쓴다. 칸 그대로의 사실은 {@code subject}·{@code detail}에 있다.
 */
public record UserActivity(Instant at, String kind, String summary, String subject, String detail) {

    private static final Map<String, String> SOURCES = Map.of(
            "text", "글",
            "image", "사진",
            "voice", "음성",
            "share", "공유",
            "memo", "메모",
            "analysis", "AI 분석",
            "messenger", "메신저 자동");

    private static final Map<String, String> ACTIONS = Map.of(
            "CREATE", "새 일정",
            "UPDATE", "일정 바꾸기",
            "CANCEL", "일정 취소",
            "ADD_STEPS", "하위 작업 더하기",
            "EDIT_STEPS", "하위 작업 고치기",
            "EDIT_COURSE", "코스 고치기",
            "MANUAL", "직접 만든 일정");

    private static final Map<String, String> HOW = Map.of(
            "tapped", "눌러서 등록",
            "automatic", "자동 등록",
            "edited", "고쳐서 등록",
            "manual", "직접 등록");

    private static final Map<String, String> OUTCOMES = Map.of(
            "no_schedule", "일정 없음",
            "failed", "실패",
            "held", "한도 초과로 보관",
            "answered", "제안 없이 답함",
            "in_progress", "처리 중");

    private static final Map<String, String> SETTINGS = Map.of(
            "automation", "자동화 기본",
            "calendar_import", "캘린더 연결",
            "integration", "메신저 연동");

    public static UserActivity of(ActivityRecord record) {
        return new UserActivity(record.at(), record.kind().key(), summary(record), record.subject(), record.detail());
    }

    private static String summary(ActivityRecord record) {
        return switch (record.kind()) {
            case REQUEST -> "요청 · " + name(SOURCES, record.subject()) + " → " + requestOutcome(record);
            case REGISTRATION -> name(HOW, record.detail()) + " · " + name(ACTIONS, record.subject());
            case REJECTION -> "거절 · " + name(ACTIONS, record.subject());
            case SETTING -> name(SETTINGS, record.subject()) + " · " + record.detail();
        };
    }

    private static String requestOutcome(ActivityRecord record) {
        if (record.found() > 0) {
            return "일정 " + record.found() + "개 발견 → " + record.registered() + "개 등록";
        }
        return name(OUTCOMES, record.detail());
    }

    /** 모르는 값은 그대로 보인다 — 새 값이 생겨도 줄이 사라지지 않는다. */
    private static String name(Map<String, String> names, String value) {
        return value == null ? "-" : names.getOrDefault(value, value);
    }
}
