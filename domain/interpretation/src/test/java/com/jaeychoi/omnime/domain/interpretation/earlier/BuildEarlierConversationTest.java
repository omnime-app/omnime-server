package com.jaeychoi.omnime.domain.interpretation.earlier;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.conversation.ConversationWindow;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.job.RoomJobs;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;

/**
 * 대화의 앞 턴(EARLIER) — 어떤 턴이 들어가는지(대화 경계, 끝난 마지막 셋), 턴마다 어떤 줄이 어떤 표시로 들어가는지, 보기의 번호를
 * 대화에 보인 그대로 쓰는지, 나머지 번호가 이어지는지, 길이가 예산 안인지. 글 모양은 2026-09-28 초안(context.txt)과 같다.
 */
class BuildEarlierConversationTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 서울 2026-09-28(월) 12:00. */
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();
    /** 수락한 새 일정 제안 → 만든 일정. */
    private final Map<UUID, UUID> created = new HashMap<>();

    /**
     * 초안의 세 턴 — 대기 중인 새 일정, 보기의 답(보통 일정과 종일 할 일), 수락한 새 일정. 보기의 번호는 대화에 보인 1·2 그대로이고,
     * 나머지는 오래된 턴부터 3·4다.
     */
    @Test
    void drawsTheTurnsInTheDraftFormat() {
        finished(turn("내일 치과", minutesAgo(30)), pendingCreate("치과", "2026-09-29T00:00+09:00", null, true));
        UUID meeting = UUID.randomUUID();
        UUID report = UUID.randomUUID();
        calendar.with(timed(meeting, "주간 회의", "2026-10-06T10:00+09:00", "2026-10-06T11:00+09:00"));
        calendar.with(new CalendarEntry(
                report,
                null,
                "보고서 마감",
                OffsetDateTime.parse("2026-10-06T00:00+09:00"),
                OffsetDateTime.parse("2026-10-07T00:00+09:00"),
                true,
                ViewKind.TODO,
                false,
                false));
        viewed(turn("10월 6일 일정 뭐 있어?", minutesAgo(20)), meeting, report);
        UUID dinner = UUID.randomUUID();
        calendar.with(timed(dinner, "민지와 저녁", "2026-10-03T19:00+09:00", "2026-10-03T20:00+09:00"));
        finished(turn("민지랑 저녁 금요일", minutesAgo(10)), acceptedCreate(dinner, "민지와 저녁"));

        EarlierConversation earlier = builder().of(current("그리고 2번 11시로"));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "내일 치과" -> [3] 치과 · 2026-09-29 all day · pending
                        user: "10월 6일 일정 뭐 있어?" -> [1] 주간 회의 · 2026-10-06 10:00-11:00 [2] 보고서 마감 · TODO due 2026-10-06
                        user: "민지랑 저녁 금요일" -> [4] 민지와 저녁 · 2026-10-03 19:00-20:00 · added
                        """);
        assertThat(earlier.items())
                .extracting(EarlierItem::number, EarlierItem::kind)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(3, EarlierItemKind.PROPOSAL),
                        org.assertj.core.groups.Tuple.tuple(1, EarlierItemKind.SCHEDULE),
                        org.assertj.core.groups.Tuple.tuple(2, EarlierItemKind.SCHEDULE),
                        org.assertj.core.groups.Tuple.tuple(4, EarlierItemKind.SCHEDULE));
        assertThat(earlier.item(1).orElseThrow().id()).isEqualTo(meeting);
        assertThat(earlier.item(4).orElseThrow().id()).isEqualTo(dinner);
    }

    /**
     * 사용자는 가장 최근 보기의 목록을 보고 번호를 말한다 — 지운 줄 때문에 사이가 비어도 보인 번호 그대로다(1, 3). 앞의 보기는 그때까지
     * 쓴 가장 큰 번호 다음을 받고, 두 보기에 같은 일정이 있으면 최근 보기의 번호가 이긴다.
     */
    @Test
    void keepsTheShownNumbersOfTheLatestViewEvenWithGapsAndContinuesAfterThem() {
        UUID shared = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        calendar.with(timed(shared, "스탠드업", "2026-09-29T09:00+09:00", "2026-09-29T09:15+09:00"));
        calendar.with(timed(older, "점심", "2026-09-29T12:00+09:00", "2026-09-29T13:00+09:00"));
        calendar.with(timed(third, "회고", "2026-09-29T17:00+09:00", "2026-09-29T18:00+09:00"));
        viewed(turn("내일 뭐 있어?", minutesAgo(30)), older, shared);
        // 두 번째 줄의 일정은 그사이 지워졌다 — 대화에서도 빠지고 3번은 3번이다.
        viewed(turn("내일 오전 오후 다 보여줘", minutesAgo(10)), shared, gone, third);

        EarlierConversation earlier = builder().of(current("3번 취소"));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "내일 뭐 있어?" -> [4] 점심 · 2026-09-29 12:00-13:00
                        user: "내일 오전 오후 다 보여줘" -> [1] 스탠드업 · 2026-09-29 09:00-09:15 [3] 회고 · 2026-09-29 17:00-18:00
                        """);
        assertThat(earlier.item(3).orElseThrow().id()).isEqualTo(third);
        assertThat(earlier.item(2)).isEmpty();
    }

    /**
     * 끝난 마지막 세 턴이다. 붙잡힌 턴·기다리는 묶음은 모델이 볼 답이 없어 빠지고, 빈손으로 끝난 턴은 말만 싣는다. 읽는 요청 자신과 그
     * 뒤에 생긴 턴은 없다.
     */
    @Test
    void takesTheLastThreeFinishedTurnsBeforeTheRequest() {
        finished(turn("첫째", minutesAgo(60)), pendingCreate("하나", "2026-09-29T09:00+09:00", null, false));
        finished(turn("둘째", minutesAgo(50)), pendingCreate("둘", "2026-09-29T10:00+09:00", null, false));
        finished(turn("셋째", minutesAgo(40)), pendingCreate("셋", "2026-09-29T11:00+09:00", null, false));
        jobs.save(turn("붙잡힌 말", minutesAgo(35)).held());
        InterpretationJob nothing = jobs.save(turn("고마워", minutesAgo(30)));
        jobs.claim(nothing.id(), NOW);
        jobs.finishNoSchedule(nothing.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        finished(turn("넷째", minutesAgo(20)), pendingCreate("넷", "2026-09-29T12:00+09:00", null, false));
        InterpretationJob reading = current("아니 4시로");
        jobs.save(turn("뒤에 보낸 말", NOW).waiting());

        EarlierConversation earlier = builder().of(reading);

        assertThat(earlier.turns()).extracting(turn -> turn.said().getFirst()).containsExactly("셋째", "고마워", "넷째");
        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "셋째" -> [1] 셋 · 2026-09-29 11:00-12:00 · pending
                        user: "고마워"
                        user: "넷째" -> [2] 넷 · 2026-09-29 12:00-13:00 · pending
                        """);
    }

    /** 자정을 넘겨 이어진 대화는 한 대화다 — 00:10에 읽는 요청에 어제 23:50의 턴이 든다. 그보다 세 시간 앞의 턴은 다른 대화다. */
    @Test
    void includesATurnFromBeforeMidnightWhenTheChatRanAcrossIt() {
        Instant tenPastMidnight = Instant.parse("2026-09-27T15:10:00Z");
        finished(
                turn("어제 저녁", Instant.parse("2026-09-27T12:00:00Z")),
                pendingCreate("저녁", "2026-09-29T19:00+09:00", null, false));
        finished(
                turn("모레 치과", Instant.parse("2026-09-27T14:50:00Z")),
                pendingCreate("치과", "2026-09-29T15:00+09:00", null, false));

        EarlierConversation earlier = builder(tenPastMidnight).of(current("아니 4시로", tenPastMidnight));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "모레 치과" -> [1] 치과 · 2026-09-29 15:00-16:00 · pending
                        """);
    }

    /** 한 턴에 다섯 줄까지다. 같은 일정은 처음 나온 턴의 한 줄뿐이다 — 만든 일정을 뒤 턴에서 옮겨도 두 번 적지 않는다. */
    @Test
    void capsEachTurnAtFiveAndListsAScheduleOnce() {
        finished(
                turn("시간표", minutesAgo(40)),
                IntStream.rangeClosed(1, 7)
                        .mapToObj(hour ->
                                pendingCreate("수업" + hour, "2026-09-29T%02d:00+09:00".formatted(8 + hour), null, false))
                        .toArray(ScheduleProposal[]::new));
        UUID dinner = UUID.randomUUID();
        calendar.with(timed(dinner, "저녁", "2026-10-03T19:00+09:00", "2026-10-03T20:00+09:00"));
        finished(turn("금요일 저녁", minutesAgo(30)), acceptedCreate(dinner, "저녁"));
        finished(turn("저녁 8시로", minutesAgo(20)), update(dinner, ProposalStatus.ACCEPTED));

        EarlierConversation earlier = builder().of(current("그거 취소"));

        assertThat(earlier.turns().getFirst().entries()).hasSize(BuildEarlierConversation.PER_TURN);
        assertThat(earlier.turns().get(1).entries()).singleElement().satisfies(entry -> assertThat(entry.text())
                .endsWith("· added"));
        assertThat(earlier.turns().get(2).entries()).isEmpty();
        assertThat(earlier.items()).extracting(EarlierItem::number).containsExactly(1, 2, 3, 4, 5, 6);
    }

    /**
     * 변경·취소는 가리킨 일정의 지금 모습(표시 없음)이다. 거절한 변경, 거절·고쳐진 새 일정은 없다. 지운 일정(반영한 취소)도 없다.
     */
    @Test
    void listsTargetsOfChangesAndSkipsRejectedOrCorrectedOnes() {
        UUID moved = UUID.randomUUID();
        UUID refused = UUID.randomUUID();
        calendar.with(timed(moved, "PT", "2026-09-30T19:00+09:00", "2026-09-30T20:00+09:00"));
        calendar.with(timed(refused, "요가", "2026-09-30T07:00+09:00", "2026-09-30T08:00+09:00"));
        finished(
                turn("PT 7시로, 요가도", minutesAgo(30)),
                update(moved, ProposalStatus.PENDING),
                update(refused, ProposalStatus.REJECTED),
                pendingCreate("버린 것", "2026-09-30T09:00+09:00", null, false).rejected());
        finished(turn("치과 3시", minutesAgo(20)), corrected("치과"));

        EarlierConversation earlier = builder().of(current("PT 30분 당겨"));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "PT 7시로, 요가도" -> [1] PT · 2026-09-30 19:00-20:00
                        user: "치과 3시"
                        """);
    }

    /** 대화 요청이 아니면 앞 턴이 없다 — 메신저에서 읽은 말은 대화의 말이 아니다. 대화의 첫 턴도, 번호 붙일 줄이 없는 대화도 없다. */
    @Test
    void givesNothingOutsideAConversationOrWithoutNumberedLines() {
        InterpretationJob fromMessenger = jobs.save(RoomJobs.single(USER_ID, "slack", "내일 회의", NOW));

        assertThat(builder().of(current("첫 말"))).isEqualTo(EarlierConversation.none());

        InterpretationJob nothing = jobs.save(turn("안녕", minutesAgo(5)));
        jobs.claim(nothing.id(), NOW);
        jobs.finishNoSchedule(nothing.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        finished(turn("내일 치과", minutesAgo(4)), pendingCreate("치과", "2026-09-29T00:00+09:00", null, true));

        assertThat(builder().of(fromMessenger)).isEqualTo(EarlierConversation.none());
        assertThat(builder().of(current("아니 3시로")).isEmpty()).isFalse();
        assertThat(EarlierConversation.none().block()).isEmpty();
    }

    /**
     * 긴 말·긴 제목·여러 날짜의 줄 열다섯이면 블록이 예산을 넘는다 — 오래된 턴의 줄부터 빼서 어림 {@value
     * BuildEarlierConversation#TOKEN_BUDGET}토큰 안에 둔다. 번호는 다시 매기지 않는다. 가장 나쁜 경우의 블록은 표준 출력으로 남겨
     * o200k_base로 잰다(보고).
     */
    @Test
    void staysWithinTheTokenBudget() {
        String longSaid = "내일 오후 세 시에 강남역 근처 스타벅스에서 민지랑 프로젝트 회의하고 끝나면 저녁 먹기로 했어 그리고 금요일 치과 예약도 잡아줘 ".repeat(5);
        String longTitle = "강남역 스타벅스 리저브 2층 창가 자리에서 하는 분기 프로젝트 킥오프 회의";
        for (int turn = 0; turn < 3; turn++) {
            int base = turn * 5;
            finished(
                    jobs.save(sent(new InterpretationMessage(
                            null, longSaid, List.of(), List.of(), minutesAgo(30 - turn * 10), null))),
                    IntStream.range(0, 5)
                            .mapToObj(index -> pendingCreate(
                                    longTitle + (base + index),
                                    "2026-10-06T10:00+09:00",
                                    "2026-10-07T11:00+09:00",
                                    false))
                            .toArray(ScheduleProposal[]::new));
        }

        EarlierConversation earlier = builder().of(current("3번 취소"));

        assertThat(BuildEarlierConversation.weightOf(earlier.block()))
                .isLessThanOrEqualTo(BuildEarlierConversation.TOKEN_BUDGET);
        assertThat(earlier.turns().getLast().entries()).hasSize(BuildEarlierConversation.PER_TURN);
        assertThat(earlier.turns().getFirst().entries().size())
                .isLessThan(earlier.turns().getLast().entries().size());
        assertThat(earlier.turns().getFirst().said().getFirst())
                .hasSize(BuildEarlierConversation.SAID_MAX)
                .endsWith("…");
        System.out.println("EARLIER worst case:\n" + earlier.block());
    }

    /** #으로 고른 일정은 대화의 첫 말이어도 picked 줄로 실린다 — 지금 모습, 글에 나온 차례, 1번부터. */
    @Test
    void drawsThePickedSchedulesEvenOnTheFirstTurn() {
        UUID dentist = UUID.randomUUID();
        UUID meeting = UUID.randomUUID();
        calendar.with(timed(dentist, "치과", "2026-10-22T15:00+09:00", "2026-10-22T16:00+09:00"));
        calendar.with(timed(meeting, "팀 회의", "2026-10-27T10:00+09:00", "2026-10-27T11:00+09:00"));

        EarlierConversation earlier = builder()
                .of(jobs.save(sent(new InterpretationMessage(
                        null,
                        "#치과 #팀 회의 날짜 바꿔 줘",
                        List.of(),
                        List.of(),
                        NOW,
                        null,
                        List.of(
                                MessageMention.schedule(dentist, null, 0, 3),
                                MessageMention.schedule(meeting, null, 4, 5))))));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        picked: [1] 치과 · 2026-10-22 15:00-16:00 [2] 팀 회의 · 2026-10-27 10:00-11:00
                        """);
        assertThat(earlier.pickedNumbers()).containsExactly(1, 2);
        assertThat(earlier.items()).extracting(EarlierItem::kind).containsOnly(EarlierItemKind.PICKED);
    }

    /**
     * 고른 일정의 번호는 앞 턴의 가장 큰 번호 다음이다. 지웠거나 볼 수 없게 된 일정도 번호를 받는다 — 모델이 그 번호를 가리켜야 다른
     * 일정을 짐작해 찾지 않는다.
     */
    @Test
    void numbersThePickedAfterTheEarlierTurnsAndKeepsAGoneOne() {
        finished(turn("내일 치과", minutesAgo(10)), pendingCreate("치과", "2026-09-29T00:00+09:00", null, true));
        UUID yoga = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        calendar.with(timed(yoga, "요가", "2026-09-30T07:00+09:00", "2026-09-30T08:00+09:00"));

        EarlierConversation earlier = builder()
                .of(jobs.save(sent(new InterpretationMessage(
                        null,
                        "#요가 #수영 취소",
                        List.of(),
                        List.of(),
                        NOW,
                        null,
                        List.of(
                                MessageMention.schedule(yoga, null, 0, 3),
                                MessageMention.schedule(gone, null, 4, 3))))));

        assertThat(earlier.block())
                .isEqualTo(
                        """
                        EARLIER
                        user: "내일 치과" -> [1] 치과 · 2026-09-29 all day · pending
                        picked: [2] 요가 · 2026-09-30 07:00-08:00 [3] (unavailable)
                        """);
        assertThat(earlier.item(3)).hasValue(new EarlierItem(3, EarlierItemKind.PICKED, gone));
    }

    private BuildEarlierConversation builder() {
        return builder(NOW);
    }

    private BuildEarlierConversation builder(Instant now) {
        return new BuildEarlierConversation(
                jobs,
                new ConversationWindow(jobs, userId -> SEOUL, Clock.fixed(now, ZoneOffset.UTC), Duration.ofHours(1)),
                new ListRequestProposals(jobs, proposals),
                new ListRequestViews(views, calendar),
                calendar,
                this::createdOf,
                userId -> SEOUL);
    }

    private Map<UUID, UUID> createdOf(UUID userId, Collection<UUID> proposalIds) {
        return proposalIds.stream()
                .filter(created::containsKey)
                .collect(Collectors.toMap(Function.identity(), created::get));
    }

    private static Instant minutesAgo(int minutes) {
        return NOW.minus(Duration.ofMinutes(minutes));
    }

    private InterpretationJob turn(String text, Instant at) {
        return sent(new InterpretationMessage(null, text, List.of(), List.of(), at, null));
    }

    private static InterpretationJob sent(InterpretationMessage message) {
        return InterpretationJob.userSubmitted(USER_ID, InterpretationEntryPoint.DIRECT, message, false, false);
    }

    /** 읽는 요청. 앞 턴보다 늦게 만든다(id가 시간순이다). */
    private InterpretationJob current(String text) {
        return current(text, NOW);
    }

    private InterpretationJob current(String text, Instant at) {
        return jobs.save(turn(text, at));
    }

    /** 제안을 낸 턴. 여럿이면 한 묶음이다. */
    private void finished(InterpretationJob job, ScheduleProposal... made) {
        UUID group = made.length > 1 ? UUID.randomUUID() : null;
        for (ScheduleProposal proposal : made) {
            proposals.save(group == null ? proposal : proposal.inGroup(group));
        }
        jobs.save(job);
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), made.length == 0 ? null : made[0].id(), NOW);
    }

    /** 달력에 물은 턴. 줄은 준 차례(1부터)다. */
    private void viewed(InterpretationJob job, UUID... scheduleIds) {
        jobs.save(job);
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), null, NOW);
        List<ViewItem> items =
                List.of(scheduleIds).stream().map(id -> new ViewItem(id, null)).toList();
        views.save(
                job.id(),
                new CalendarViewAnswer(
                        new ViewConditions(
                                LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30), null, null, null, false),
                        items.size(),
                        items));
    }

    private static CalendarEntry timed(UUID id, String title, String start, String end) {
        return new CalendarEntry(
                id,
                null,
                title,
                OffsetDateTime.parse(start),
                OffsetDateTime.parse(end),
                false,
                ViewKind.PLAIN,
                false,
                false);
    }

    private static ScheduleProposal pendingCreate(String title, String start, String end, boolean allDay) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                title,
                List.of(),
                new ScheduleDraft(
                        title,
                        OffsetDateTime.parse(start),
                        null,
                        null,
                        null,
                        end == null
                                ? allDay ? null : OffsetDateTime.parse(start).plusHours(1)
                                : OffsetDateTime.parse(end),
                        allDay,
                        null,
                        null,
                        null,
                        DraftCategoryKind.PLAIN,
                        DraftRecurrence.NONE,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }

    private ScheduleProposal acceptedCreate(UUID scheduleId, String title) {
        ScheduleProposal accepted =
                pendingCreate(title, "2026-10-03T19:00+09:00", null, false).accepted();
        created.put(accepted.id(), scheduleId);
        return accepted;
    }

    private ScheduleProposal corrected(String title) {
        ScheduleProposal old = pendingCreate(title, "2026-09-29T15:00+09:00", null, false);
        proposals.save(old);
        proposals.markCorrected(old.id(), USER_ID, UUID.randomUUID());
        return proposals.findByIdAndUserId(old.id(), USER_ID).orElseThrow();
    }

    private static ScheduleProposal update(UUID target, ProposalStatus status) {
        ScheduleProposal proposal = ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.UPDATE,
                List.of(target),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "원문",
                List.of(),
                new ScheduleDraft(
                        null,
                        null,
                        null,
                        null,
                        LocalTime.of(20, 0),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
        return switch (status) {
            case PENDING -> proposal;
            case ACCEPTED -> proposal.accepted();
            case REJECTED -> proposal.rejected();
            default -> throw new IllegalArgumentException(status.name());
        };
    }
}
