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
