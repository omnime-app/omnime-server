package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleStepTitleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleStepNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleStepTitleTooLongException;
import com.jaeychoi.omnime.domain.schedule.exception.TooManyScheduleStepsException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleSteps;

class ScheduleStepsTest {

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-21T09:00:00Z"), ZoneOffset.UTC);

    private static final int MAX_STEPS = 10;
    private static final int MAX_TITLE_LENGTH = 40;
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, userId -> MAX_STEPS, MAX_TITLE_LENGTH, clock);
    /** 한도가 생기기 전(또는 구독 중)에 더 많이 적어 둔 일정을 만든다. */
    private final ReplaceScheduleSteps loose = new ReplaceScheduleSteps(schedules, steps, userId -> 50, 255, clock);

    private final SetScheduleStepDone setDone = new SetScheduleStepDone(schedules, steps, clock);
    private final ListScheduleSteps list = new ListScheduleSteps(steps);

    /** 화면이 보여준 차례가 사용자가 정한 것이다. 보낸 번호를 믿으면 빠진 번호와 겹친 번호가 들어온다. */
    @Test
    void numbersTheStepsInTheOrderTheyArrived() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        replace.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기", "보내기"));

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::title, ScheduleStep::sortOrder)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("자료 모으기", 0),
                        org.assertj.core.groups.Tuple.tuple("초안 쓰기", 1),
                        org.assertj.core.groups.Tuple.tuple("보내기", 2));
    }

    @Test
    void replacingWithAnEmptyListClearsEveryStep() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        replace.replace(userId, schedule.id(), List.of("하나", "둘"));

        replace.replace(userId, schedule.id(), List.of());

        assertThat(list.forSchedule(schedule.id())).isEmpty();
    }

    @Test
    void checksOneStepAndLeavesTheRestAlone() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("하나", "둘"));

        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::title, ScheduleStep::isDone)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("하나", true),
                        org.assertj.core.groups.Tuple.tuple("둘", false));
    }

    @Test
    void undoesACheck() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("하나"));
        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        setDone.set(userId, schedule.id(), created.getFirst().id(), false);

        assertThat(list.forSchedule(schedule.id()).getFirst().isDone()).isFalse();
    }

    /** 단계 id만으로 고치면 남의 단계를 번호만 알아내 건드릴 수 있다. */
    @Test
    void refusesAStepThatBelongsToAnotherSchedule() {
        UUID userId = UUID.randomUUID();
        Schedule mine = save(userId);
        Schedule other = save(userId);
        List<ScheduleStep> created = replace.replace(userId, other.id(), List.of("하나"));

        assertThatThrownBy(
                        () -> setDone.set(userId, mine.id(), created.getFirst().id(), true))
                .isInstanceOf(ScheduleStepNotFoundException.class);
    }

    @Test
    void refusesToTouchAnotherPersonsSchedule() {
        UUID owner = UUID.randomUUID();
        Schedule schedule = save(owner);

        assertThatThrownBy(() -> replace.replace(UUID.randomUUID(), schedule.id(), List.of("하나")))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    /** 요금제가 정한 수를 넘게 늘리지 못한다. */
    @Test
    void refusesMoreStepsThanTheLimit() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        assertThatThrownBy(() -> replace.replace(userId, schedule.id(), titles(MAX_STEPS + 1)))
                .isInstanceOf(TooManyScheduleStepsException.class);
    }

    @Test
    void acceptsExactlyTheLimit() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        replace.replace(userId, schedule.id(), titles(MAX_STEPS));

        assertThat(list.forSchedule(schedule.id())).hasSize(MAX_STEPS);
    }

    /**
     * 한도가 내려가기 전에(구독이 끝나기 전에) 더 많이 적어 둔 일정. 자르지 않고, 줄이거나 그대로 다시 저장하는 것은 통과한다 —
     * 넘친 일정에서 줄 하나 고치려다 막히면 아무것도 할 수 없다.
     */
    @Test
    void anOverfullListCanStillShrinkOrBeSavedAsIs() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        loose.replace(userId, schedule.id(), titles(30));

        replace.replace(userId, schedule.id(), titles(30));
        replace.replace(userId, schedule.id(), titles(15));

        assertThat(list.forSchedule(schedule.id())).hasSize(15);
    }

    @Test
    void anOverfullListCannotGrow() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        loose.replace(userId, schedule.id(), titles(30));

        assertThatThrownBy(() -> replace.replace(userId, schedule.id(), titles(31)))
                .isInstanceOf(TooManyScheduleStepsException.class);
    }

    @Test
    void refusesANewTitleLongerThanTheLimit() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        assertThatThrownBy(() -> replace.replace(userId, schedule.id(), List.of("가".repeat(41))))
                .isInstanceOf(ScheduleStepTitleTooLongException.class);
    }

    /** 앞뒤 공백은 세지 않는다. 저장되는 것은 다듬은 제목이다. */
    @Test
    void measuresTheTitleAfterTrimming() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        replace.replace(userId, schedule.id(), List.of("  " + "가".repeat(40) + "  "));

        assertThat(list.forSchedule(schedule.id()).getFirst().title()).hasSize(40);
    }

    /** 이미 있던 긴 제목은 그 줄을 고칠 때만 막는다. 옆 줄을 더하려다 막히면 안 된다. */
    @Test
    void keepsAnExistingLongTitleWhileOtherLinesChange() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        String longTitle = "가".repeat(60);
        loose.replace(userId, schedule.id(), List.of(longTitle));

        replace.replace(userId, schedule.id(), List.of(longTitle, "새 줄"));

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::title)
                .containsExactly(longTitle, "새 줄");
    }

    @Test
    void refusesAnEmptyTitle() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);

        assertThatThrownBy(() -> replace.replace(userId, schedule.id(), List.of("   ")))
                .isInstanceOf(InvalidScheduleStepTitleException.class);
    }

    /** 줄 하나를 더했다고 해 둔 것이 사라지면, 줄을 더한 대가가 너무 크다. */
    @Test
    void keepsWhatWasDoneWhenAStepIsAdded() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기"));
        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        replace.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기", "보내기"));

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::title, ScheduleStep::isDone)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("자료 모으기", true),
                        org.assertj.core.groups.Tuple.tuple("초안 쓰기", false),
                        org.assertj.core.groups.Tuple.tuple("보내기", false));
    }

    /** 글자가 달라진 줄은 다른 일이다. 고친 사람은 방금 그 줄을 보고 있었다. */
    @Test
    void clearsTheCheckWhenTheTitleChanges() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("자료 모으기"));
        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        replace.replace(userId, schedule.id(), List.of("자료 다시 모으기"));

        assertThat(list.forSchedule(schedule.id()).getFirst().isDone()).isFalse();
    }

    /** 같은 제목 둘 중 하나만 해 뒀다면 하나만 살아난다. 한 번 물려준 표시는 다시 쓰지 않는다. */
    @Test
    void carriesOneCheckPerMatchingTitle() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("확인", "확인"));
        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        replace.replace(userId, schedule.id(), List.of("확인", "확인", "확인"));

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::isDone)
                .containsExactly(true, false, false);
    }

    /** 지운 줄의 표시는 되살아나지 않는다. */
    @Test
    void dropsTheCheckOfARemovedStep() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("하나", "둘"));
        setDone.set(userId, schedule.id(), created.get(1).id(), true);

        replace.replace(userId, schedule.id(), List.of("하나"));
        replace.replace(userId, schedule.id(), List.of("하나", "둘"));

        assertThat(list.forSchedule(schedule.id()))
                .extracting(ScheduleStep::isDone)
                .containsExactly(false, false);
    }

    /** 달력 칸에는 "2/5" 두 숫자만 뜬다. 제목까지 실어 보낼 까닭이 없다. */
    @Test
    void countsProgressForTheCalendarCell() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId);
        List<ScheduleStep> created = replace.replace(userId, schedule.id(), List.of("하나", "둘", "셋"));
        setDone.set(userId, schedule.id(), created.getFirst().id(), true);

        assertThat(list.progress(List.of(schedule.id())).get(schedule.id()))
                .extracting("total", "done")
                .containsExactly(3, 1);
    }

    @Test
    void asksNothingWhenThereAreNoSchedulesToLookUp() {
        assertThat(list.progress(List.of())).isEmpty();
    }

    private Schedule save(UUID userId) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-21T09:00:00Z");
        return schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "제안서 내기",
                        null,
                        start,
                        start.plusHours(1),
                        false,
                        "UTC",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null)));
    }

    private static List<String> titles(int count) {
        return IntStream.range(0, count).mapToObj(index -> "단계 " + index).toList();
    }
}
