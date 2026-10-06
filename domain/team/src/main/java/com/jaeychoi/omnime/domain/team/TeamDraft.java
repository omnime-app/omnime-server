package com.jaeychoi.omnime.domain.team;

import java.text.BreakIterator;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 모임을 만들거나 고칠 때 받는 칸 전부. 고치기도 칸 전체를 받는다 — 바꾸지 않은 칸은 지금 값을 그대로 담아 보낸다.
 *
 * <p>이름·설명은 앞뒤의 공백과 보이지 않는 글자(폭 없는 공백 등)를 떼고, 빈 설명은 설명 없음이다. 공개 여부와 들어오는 방식을
 * 비우면 기본값(비공개·모임장이 받으면)이다.
 *
 * <p><b>글자 수는 화면에 보이는 글자로 센다</b> — iOS {@code String.count}와 같다. 가족 그림 문자 👨‍👩‍👧, 국기 🇰🇷도 한 글자다.
 * 앱에서 20자로 보인 이름이 여기서 21자가 되면 안 된다.
 *
 * <p>공백과 보이지 않는 글자만으로 된 이름은 빈 이름이다. 화면에는 아무것도 없는 칩이 된다.
 *
 * @param imageAssetId 대표 사진. 비어 있으면 사진 없음
 * @param color 모임 색 {@code #RRGGBB}. 캘린더의 모임 칩과 모임 일정 색이 된다. 일정 분류의 색과 같은 규칙으로 받고 대문자로 둔다
 * @param endsAt 끝나는 날. {@code endPolicy}와 함께 있거나 함께 없다
 * @throws InvalidTeamException 칸이 규칙에 맞지 않는다(400)
 */
public record TeamDraft(
        String name,
        String description,
        UUID imageAssetId,
        String color,
        TeamVisibility visibility,
        JoinPolicy joinPolicy,
        Instant endsAt,
        EndPolicy endPolicy) {

    /** 이름은 이만큼까지다. 목록 한 줄·캘린더 칩에 들어가는 길이다. */
    public static final int MAX_NAME_LENGTH = 20;

    /** 설명은 이만큼까지다. */
    public static final int MAX_DESCRIPTION_LENGTH = 100;

    /** 모임 색. 일정 분류의 색({@code ScheduleCategory})과 같은 규칙이다 — 앱이 같은 색 고르기를 쓴다. */
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");

    public TeamDraft {
        name = name == null ? "" : trimInvisible(name);
        if (!hasVisible(name)) {
            throw new InvalidTeamException(InvalidTeamException.Reason.NAME_BLANK);
        }
        if (visibleLength(name) > MAX_NAME_LENGTH) {
            throw new InvalidTeamException(InvalidTeamException.Reason.NAME_TOO_LONG);
        }
        description = description == null ? null : trimInvisible(description);
        if (description != null && !hasVisible(description)) {
            description = null;
        }
        if (description != null && visibleLength(description) > MAX_DESCRIPTION_LENGTH) {
            throw new InvalidTeamException(InvalidTeamException.Reason.DESCRIPTION_TOO_LONG);
        }
        if (color == null || !HEX_COLOR.matcher(color).matches()) {
            throw new InvalidTeamException(InvalidTeamException.Reason.COLOR_INVALID);
        }
        color = color.toUpperCase(Locale.ROOT);
        visibility = visibility == null ? TeamVisibility.PRIVATE : visibility;
        joinPolicy = joinPolicy == null ? JoinPolicy.APPROVAL : joinPolicy;
        if ((endsAt == null) != (endPolicy == null)) {
            throw new InvalidTeamException(InvalidTeamException.Reason.END_INCOMPLETE);
        }
    }

    /** @throws InvalidTeamException 끝나는 날이 지금이거나 이미 지났다(400) */
    public void requireEndsAfter(Instant now) {
        if (endsAt != null && !endsAt.isAfter(now)) {
            throw new InvalidTeamException(InvalidTeamException.Reason.ENDS_IN_PAST);
        }
    }

    /** 화면에 보이는 글자 수(확장 grapheme cluster). JDK 20부터 {@link BreakIterator}가 이어 붙인 그림 문자를 한 글자로 끊는다. */
    private static int visibleLength(String text) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        int count = 0;
        while (characters.next() != BreakIterator.DONE) {
            count++;
        }
        return count;
    }

    /** 공백도 보이지 않는 글자도 아닌 글자가 하나라도 있다. */
    private static boolean hasVisible(String text) {
        return text.codePoints().anyMatch(codePoint -> !invisible(codePoint));
    }

    /**
     * 앞뒤의 공백과 보이지 않는 글자를 뗀다. 태그 글자(U+E0000–U+E007F)는 남긴다 — 잉글랜드 깃발 같은 그림 문자가 그것으로 끝나므로
     * 떼면 그림 문자가 깨진다.
     */
    private static String trimInvisible(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmable(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start && trimmable(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    private static boolean trimmable(int codePoint) {
        return invisible(codePoint) && !(codePoint >= 0xE0000 && codePoint <= 0xE007F);
    }

    /** 공백(줄바꿈 없는 공백·전각 공백 포함)이거나 폭 없는 서식 글자(U+200B·U+200D·U+2060·U+FEFF 등)다. */
    private static boolean invisible(int codePoint) {
        return Character.isWhitespace(codePoint)
                || Character.isSpaceChar(codePoint)
                || Character.getType(codePoint) == Character.FORMAT;
    }
}
