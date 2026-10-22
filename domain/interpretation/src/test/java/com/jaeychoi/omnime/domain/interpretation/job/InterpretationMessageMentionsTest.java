package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * 보낸 말의 이름표({@link MessageMention}) — 글 안의 자리를 가리키므로 글 밖으로 나가거나 겹치지 않고, 같은 것을 두 번 고르지
 * 않으며, 종류마다 다섯까지다. 자리는 UTF-16 단위다.
 */
class InterpretationMessageMentionsTest {

    private static final Instant NOW = Instant.parse("2026-10-22T05:00:00Z");
    private static final UUID TEAM_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();

    @Test
    void keepsMentionsInTheOrderTheyAppearInTheText() {
        MessageMention schedule = MessageMention.schedule(SCHEDULE_ID, null, 7, 6);
        MessageMention team = MessageMention.team(TEAM_ID, 0, 6);

        InterpretationMessage message = said("@러닝 크루 #한강 러닝 8시로", List.of(schedule, team));

        assertThat(message.mentions()).containsExactly(team, schedule);
        assertThat(message.hasMentions()).isTrue();
    }

    /** 이모지 하나는 UTF-16으로 두 칸이다 — 앱의 NSRange와 같은 단위로 센다. */
    @Test
    void countsPositionsInUtf16Units() {
        String text = "🏃 @러닝 크루";

        InterpretationMessage message = said(text, List.of(MessageMention.team(TEAM_ID, 3, 6)));

        assertThat(text.substring(3, 9)).isEqualTo("@러닝 크루");
        assertThat(message.mentions()).hasSize(1);
    }

    @Test
    void rejectsAMentionOutsideTheText() {
        assertThatThrownBy(() -> said("@러닝", List.of(MessageMention.team(TEAM_ID, 0, 6))))
                .isInstanceOf(InvalidMessageMentionException.class);
    }

    @Test
    void rejectsOverlappingMentions() {
        assertThatThrownBy(() -> said(
                        "@러닝 크루 토요일",
                        List.of(MessageMention.team(TEAM_ID, 0, 6), MessageMention.schedule(SCHEDULE_ID, null, 3, 4))))
                .isInstanceOf(InvalidMessageMentionException.class);
    }

    /** 한 일정을 여러 모임에 만들고, 일정 둘의 날짜를 바꾼다 — 종류마다 여럿을 고를 수 있다. */
    @Test
    void allowsSeveralTeamsAndSeveralSchedules() {
        InterpretationMessage message = said(
                "@러닝 @독서 #치과 #회의 날짜 바꿔",
                List.of(
                        MessageMention.team(TEAM_ID, 0, 3),
                        MessageMention.team(UUID.randomUUID(), 4, 3),
                        MessageMention.schedule(SCHEDULE_ID, null, 8, 3),
                        MessageMention.schedule(UUID.randomUUID(), null, 12, 3)));

        assertThat(message.mentions()).hasSize(4);
    }

    @Test
    void rejectsTheSameTeamPickedTwice() {
        assertThatThrownBy(() -> said(
                        "@러닝 @러닝", List.of(MessageMention.team(TEAM_ID, 0, 3), MessageMention.team(TEAM_ID, 4, 3))))
                .isInstanceOf(InvalidMessageMentionException.class);
    }

    /** 같은 반복 일정이라도 다른 회차는 다른 것이다("#회의(월) #회의(수) 바꿔 줘"). */
    @Test
    void allowsTwoOccurrencesOfTheSameRepeatingSchedule() {
        InterpretationMessage message = said(
                "#회의 #회의 바꿔",
                List.of(
                        MessageMention.schedule(SCHEDULE_ID, LocalDate.of(2026, 10, 26), 0, 3),
                        MessageMention.schedule(SCHEDULE_ID, LocalDate.of(2026, 10, 28), 4, 3)));

        assertThat(message.mentions()).hasSize(2);
    }

    @Test
    void rejectsMoreThanFiveOfOneKind() {
        String text = "@가 @나 @다 @라 @마 @바";
        List<MessageMention> six = IntStream.range(0, 6)
                .mapToObj(i -> MessageMention.team(UUID.randomUUID(), i * 3, 2))
                .toList();

        assertThatThrownBy(() -> said(text, six)).isInstanceOf(InvalidMessageMentionException.class);
        assertThat(said(text, six.subList(0, 5)).mentions()).hasSize(5);
    }

    @Test
    void onlyAScheduleMentionNamesAnOccurrence() {
        assertThatThrownBy(
                        () -> new MessageMention(MessageMention.Kind.TEAM, TEAM_ID, LocalDate.of(2026, 10, 25), 0, 6))
                .isInstanceOf(InvalidMessageMentionException.class);
        assertThat(MessageMention.schedule(SCHEDULE_ID, LocalDate.of(2026, 10, 25), 0, 3)
                        .occurrenceDate())
                .isEqualTo(LocalDate.of(2026, 10, 25));
    }

    @Test
    void rejectsAnEmptyMention() {
        assertThatThrownBy(() -> MessageMention.team(TEAM_ID, 0, 0)).isInstanceOf(InvalidMessageMentionException.class);
    }

    /** 다시 보낸 요청은 같은 말을 다시 읽는 것이라 무엇을 집었는지도 같다. */
    @Test
    void aResentMessageKeepsItsMentions() {
        InterpretationMessage message = said("@러닝 크루 토요일", List.of(MessageMention.team(TEAM_ID, 0, 6)));

        assertThat(message.resent().mentions()).isEqualTo(message.mentions());
    }

    @Test
    void aMessageWithoutMentionsHasNone() {
        InterpretationMessage message = InterpretationMessage.ofText("내일 3시", NOW);

        assertThat(message.mentions()).isEmpty();
        assertThat(message.hasMentions()).isFalse();
    }

    private static InterpretationMessage said(String text, List<MessageMention> mentions) {
        return new InterpretationMessage(UUID.randomUUID(), text, List.of(), List.of(), NOW, null, mentions);
    }
}
