package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.ActionFailures;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAnswerChangedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollLastAnswerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RestoreTimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ViewTimePoll;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;

/**
 * 일정 조율 답의 바로 보내기 — 자동 모드·확신이어도 마지막 답이거나 말이 흐릿하면 카드다. 보내기가 걸리면 기다리는 카드가 되고, 바로 보낸
 * 답은 앞의 답으로 되돌린다. 조율은 금 11/6, 토 11/7, 토 11/14 하루 종일 조율이다.
 */
class PollAnswerAutoApplyTest {
    private static final AgentDefinition TEAM = new AgentDefinition(
            "team", "agent-team", Set.of("propose_poll_answer"), new AgentLimits(5, 4, 8, 4000), true);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate FRI = LocalDate.of(2026, 11, 6);
    private static final LocalDate SAT = LocalDate.of(2026, 11, 7);
    private static final LocalDate NEXT_SAT = LocalDate.of(2026, 11, 14);

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final TimePoll poll = poll();

    private final List<TimePollReply> sent = new ArrayList<>();
    private final List<Optional<TimePollReply>> restored = new ArrayList<>();
    private RuntimeException refusal;
    /** 나 말고 아직 고르지 않은 사람 수(조율 화면). 0이면 내 답이 마지막이다. */
    private int othersPending = 1;
    /** 투표를 잠근 뒤에 본 나 말고 아직 고르지 않은 사람 수. 화면을 본 뒤 남이 답하면 화면보다 적다. */
    private int othersPendingUnderLock = 1;
    /** 바로 보낸 뒤 그 사람이 다시 답했다. */
    private boolean answeredAgain;

    private final List<TimePollReply> undone = new ArrayList<>();

    private TimePollMember mine;
    private List<TimePollCell> myCells = List.of();

    private final ProposePollAnswerTool tool;
    private final PendingActions actions;

    PollAnswerAutoApplyTest() {
        mine = new TimePollMember(me, TimePollJoinedVia.ASKED, TimePollAnswer.PENDING, null);
        ViewTimePoll view = new ViewTimePoll(null, null, null, null) {
            @Override
            public TimePollView view(UUID userId, UUID pollId, ZoneId viewerZone) {
                int members = 4;
                int answered = members - othersPending - (mine.pending() ? 1 : 0);
                return new TimePollView(
                        poll, null, "만든 사람", mine, myCells, answered, members, null, null, null, List.of(), null);
            }
        };
        AnswerTimePoll answer = new AnswerTimePoll(null, null, Clock.systemUTC()) {
            @Override
            public TimePoll answer(UUID userId, UUID pollId, TimePollReply reply) {
                if (refusal != null) {
                    throw refusal;
                }
                sent.add(reply);
                return poll;
            }

            /** 잠근 뒤의 답 상태로 마지막 답을 가른다 — 앞서 본 조율 화면과 다를 수 있다. */
            @Override
            public TimePoll answerUnlessLast(UUID userId, UUID pollId, TimePollReply reply) {
                if (othersPendingUnderLock == 0) {
                    throw new TimePollLastAnswerException(pollId);
                }
                return answer(userId, pollId, reply);
            }
        };
        RestoreTimePollAnswer restore = new RestoreTimePollAnswer(null, Clock.systemUTC()) {
            @Override
            public void restore(UUID userId, UUID pollId, TimePollReply sentReply, Optional<TimePollReply> previous) {
                if (answeredAgain) {
                    throw new TimePollAnswerChangedException(pollId);
                }
                undone.add(sentReply);
                restored.add(previous);
            }
        };
        AutoApply autoApply = new AutoApply(
                new GetAutomationSettings(InMemoryUsers.with(new User(me, Nickname.of("재영"), SEOUL)), settings));
        PendingActions[] holder = new PendingActions[1];
        tool = new ProposePollAnswerTool(
                () -> holder[0], new PollDesk(view, userId -> SEOUL), answer, restore, json, autoApply);
        actions = new PendingActions(
                store, List.of(tool), Clock.systemUTC(), Duration.ofHours(24), ActionFailures.NONE, Duration.ofDays(7));
        holder[0] = actions;
        settings.save(new AutomationSettings(me, AutomationMode.AUTOMATIC, Map.of(), 0.85));
    }

