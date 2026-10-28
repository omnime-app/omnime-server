package com.jaeychoi.omnime.domain.support.ops;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.support.CaseDecision;

/**
 * 버튼과 창이 들고 다니는 글자. {@code b:<건>:<버튼>:<버전>}(버튼), {@code m:<건>:<버튼>:<버전>}(창 제출). 버전이 실려 낡은 버튼은 실행되지
 * 않는다. 운영 채널은 이 글자를 그대로 돌려줄 뿐이고, 믿을 것은 서명과 운영자 짝이다 — 글자 자체는 아무 권한도 주지 않는다.
 */
public final class ButtonIds {

    private ButtonIds() {}

    public record Pressed(UUID caseId, CaseDecision decision, int version, boolean modal) {}

    /**
     * 서버 에러 알림의 [조사]. {@code a:<지문 12자>:<초>:<요청 id 또는 ->}. 만드는 쪽은 에러 알림(logback appender)이라 이 클래스를 모른다
     * — 모양은 시험이 같은 글자로 고정한다.
     */
    public record AlertButton(String fingerprint, java.time.Instant at, Optional<String> requestId) {}

    public static String alert(String fingerprint, long epochSecond, Optional<String> requestId) {
        return "a:" + fingerprint + ":" + epochSecond + ":" + requestId.orElse("-");
    }

    public static Optional<AlertButton> parseAlert(String id) {
        if (id == null || !id.startsWith("a:")) {
            return Optional.empty();
        }
        String[] parts = id.split(":", 4);
        if (parts.length != 4 || !parts[1].matches("[0-9a-f]{12}") || !parts[3].matches("[A-Za-z0-9_-]{1,40}")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new AlertButton(
                    parts[1],
                    java.time.Instant.ofEpochSecond(Long.parseLong(parts[2])),
                    parts[3].equals("-") ? Optional.empty() : Optional.of(parts[3])));
        } catch (NumberFormatException malformed) {
            return Optional.empty();
        }
    }

    public static String button(UUID caseId, CaseDecision decision, int version) {
        return "b:" + caseId + ":" + decision.name() + ":" + version;
    }

    public static String modal(UUID caseId, CaseDecision decision, int version) {
        return "m:" + caseId + ":" + decision.name() + ":" + version;
    }

    /** 모르는 모양이면 비어 있다 — 지어낸 글자로 아무것도 하지 않는다. */
    public static Optional<Pressed> parse(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String[] parts = id.split(":");
        if (parts.length != 4 || !(parts[0].equals("b") || parts[0].equals("m"))) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Pressed(
                    UUID.fromString(parts[1]),
                    CaseDecision.valueOf(parts[2]),
                    Integer.parseInt(parts[3]),
                    parts[0].equals("m")));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }
}
