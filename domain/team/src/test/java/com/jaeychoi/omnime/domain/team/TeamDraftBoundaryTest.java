package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/**
 * 모임 칸의 경계값 — 이름 20자, 설명 100자, 빈 이름, 색, 끝나는 날.
 *
 * <p><b>글자 수는 화면에 보이는 글자로 센다</b> — iOS {@code String.count}와 같다. 그림 문자 😀(UTF-16 2칸), 가족 👨‍👩‍👧(코드
 * 포인트 5개), 국기 🇰🇷(2개)가 모두 한 글자다. 앱에서 20자로 보인 이름이 서버에서 21자가 되면 앱이 통과시킨 이름이 400을 받는다.
 *
 * <p>앞뒤의 공백과 보이지 않는 글자는 떼고 센다. 공백과 보이지 않는 글자(줄바꿈 없는 공백·전각 공백·폭 없는 공백 등)만 있는 이름은
 * 빈 이름이다 — 화면에는 빈 칩으로 보인다.
 */
class TeamDraftBoundaryTest {

    private static final String GRINNING = "😀"; // 😀 — 코드 포인트 1개, UTF-16 2칸
    private static final String FAMILY = "👨‍👩‍👧"; // 👨‍👩‍👧 — 코드 포인트 5개
    private static final String KOREA = "🇰🇷"; // 🇰🇷 — 지역 표시 글자 2개
    // 잉글랜드 깃발 — 검은 깃발 + 태그 글자들 + 끝 태그(U+E007F). 태그 글자는 서식 글자(Cf)다.
    private static final String ENGLAND = "🏴󠁧󠁢󠁥󠁮󠁧󠁿";
    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

    @Test
    void acceptsATwentyCharacterKoreanNameAndRefusesTwentyOne() {
        assertThat(draftNamed("가".repeat(20)).name()).hasSize(20);
        assertInvalid(() -> draftNamed("가".repeat(21)), InvalidTeamException.Reason.NAME_TOO_LONG);
    }

    /** 그림 문자 20개는 UTF-16으로 40칸이지만 20자다. */
    @Test
    void countsAnEmojiAsOneCharacterSoTwentyEmojiPass() {
        String twenty = GRINNING.repeat(20);
        assertThat(twenty.length()).as("UTF-16으로는 40칸").isEqualTo(40);

        assertThat(draftNamed(twenty).name()).isEqualTo(twenty);
        assertInvalid(() -> draftNamed(GRINNING.repeat(21)), InvalidTeamException.Reason.NAME_TOO_LONG);
    }

    /** 이어 붙인 그림 문자는 보이는 대로 한 글자다 — 가족 20개(코드 포인트 100개)가 통과하고 21개는 막힌다. */
    @Test
    void countsAJoinedEmojiAsOneVisibleCharacter() {
        assertThat(FAMILY.codePointCount(0, FAMILY.length())).isEqualTo(5);

        assertThat(draftNamed(FAMILY.repeat(20)).name()).isEqualTo(FAMILY.repeat(20));
        assertInvalid(() -> draftNamed(FAMILY.repeat(21)), InvalidTeamException.Reason.NAME_TOO_LONG);
        assertInvalid(() -> draftNamed(FAMILY.repeat(20) + "가"), InvalidTeamException.Reason.NAME_TOO_LONG);
    }

    /** 국기도 한 글자다 — 지역 표시 글자 두 개가 한 국기다. 국기 19개 + 한글 1자 = 20자. */
    @Test
    void countsAFlagAsOneVisibleCharacter() {
        assertThat(draftNamed(KOREA.repeat(19) + "가").name()).isEqualTo(KOREA.repeat(19) + "가");
        assertInvalid(() -> draftNamed(KOREA.repeat(21)), InvalidTeamException.Reason.NAME_TOO_LONG);
    }

    @Test
    void stripsSurroundingWhitespaceAndInvisibleCharactersBeforeCountingTheName() {
        assertThat(draftNamed("  " + "가".repeat(20) + " \t").name()).isEqualTo("가".repeat(20));
        assertThat(draftNamed("​ 주말 등산﻿　").name()).isEqualTo("주말 등산");
    }

    /** 끝을 떼어도 그림 문자를 깨지 않는다 — 잉글랜드 깃발은 태그 글자(서식 글자)로 끝나지만 그대로 남고 한 글자로 센다. */
    @Test
    void keepsATagSequenceFlagAtTheEndIntactAndCountsItAsOne() {
        assertThat(draftNamed("가".repeat(19) + ENGLAND).name()).isEqualTo("가".repeat(19) + ENGLAND);
        assertInvalid(() -> draftNamed("가".repeat(20) + ENGLAND), InvalidTeamException.Reason.NAME_TOO_LONG);
    }

