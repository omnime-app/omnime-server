package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Locale;

/**
 * 찾던 일정이 <b>바꿀 수 없는 일정</b>으로 있었다 — 공휴일이거나 외부 캘린더에서 가져온 일정이다. 둘 다 대상
 * 후보에 오르지 않으므로(공휴일은 다른 테이블, 가져온 일정은 읽기 전용) 찾기는 "없다"로 끝나는데, 사용자는 달력에서
 * 그 일정을 보고 있다. "없어요" 대신 "공휴일이라 바꿀 수 없어요"라고 말할 근거가 이것이다.
 *
 * <p>{@code #}으로 고른 일정은 찾지 않으므로 이름이 아니라 <b>권한</b>으로 막힌다 — 만든 사람만 수정할 수 있거나({@code
 * EDIT_NOT_ALLOWED}), 만든 사람만 삭제할 수 있거나({@code DELETE_NOT_ALLOWED}), 끝난 모임의 일정이다({@code TEAM_ENDED}). 셋은 고른
 * 일정에만 나온다(옛 앱은 이 값을 받지 않는다).
 *
 * <p>{@code provider}는 가져온 일정의 출처 이름(예: "네이버 예약")이다. 공휴일에는 없다.
 */
public record BlockedMatch(Kind kind, String title, String provider) {

    /** 이름을 맞대 볼 때 이보다 짧은 쪽은 포함 관계로 보지 않는다. 한 글자는 어디에나 들어 있다. */
    private static final int MIN_CONTAINED_LENGTH = 2;

    public enum Kind {
        HOLIDAY,
        IMPORTED,
        EDIT_NOT_ALLOWED,
        DELETE_NOT_ALLOWED,
        TEAM_ENDED
    }

    public BlockedMatch {
        if (kind == null) {
            throw new IllegalArgumentException("kind is required");
        }
        provider = kind != Kind.IMPORTED || provider == null || provider.isBlank() ? null : provider.strip();
    }

    public static BlockedMatch holiday(String name) {
        return new BlockedMatch(Kind.HOLIDAY, name, null);
    }

    public static BlockedMatch imported(String title, String provider) {
        return new BlockedMatch(Kind.IMPORTED, title, provider);
    }

    /** 고른 일정을 권한 때문에 바꿀 수 없다. {@code kind}는 {@code EDIT_NOT_ALLOWED}·{@code DELETE_NOT_ALLOWED}·{@code TEAM_ENDED}다. */
    public static BlockedMatch refused(Kind kind, String title) {
        if (kind == Kind.HOLIDAY || kind == Kind.IMPORTED) {
            throw new IllegalArgumentException("a refusal is about permission, not a holiday or an imported schedule");
        }
        return new BlockedMatch(kind, title, null);
    }

    /**
     * 검색어가 이 이름을 가리키는지. <b>임베딩을 쓰지 않는다</b> — 이것은 "없다"를 "바꿀 수 없다"로 바꿔 말하는 한
     * 줄이라, 닮은 것이 아니라 같은 이름일 때만 말한다. 대소문자·공백·문장부호를 걷어 낸 뒤 같거나 한쪽이 다른
     * 쪽을 품으면 맞다("추석 연휴" ↔ "추석", "PT 예약" ↔ "pt예약").
     */
    public boolean isNamedBy(String query) {
        String said = normalized(query);
        String name = normalized(title);
        if (said.isEmpty() || name.isEmpty()) {
            return false;
        }
        if (said.equals(name)) {
            return true;
        }
        String shorter = said.length() < name.length() ? said : name;
        String longer = shorter == said ? name : said;
        return shorter.length() >= MIN_CONTAINED_LENGTH && longer.contains(shorter);
    }

    private static String normalized(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder kept = new StringBuilder();
        value.toLowerCase(Locale.ROOT)
                .codePoints()
                .filter(Character::isLetterOrDigit)
                .forEach(kept::appendCodePoint);
        return kept.toString();
    }
}