    @Test
    void sendsAClearAnswerRightAway() throws Exception {
        PendingAction action = answered("11/7 토요일 돼", "\"2026-11-07\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(action.autoApplied()).isTrue();
        assertThat(action.summary()).isEqualTo("‘주말 등산’ 조율에 내 되는 때를 보냈어요");
        assertThat(sent).containsExactly(TimePollReply.of(List.of(TimePollCell.day(SAT))));
    }

    /** 토요일이 둘이다 — 어느 토요일인지 코드가 알 수 없으니 확신이 높아도 묻는다. */
    @Test
    void asksWhenAWeekdayHitsSeveralCandidates() throws Exception {
        PendingAction action = answered("토요일 돼", "\"2026-11-07\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(sent).isEmpty();
    }

    /** 말한 때 중 후보에 들지 않는 것이 있으면 남은 칸만 보내지 않는다. */
    @Test
    void asksWhenPartOfWhatWasSaidIsNotACandidate() throws Exception {
        PendingAction action = answered("6일이랑 8일 돼", "\"2026-11-06\",\"2026-11-08\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(sent).isEmpty();
    }

    /** 내 답으로 조율이 마감되고 만든 사람에게 알림이 간다 — 되돌릴 수 없어 늘 묻는다. */
    @Test
    void asksWhenThisWouldBeTheLastAnswer() throws Exception {
        othersPending = 0;
        othersPendingUnderLock = 0;

        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", 100);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(sent).isEmpty();
    }

    /** 조율 화면을 본 뒤 남이 답해 내 답이 마지막이 되었다 — 잠근 뒤에 보고 아무것도 보내지 않은 카드가 된다. */
    @Test
    void asksWhenSomeoneElseAnsweredFirstAndThisBecameTheLastAnswer() throws Exception {
        othersPending = 1;
        othersPendingUnderLock = 0;

        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", 100);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(action.autoApplied()).isFalse();
        assertThat(sent).isEmpty();
    }

    /** 요일은 앞 턴에 말했다("토요일 돼" → "응 보내 줘") — 이번 턴의 말이 어느 토요일인지 받쳐 주지 않는다. */
    @Test
    void asksWhenTheDayCameFromAnEarlierTurn() throws Exception {
        PendingAction action = answered("응 보내 줘", "\"2026-11-07\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(sent).isEmpty();
    }

    /** 같은 요일의 후보를 다 골랐으면 고를 것이 없었다. */
    @Test
    void sendsRightAwayWhenEveryCandidateOfThatWeekdayIsPicked() throws Exception {
        PendingAction action = answered("다 돼", "\"2026-11-06\",\"2026-11-07\",\"2026-11-14\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.DONE);
    }

    /** 바로 보낸 뒤 다시 답했으면 되돌리기가 그 답을 덮지 않는다. */
    @Test
    void refusesToUndoWhenTheAnswerWasChangedSince() throws Exception {
        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", 95);
        answeredAgain = true;

        assertThatThrownBy(() -> actions.undo(me, action.id())).isInstanceOf(ActionNoLongerReversibleException.class);
        assertThat(restored).isEmpty();
        assertThat(store.find(me, action.id())
                        .orElseThrow()
                        .automatic()
                        .orElseThrow()
                        .undoneAt())
                .as("되돌린 것으로 남지 않는다")
                .isEmpty();
    }

    @Test
    void asksWithoutConfidence() throws Exception {
        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", null);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
    }

    @Test
    void asksInManualMode() throws Exception {
        settings.save(new AutomationSettings(me, AutomationMode.MANUAL, Map.of(), 0.5));

        assertThat(answered("11/7 돼", "\"2026-11-07\"", 100).status()).isEqualTo(PendingAction.Status.PENDING);
    }

    /** 보내기가 걸리면(그사이 마감) 아무것도 보내지 않은 기다리는 카드가 된다. */
    @Test
    void fallsBackToACardWhenSendingIsRefused() throws Exception {
        refusal = new TimePollClosedException(poll.id(), TimePollStatus.CLOSED);

        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", 95);

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(action.summary()).isEqualTo("‘주말 등산’ 조율에 내 되는 때를 보내요");
        assertThat(actions.pending(me)).extracting(PendingAction::id).containsExactly(action.id());
    }

    /** 처음 답이었으면 되돌리기는 답을 거둔다. */
    @Test
    void undoingAFirstAnswerWithdrawsIt() throws Exception {
        PendingAction action = answered("11/7 돼", "\"2026-11-07\"", 95);

        actions.undo(me, action.id());

        assertThat(restored).containsExactly(Optional.empty());
        assertThat(undone).as("보낸 답이 지금 답인지 견준다").containsExactly(TimePollReply.of(List.of(TimePollCell.day(SAT))));
    }

    /** 앞에 답이 있었으면 그 답으로 돌린다. */
    @Test
    void undoingAChangedAnswerPutsBackTheEarlierOne() throws Exception {
        mine = new TimePollMember(me, TimePollJoinedVia.ASKED, TimePollAnswer.AVAILABLE, Instant.now());
        myCells = List.of(TimePollCell.day(FRI));
        PendingAction action = answered("11/14 토요일로 바꿔 줘", "\"2026-11-14\"", 95);
        assertThat(action.autoApplied()).isTrue();

        actions.undo(me, action.id());

        assertThat(restored).containsExactly(Optional.of(TimePollReply.of(List.of(TimePollCell.day(FRI)))));
    }

    private PendingAction answered(String said, String times, Integer confidence) throws Exception {
        String ref = refs.register(conversation, me, AssistantKinds.POLL, poll.id());
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "team")
                .forTurn(said, Optional.of("text"), Optional.of(UUID.randomUUID()));
        String arguments = "{\"poll\":\"%s\",\"my_times\":[%s]%s}"
                .formatted(ref, times, confidence == null ? "" : ",\"confidence\":" + confidence);
        ToolResult result = new ToolGate(List.of(tool), refs, (principal, kind, id) -> true, call -> {}, json)
                .call(TEAM, context, new ToolCall("c1", "propose_poll_answer", json.readTree(arguments)));
        assertThat(result.content()).as(result.content()).doesNotContain("not_proposed");
        return store.ofRequests(me, List.of(context.requestId().orElseThrow())).getFirst();
    }

    private static TimePoll poll() {
        return new TimePoll(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "주말 등산",
                null,
                null,
                false,
                TimePollUnit.DAY,
                TimePollDateMode.DATES,
                List.of(FRI, SAT, NEXT_SAT),
                null,
                null,
                null,
                null,
                null,
                1,
                SEOUL,
                Instant.parse("2026-11-05T12:00:00Z"),
                null,
                null,
                List.of(),
                TimePollStatus.OPEN,
                null,
                null,
                null,
                null,
                null,
                null,
                Instant.parse("2026-10-29T00:00:00Z"),
                Instant.parse("2026-10-29T00:00:00Z"));
    }
}