    /** 비었거나 공백(전각 공백 포함)뿐인 이름은 빈 이름이다. */
    @Test
    void refusesANameThatIsEmptyOrOnlyWhitespace() {
        for (String blank : new String[] {null, "", " ", "   ", "\t\n", "　"}) {
            assertInvalid(() -> draftNamed(blank), InvalidTeamException.Reason.NAME_BLANK);
        }
    }

    /** 줄바꿈 없는 공백·폭 없는 공백·이음 글자·BOM처럼 보이지 않는 글자만 있는 이름도 빈 이름이다. */
    @Test
    void refusesANameMadeOnlyOfInvisibleCharacters() {
        String[] invisible = {" ", "​", "‌", "‍", "⁠", "﻿", "​  ﻿　"};

        for (String name : invisible) {
            assertInvalid(() -> draftNamed(name), InvalidTeamException.Reason.NAME_BLANK);
        }
    }

    @Test
    void acceptsAHundredCharacterDescriptionAndRefusesAHundredAndOne() {
        assertThat(draftDescribed("나".repeat(100)).description()).hasSize(100);
        assertInvalid(() -> draftDescribed("나".repeat(101)), InvalidTeamException.Reason.DESCRIPTION_TOO_LONG);
    }

    @Test
    void countsDescriptionByVisibleCharactersAndStripsBeforeCounting() {
        assertThat(draftDescribed(FAMILY.repeat(100)).description()).isEqualTo(FAMILY.repeat(100));
        assertInvalid(() -> draftDescribed(GRINNING.repeat(101)), InvalidTeamException.Reason.DESCRIPTION_TOO_LONG);
        assertThat(draftDescribed("\n" + "나".repeat(100) + "  ").description()).isEqualTo("나".repeat(100));
    }

    @Test
    void treatsABlankOrInvisibleDescriptionAsNoDescription() {
        assertThat(draftDescribed("").description()).isNull();
        assertThat(draftDescribed("   ").description()).isNull();
        assertThat(draftDescribed("​ ").description()).isNull();
    }

    /** 색은 일정 분류와 같은 규칙 {@code #RRGGBB}이고 대문자로 둔다. */
    @Test
    void acceptsASixDigitHexColorAndStoresItUppercase() {
        assertThat(draftColored("#FF8A00").color()).isEqualTo("#FF8A00");
        assertThat(draftColored("#ff8a0b").color()).isEqualTo("#FF8A0B");
    }

    /** 5자리·7자리·#이 없는 것·색 이름·앞뒤 공백(일정 분류처럼 떼지 않는다)·빈 값은 모두 {@code COLOR_INVALID}. */
    @Test
    void refusesAnythingButASixDigitHexColor() {
        String[] invalid = {"#FF8A0", "#FF8A000", "FF8A00", "#GG8A00", "빨강", " #FF8A00", "#FFF", "", null};

        for (String color : invalid) {
            assertInvalid(() -> draftColored(color), InvalidTeamException.Reason.COLOR_INVALID);
        }
    }

    @Test
    void refusesAnEndDateWithoutAPolicyAndAPolicyWithoutAnEndDate() {
        assertInvalid(
                () -> new TeamDraft("모임", null, null, "#FF8A00", null, null, NOW.plusSeconds(60), null),
                InvalidTeamException.Reason.END_INCOMPLETE);
        assertInvalid(
                () -> new TeamDraft("모임", null, null, "#FF8A00", null, null, null, EndPolicy.ARCHIVE),
                InvalidTeamException.Reason.END_INCOMPLETE);
    }

    /** 끝나는 날은 지금보다 뒤여야 한다 — 지금과 같으면 이미 끝난 것이다. 1나노초 뒤면 된다. */
    @Test
    void refusesAnEndDateEqualToNowButAcceptsOneNanosecondLater() {
        TeamDraft atNow = new TeamDraft("모임", null, null, "#FF8A00", null, null, NOW, EndPolicy.ARCHIVE);
        TeamDraft justAfter =
                new TeamDraft("모임", null, null, "#FF8A00", null, null, NOW.plusNanos(1), EndPolicy.ARCHIVE);

        assertInvalid(() -> atNow.requireEndsAfter(NOW), InvalidTeamException.Reason.ENDS_IN_PAST);
        justAfter.requireEndsAfter(NOW);
    }

    private static TeamDraft draftNamed(String name) {
        return new TeamDraft(name, null, null, "#FF8A00", null, null, null, null);
    }

    private static TeamDraft draftDescribed(String description) {
        return new TeamDraft("모임", description, null, "#FF8A00", null, null, null, null);
    }

    private static TeamDraft draftColored(String color) {
        return new TeamDraft("모임", null, null, color, null, null, null, null);
    }

    private static void assertInvalid(ThrowingCallable call, InvalidTeamException.Reason reason) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(InvalidTeamException.class, failure -> assertThat(failure.reason())
                        .isEqualTo(reason));
    }
}
