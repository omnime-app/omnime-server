package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalTeam;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushRecipientPolicy;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;

/**
 * 이 자리가 하는 판단은 둘이다 — <b>알릴 것인가</b>와 <b>어느 갈래인가</b>. 앞을 틀리면 연동에서
 * 흘러드는 잡담이 알림으로 쏟아지고, 뒤를 틀리면 사용자가 끈 스위치가 다른 알림을 막는다.
 */
class InterpretationResultPushNotifierTest {

    private static final UUID USER_ID = UUID.fromString("0f5d5b7a-1b2c-4d3e-8f90-a1b2c3d4e5f6");
    private static final UUID JOB_ID = UUID.fromString("1a2b3c4d-5e6f-4a8b-9c0d-1e2f3a4b5c6d");
    private static final UUID PROPOSAL_ID = UUID.fromString("2b3c4d5e-6f70-4b9c-8d1e-2f3a4b5c6d7e");
    private static final Instant NOW = Instant.parse("2026-09-10T06:00:00Z");

    private final List<PushNotification> sent = new ArrayList<>();
    private final List<NotificationCategory> asked = new ArrayList<>();
    private final StubJobs jobs = new StubJobs();
    private final StubSubscriber subscriber = new StubSubscriber();
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryPendingActionStore actions = new InMemoryPendingActionStore();
    private final Map<UUID, String> answers = new java.util.HashMap<>();

    private static final UUID TEAM_ID = UUID.fromString("3c4d5e6f-7081-4c9d-8e1f-3a4b5c6d7e8f");
    private static final UUID MEMBER_ID = UUID.fromString("4d5e6f70-8192-4dae-9f20-4b5c6d7e8f90");
    private static final UUID CONNECTION_ID = UUID.fromString("5e6f7081-92a3-4ebf-8031-5c6d7e8f9001");

    private final List<UUID> recipients = new ArrayList<>();
    private TeamLifecycle teamStatus = TeamLifecycle.ACTIVE;

    InterpretationResultPushNotifierTest() {
        new InterpretationResultPushNotifier(
                        subscriber,
                        jobs,
                        sender(),
                        views,
                        new ListRequestProposals(jobs, proposals),
                        proposals,
                        teamDirectory(),
                        new SlackOnly(),
                        new JobAnswers() {
                            @Override
                            public void save(UUID jobId, String answer) {
                                answers.put(jobId, answer);
                            }

                            @Override
                            public Map<UUID, String> answersOf(UUID userId, Collection<UUID> jobIds) {
                                return jobIds.stream()
                                        .filter(answers::containsKey)
                                        .collect(java.util.stream.Collectors.toMap(id -> id, answers::get));
                            }
                        },
                        actions)
                .start();
    }

    /** 메신저 연동은 모두 모임에 붙는다. 모임에 붙지 않은 메신저 잡(지난 잡)은 알릴 사람이 없다 — 옛 "연동 일정" 갈래는 없다. */
    @Test
    void staysQuietForAMessengerJobOutsideATeam() {
        completed(job("slack", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent).isEmpty();
    }

    /**
     * 모임 연동에서 확인을 기다리는 일정을 찾으면 그 모임 멤버 모두(모임장 포함)에게 "모임" 갈래로 알린다. 제목은 모임 이름, 본문은
     * "{메신저}의 ‘{방}’에서 ‘{제목}’ 일정을 찾았어요"(2026-10-05 사용자 확정).
     */
    @Test
    void tellsEveryTeammateWhenATeamConnectionFoundASchedule() {
        teamRequest(teamPending("프로젝트 회의"));

        assertThat(asked).containsOnly(NotificationCategory.TEAM);
        assertThat(recipients).containsExactlyInAnyOrder(USER_ID, MEMBER_ID);
        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsOnly(tuple("Omnime 프로젝트팀", "Slack의 ‘general’에서 ‘프로젝트 회의’ 일정을 찾았어요."));
        assertThat(sent.getFirst().data())
                .containsEntry("type", "team_proposal_found")
                .containsEntry("teamId", TEAM_ID.toString());
    }

    @Test
    void namesTheRestWhenSeveralWereFound() {
        teamRequest(teamPending("회의"), teamPending("회식"));

        assertThat(sent).extracting(PushNotification::body).containsOnly("Slack의 ‘general’에서 ‘회의’ 외 1개 일정을 찾았어요.");
    }

    /** 자동으로 모임 일정을 만들었으면 찾음 알림은 없다 — 모임 일정의 참여 요청 알림이 간다. */
    @Test
    void staysQuietWhenTheTeamScheduleWasCreatedAutomatically() {
        teamRequest(teamPending("회의").accepted());

        assertThat(sent).isEmpty();
    }

    /** 삭제 대기 모임에는 보내지 않는다 — 목록에서도 숨는다. */
    @Test
    void staysQuietForAPausedTeam() {
        teamStatus = TeamLifecycle.PENDING_DELETE;

        teamRequest(teamPending("회의"));

        assertThat(sent).isEmpty();
    }

    private void teamRequest(ScheduleProposal... members) {
        UUID groupId = members.length > 1 ? UUID.randomUUID() : null;
        List<ScheduleProposal> saved = java.util.Arrays.stream(members)
                .map(member -> {
                    ScheduleProposal grouped = proposal(
                                    ProposalType.CREATE,
                                    member.proposedSchedule().title(),
                                    groupId)
                            .forTeam(member.team());
                    return proposals.save(member.status() == ProposalStatus.ACCEPTED ? grouped.accepted() : grouped);
                })
                .toList();
        InterpretationJob plain = job(
                UUID.randomUUID(),
                "slack",
                InterpretationJobStatus.DONE,
                saved.getFirst().id());
        jobs.stored = new InterpretationJob(
                plain.id(),
                plain.userId(),
                plain.inputSource(),
                plain.messages(),
                new RoomOrigin(CONNECTION_ID, "C123", UUID.randomUUID(), TEAM_ID),
                null,
                0,
                plain.status(),
                1,
                null,
                null,
                plain.interpretationId(),
                NOW,
                NOW,
                NOW,
                NOW,
                NOW,
                InterpretationPurpose.INTERPRET,
                null,
                false,
                false,
                null,
                null);
        subscriber.emit(new InterpretationEvent(
                InterpretationEventType.INTERPRETATION_COMPLETED,
                USER_ID,
                jobs.stored.id(),
                jobs.stored.interpretationId()));
    }

    private static ScheduleProposal teamPending(String title) {
        return proposal(ProposalType.CREATE, title, null).forTeam(ProposalTeam.of(TEAM_ID, "slack", "C123", "general"));
    }

    private TeamDirectory teamDirectory() {
        return new TeamDirectory() {
            @Override
            public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
                return Optional.empty();
            }

            @Override
            public Optional<TeamLifecycle> statusOf(UUID teamId) {
                return Optional.of(teamStatus);
            }

            @Override
            public Optional<Instant> endsAtOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public List<TeamMembership> membersOf(UUID teamId) {
                return List.of(
                        new TeamMembership(USER_ID, TeamMemberRole.OWNER, NOW),
                        new TeamMembership(MEMBER_ID, TeamMemberRole.MEMBER, NOW));
            }

            @Override
            public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
                return Map.of(TEAM_ID, new TeamCard(TEAM_ID, "Omnime 프로젝트팀", "#FF8A00"));
            }
        };
    }

    private static final class SlackOnly implements IntegrationProviderRepository {

        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return List.of();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return "slack".equals(key)
                    ? Optional.of(new IntegrationProvider(
                            "slack", IntegrationProviderKind.MESSENGER, "Slack", null, true, null, null, 1))
                    : Optional.empty();
        }
    }

    /**
     * 메신저를 물리면 빈손으로 끝나는 잡이 대다수다. 그것까지 보내면 사용자는 하루 종일 "일정을 찾지
     * 못했어요"를 받는다.
     */
    @Test
    void staysQuietWhenAConnectedConversationWasJustChatter() {
        completed(job("slack", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(sent).isEmpty();
    }

    @Test
    void tellsTheUserTheirOwnRequestIsDone() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
    }

    /**
     * 달력에 물은 말만 한 요청은 제안 없이 DONE이다. 맞은 일정이 없을 수도 있으니 "일정을 찾았어요"라고 하지 않고 한 일을 그대로
     * 말한다. 찾은 요청은 지금 문구 그대로다.
     */
    @Test
    void saysItLookedWhenTheRequestOnlyAskedAboutTheCalendar() {
        views.save(JOB_ID, emptyViewAnswer());
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).singleElement().satisfies(push -> {
            assertThat(push.title()).isEqualTo("분석이 끝났어요");
            assertThat(push.body()).isEqualTo("물어보신 일정을 찾아봤어요.");
        });
    }

    /**
     * 대화에서 "그거 넣지 마"로 카드를 닫기만 한 턴은 제안도 보기의 답도 없는 DONE이다. 사용자가 대화 안에서 직접 한 일이라 알리지
     * 않는다 — 보기의 문구를 보내면 묻지도 않은 것을 찾아봤다고 말한다.
     */
    @Test
    void staysQuietWhenTheTurnOnlyDismissedACard() {
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).isEmpty();
    }

    /** 말로만 답한 턴 — 대화를 떠난 사람에게 답이 왔다고 알린다. 본문은 답의 첫 줄이다(2026-10-28 실기기: 알림이 없었다). */
    @Test
    void tellsTheAnswerWhenOmniOnlyAnsweredInWords() {
        answers.put(JOB_ID, "다음 주 화요일 저녁이 비어 있어요.\n수요일은 회의가 있어요.");
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("Omni가 답했어요", "다음 주 화요일 저녁이 비어 있어요."));
    }

    @Test
    void cutsALongAnswerAtSixtyCharacters() {
        answers.put(JOB_ID, "가".repeat(80));
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .isEqualTo("가".repeat(60) + "…"));
    }

    @Test
    void asksToReadTheAnswerWhenItsFirstLineIsBlank() {
        assertThat(InterpretationResultPushNotifier.firstLineOf("   \n  ")).isEqualTo("답을 확인해 주세요.");
        assertThat(InterpretationResultPushNotifier.firstLineOf("😀".repeat(61)))
                .isEqualTo("😀".repeat(60) + "…");
    }

    /** 확인 카드만 남긴 턴은 할 일이 있다 — 말 답이 함께 있어도 카드를 말한다. 여럿이면 개수. */
    @Test
    void tellsThereIsSomethingToConfirmWhenOmniLeftConfirmCards() {
        answers.put(JOB_ID, "모임을 만들까요?");
        actions.save(card(JOB_ID, PendingAction.Status.PENDING));
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("Omni가 답했어요", "확인할 일이 있어요. 눌러서 확인해 주세요."));
    }

    @Test
    void countsTheConfirmCardsWhenThereAreSeveral() {
        actions.save(card(JOB_ID, PendingAction.Status.PENDING));
        actions.save(card(JOB_ID, PendingAction.Status.PENDING));
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).extracting(PushNotification::body).containsExactly("확인할 일이 2개 있어요. 눌러서 확인해 주세요.");
    }

    /** "그거 넣지 마"로 카드를 닫은 턴은 말 답이 있어도 조용하다 — 사용자가 대화 안에서 직접 한 일이다. 확인 카드를 닫은 것도 같다. */
    @Test
    void staysQuietWhenTheTurnOnlyClosedCardsEvenWithAnAnswer() {
        ScheduleProposal waiting = proposals.save(pending(ProposalType.CREATE, "미용실"));
        proposals.markDismissed(waiting.id(), USER_ID, JOB_ID);
        answers.put(JOB_ID, "‘미용실’을 넣지 않았어요.");
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).isEmpty();
    }

    @Test
    void staysQuietWhenTheTurnOnlyClosedAConfirmCard() {
        PendingAction earlier = card(UUID.randomUUID(), PendingAction.Status.PENDING);
        actions.save(earlier);
        actions.close(
                USER_ID,
                earlier.id(),
                PendingAction.Status.PENDING,
                new PendingAction.Closure(
                        PendingAction.Closure.Reason.DISMISSED, Optional.of(JOB_ID), Optional.empty()),
                NOW);
        answers.put(JOB_ID, "카드를 닫았어요.");
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).isEmpty();
    }

    /** 달력에 물은 말의 답은 지금 문구 그대로다 — 말 답이 함께 있어도. */
    @Test
    void keepsTheViewCopyWhenTheTurnAnsweredWithAList() {
        views.save(JOB_ID, emptyViewAnswer());
        answers.put(JOB_ID, "이번 주에 일정이 없어요.");
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("분석이 끝났어요", "물어보신 일정을 찾아봤어요."));
    }

    /** 제안을 낸 턴은 말 답이 있어도 제안의 문구 그대로다. */
    @Test
    void keepsTheProposalCopyWhenTheTurnProposedSomething() {
        answers.put(JOB_ID, "치과를 제안했어요.");
        requestWith(pending(ProposalType.CREATE, "치과"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 찾았어요", "확인하고 넣을 것을 골라 주세요."));
    }

    /** 말로 답한 턴도 잡이 단위다 — 같은 잡의 완료가 다시 와도 한 번만 간다. */
    @Test
    void sendsAnAnswerOnlyOnceForTheSameJob() {
        answers.put(JOB_ID, "비어 있어요.");
        jobs.stored = job("text", InterpretationJobStatus.DONE, null);

        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, null));
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, null));

        assertThat(sent).hasSize(1);
    }

    /** 메신저 방에서 온 잡은 말 답이 있어도 지금 그대로 알리지 않는다. */
    @Test
    void staysQuietForAMessengerJobEvenWithAnAnswer() {
        answers.put(JOB_ID, "일정 얘기가 아니에요.");
        completed(job("slack", InterpretationJobStatus.DONE, null));

        assertThat(sent).isEmpty();
    }

    private static PendingAction card(UUID requestId, PendingAction.Status status) {
        return new PendingAction(
                UUID.randomUUID(),
                USER_ID,
                UUID.randomUUID(),
                Optional.of(requestId),
                "create_team",
                JsonNodeFactory.instance.objectNode(),
                "모임 만들기",
                status,
                NOW,
                Optional.empty(),
                Optional.empty());
    }

    /** 전부 확인을 기다리면(수동 모드 포함) 사용자가 할 일이 있다 — 고르라고 말한다. */
    @Test
    void asksToPickWhenNothingWasAppliedAutomatically() {
        requestWith(pending(ProposalType.CREATE, "치과"), pending(ProposalType.CREATE, "회식"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 찾았어요", "확인하고 넣을 것을 골라 주세요."));
    }

    /** 자동으로 넣은 것은 넣었다고 말한다. 이름은 받침에 맞춰 을/를을 붙인다. */
    @Test
    void saysItAddedTheScheduleByName() {
        requestWith(applied(ProposalType.CREATE, "치과"));
        requestWith(applied(ProposalType.CREATE, "회식"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 넣었어요", "‘치과’를 캘린더에 넣었어요."), tuple("일정을 넣었어요", "‘회식’을 캘린더에 넣었어요."));
    }

    @Test
    void countsWhenSeveralWereAdded() {
        requestWith(
                applied(ProposalType.CREATE, "치과"),
                applied(ProposalType.CREATE, "회식"),
                applied(ProposalType.CREATE, "독서"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 넣었어요", "일정 3개를 캘린더에 넣었어요."));
    }

    /** 일부만 넣었으면 넣은 것과 남은 것을 함께 말한다. */
    @Test
    void tellsHowManyAreLeftToConfirm() {
        requestWith(
                applied(ProposalType.CREATE, "치과"),
                applied(ProposalType.CREATE, "회식"),
                pending(ProposalType.CREATE, "독서"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 넣었어요", "2개를 넣었고, 1개는 확인이 필요해요."));
    }

    @Test
    void saysWhatItChangedOrRemoved() {
        requestWith(applied(ProposalType.UPDATE, "팀 회의"));
        requestWith(applied(ProposalType.CANCEL, "워크샵"));
        requestWith(applied(ProposalType.ADD_STEPS, "독서"), applied(ProposalType.UPDATE, "팀 회의"));
        requestWith(applied(ProposalType.CANCEL, "워크샵"), pending(ProposalType.CANCEL, "회식"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(
                        tuple("일정을 바꿨어요", "‘팀 회의’를 바꿨어요."),
                        tuple("일정을 지웠어요", "‘워크샵’을 지웠어요."),
                        tuple("일정을 바꿨어요", "일정 2개를 바꿨어요."),
                        tuple("일정을 지웠어요", "1개를 지웠고, 1개는 확인이 필요해요."));
    }

    /** 넣고·바꾸고·지운 것이 섞이면 뭉뚱그려 반영했다고 말한다. */
    @Test
    void saysItAppliedAMix() {
        requestWith(
                applied(ProposalType.CREATE, "치과"),
                applied(ProposalType.UPDATE, "팀 회의"),
                applied(ProposalType.CANCEL, "워크샵"));
        requestWith(
                applied(ProposalType.CREATE, "치과"),
                applied(ProposalType.UPDATE, "팀 회의"),
                pending(ProposalType.CREATE, "독서"));

        assertThat(sent)
                .extracting(PushNotification::title, PushNotification::body)
                .containsExactly(tuple("일정을 반영했어요", "3개를 반영했어요."), tuple("일정을 반영했어요", "2개를 반영했고, 1개는 확인이 필요해요."));
    }

    /** 요청 하나의 제안을 저장하고 그 잡이 끝났다고 흘린다. 첫 제안이 잡이 가리키는 결과이고 나머지는 같은 묶음이다. */
    private void requestWith(ScheduleProposal... members) {
        requestFrom("text", members);
    }

    private void requestFrom(String inputSource, ScheduleProposal... members) {
        UUID groupId = members.length > 1 ? UUID.randomUUID() : null;
        List<ScheduleProposal> saved = java.util.Arrays.stream(members)
                .map(member -> proposals.save(inGroup(member, groupId)))
                .toList();
        jobs.stored = job(
                UUID.randomUUID(),
                inputSource,
                InterpretationJobStatus.DONE,
                saved.getFirst().id());
        subscriber.emit(new InterpretationEvent(
                InterpretationEventType.INTERPRETATION_COMPLETED,
                USER_ID,
                jobs.stored.id(),
                jobs.stored.interpretationId()));
    }

    private static ScheduleProposal inGroup(ScheduleProposal proposal, UUID groupId) {
        ScheduleProposal grouped =
                proposal(proposal.type(), proposal.proposedSchedule().title(), groupId);
        return proposal.status() == ProposalStatus.ACCEPTED ? grouped.accepted() : grouped;
    }

    private static ScheduleProposal applied(ProposalType type, String title) {
        return proposal(type, title, null).accepted();
    }

    private static ScheduleProposal pending(ProposalType type, String title) {
        return proposal(type, title, null);
    }

    private static ScheduleProposal proposal(ProposalType type, String title, UUID groupId) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-11T15:00:00+09:00");
        return ScheduleProposal.pending(
                USER_ID,
                groupId,
                type,
                type == ProposalType.CREATE ? List.of() : List.of(UUID.randomUUID()),
                List.of(),
                null,
                0.95,
                false,
                title,
                List.of(),
                new ScheduleDraft(
                        title,
                        start,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        DraftCategoryKind.PLAIN,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown(),
                type == ProposalType.ADD_STEPS ? List.of("한 장 읽기") : List.of(),
                null,
                null,
                0);
    }

    /** 기다리는 사람이 있는 요청은 빈손도 결과다. 아무 말이 없으면 아직 도는 줄로 읽힌다. */
    @Test
    void tellsTheUserTheirOwnRequestFoundNothing() {
        completed(job("share", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .contains("찾지 못했어요"));
    }

    /** 말로 한 요청도 사용자가 보낸 요청이다. 연동 잡담으로 분류되면 빈손일 때 아무 말이 없다. */
    @Test
    void treatsAVoiceRequestAsTheUsersOwnRequest() {
        completed(job("voice", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .contains("찾지 못했어요"));
    }

    /** 실패는 "일정이 없었다"와 다른 말이다. 다시 해 볼 수 있다는 것을 알려야 한다. */
    @Test
    void separatesAFailureFromAnEmptyResult() {
        completed(job("image", InterpretationJobStatus.FAILED, null));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.title())
                .isEqualTo("분석을 마치지 못했어요"));
    }

    /**
     * 제안마다 나가는 사건은 화면을 갱신하라는 신호이지 사람을 부르는 소식이 아니다. 여기에 반응하면
     * 사진 한 장에서 일정 셋을 찾은 날 알림이 세 번 울린다.
     */
    @Test
    void ignoresTheEventThatFiresOncePerProposal() {
        jobs.stored = job("slack", InterpretationJobStatus.DONE, PROPOSAL_ID);

        subscriber.emit(event(InterpretationEventType.PROPOSAL_CREATED, PROPOSAL_ID));

        assertThat(sent).isEmpty();
    }

    /** 잡이 단위다. 같은 잡의 사건이 다시 와도 사용자에게는 한 번만 간다. */
    @Test
    void sendsOnlyOnceForTheSameJob() {
        jobs.stored = job("text", InterpretationJobStatus.DONE, PROPOSAL_ID);

        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));

        assertThat(sent).hasSize(1);
    }

    /** 앱이 눌렀을 때 어디로 갈지는 SSE가 싣는 것과 같은 이름으로 온다. */
    @Test
    void carriesTheSameNamesTheStreamCarries() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent.getFirst().data())
                .containsEntry("type", "interpretation.completed")
                .containsEntry("jobId", JOB_ID.toString())
                .containsEntry("interpretationId", PROPOSAL_ID.toString());
    }

    /**
     * 알림 한 통을 놓치는 것과 알림이 통째로 멈추는 것은 크기가 다르다. 여기서 예외가 올라가면 구독이
     * 세워져 그다음 사건이 전부 조용해진다.
     */
    @Test
    void keepsListeningWhenTheJobCannotBeRead() {
        jobs.unavailable = true;
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));

        jobs.unavailable = false;
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent).hasSize(1);
    }

    private static CalendarViewAnswer emptyViewAnswer() {
        return new CalendarViewAnswer(
                new ViewConditions(LocalDate.of(2026, 10, 6), LocalDate.of(2026, 10, 7), null, null, null, false),
                0,
                List.of());
    }

    private void completed(InterpretationJob job) {
        jobs.stored = job;
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, job.interpretationId()));
    }

    private static InterpretationEvent event(InterpretationEventType type, UUID interpretationId) {
        return new InterpretationEvent(type, USER_ID, JOB_ID, interpretationId);
    }

    private SendPushNotification sender() {
        PushRecipientPolicy recordingPolicy = (userId, category) -> {
            recipients.add(userId);
            return asked.add(category);
        };
        PushGateway gateway = (userId, notification) -> {
            sent.add(notification);
            return PushDelivery.NONE;
        };
        return new SendPushNotification(
                new InMemoryActiveUsers().with(USER_ID).with(MEMBER_ID),
                recordingPolicy,
                new InMemoryLedger(),
                gateway,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static InterpretationJob job(String inputSource, InterpretationJobStatus status, UUID interpretationId) {
        return job(inputSource, status, interpretationId, InterpretationPurpose.INTERPRET);
    }

    private static InterpretationJob job(
            String inputSource, InterpretationJobStatus status, UUID interpretationId, InterpretationPurpose purpose) {
        return job(JOB_ID, inputSource, status, interpretationId, purpose);
    }

    private static InterpretationJob job(
            UUID id, String inputSource, InterpretationJobStatus status, UUID interpretationId) {
        return job(id, inputSource, status, interpretationId, InterpretationPurpose.INTERPRET);
    }

    private static InterpretationJob job(
            UUID id,
            String inputSource,
            InterpretationJobStatus status,
            UUID interpretationId,
            InterpretationPurpose purpose) {
        return new InterpretationJob(
                id,
                USER_ID,
                inputSource,
                List.of(InterpretationMessage.ofText("내일 3시에 회의", NOW)),
                null,
                null,
                0,
                status,
                1,
                null,
                null,
                interpretationId,
                NOW,
                NOW,
                NOW,
                NOW,
                NOW,
                purpose,
                null,
                false,
                false,
                null,
                null);
    }

    /** 일정 분석도 한 일을 그대로 말한다 — 부탁한 것은 "이 일정을 봐 달라"다. */
    @Test
    void saysItAnalyzedTheScheduleWhenThatIsWhatTheJobDid() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID, InterpretationPurpose.ANALYZE));

        assertThat(sent).singleElement().satisfies(push -> {
            assertThat(push.title()).isEqualTo("분석이 끝났어요");
            assertThat(push.body()).doesNotContain("일정을 찾았");
        });
    }

    @Test
    void tellsTheUserWhenTheAnalysisHadNothingToSuggest() {
        completed(job("text", InterpretationJobStatus.NO_SCHEDULE, null, InterpretationPurpose.ANALYZE));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .isEqualTo("이 일정에서 제안할 것을 찾지 못했어요."));
    }

    /** 구독한 리스너를 붙잡아 두고 시험이 직접 사건을 흘려 넣는다. 구독 배선까지 함께 지나간다. */
    private static final class StubSubscriber implements InterpretationEventSubscriber {

        private Consumer<InterpretationEvent> listener;

        @Override
        public void subscribe(Consumer<InterpretationEvent> listener) {
            this.listener = listener;
        }

        private void emit(InterpretationEvent event) {
            listener.accept(event);
        }
    }

    private static final class InMemoryLedger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey notificationKey, Instant now) {
            return claimed.add(userId + "|" + notificationKey.value());
        }

        @Override
        public void release(UUID userId, NotificationKey notificationKey) {
            claimed.remove(userId + "|" + notificationKey.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {}
    }

    /**
     * 이 시험이 쓰는 것은 {@code findById} 하나다. 나머지가 불리면 그것 자체가 잘못이므로 조용히
     * 기본값을 돌려주는 대신 곧바로 터뜨린다.
     */
    private static final class StubJobs implements InterpretationJobRepository {

        private InterpretationJob stored;
        private boolean unavailable;

        @Override
        public Optional<InterpretationJob> findById(UUID id) {
            if (unavailable) {
                throw new IllegalStateException("Job store is unavailable");
            }
            return Optional.ofNullable(stored).filter(job -> job.id().equals(id));
        }

        @Override
        public InterpretationJob save(InterpretationJob job) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveReceivedIfWithinBudget(
                InterpretationJob job, Instant startsAt, Instant resetsAt, AiCostBudget budget) {
            throw unexpected();
        }

        @Override
        public long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt) {
            throw unexpected();
        }

        @Override
        public void lockQuota(UUID userId) {
            throw unexpected();
        }

        @Override
        public <T> T withQuotaLock(UUID userId, java.util.function.Supplier<T> work) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findWaiting(UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean hasConversationInFlight(UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean promote(UUID id, Instant queuedAt) {
            throw unexpected();
        }

        @Override
        public List<UUID> findUserIdsWithIdleWaiting(int limit) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByClientMessageId(UUID userId, UUID clientMessageId) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit) {
            throw unexpected();
        }

        @Override
        public long countHeld(UUID userId) {
            throw unexpected();
        }

        @Override
        public List<UUID> findUserIdsWithHeldJobs(int limit) {
            throw unexpected();
        }

        @Override
        public void deleteById(UUID id) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean claim(UUID id, Instant startedAt) {
            throw unexpected();
        }

        @Override
        public boolean release(UUID id, String lastError) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveIfWithinQuota(
                InterpretationJob job, int limit, Instant startsAt, Instant resetsAt) {
            throw unexpected();
        }

        @Override
        public boolean finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public boolean finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public boolean finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findTeamRoomPage(
                java.util.Collection<UUID> teamIds,
                java.util.Collection<UUID> hiddenOwners,
                Instant since,
                UUID afterId,
                int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<InterpretationJob> findConversationPage(UUID userId, Instant since, UUID afterId, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findHistoryPage(
                UUID userId,
                Collection<String> directSources,
                InterpretationJobStatus statusForOthers,
                UUID afterId,
                int limit) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(
                UUID userId, Collection<UUID> interpretationIds) {
            throw unexpected();
        }

        @Override
        public Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds) {
            throw unexpected();
        }

        @Override
        public boolean recordContinueAfter(UUID id, Instant continueAfter) {
            throw unexpected();
        }

        @Override
        public boolean hasContinuation(UUID requestId) {
            throw unexpected();
        }

        @Override
        public Set<UUID> findContinued(UUID userId, Collection<UUID> jobIds) {
            throw unexpected();
        }

        @Override
        public List<UUID> findStalePending(Instant createdBefore, int limit) {
            throw unexpected();
        }

        @Override
        public List<UUID> findStaleRunning(Instant startedBefore, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> failExhausted(int maxAttempts, Instant finishedAt, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> failExpired(Instant queuedBefore, Instant finishedAt, int limit) {
            throw unexpected();
        }

        private static UnsupportedOperationException unexpected() {
            return new UnsupportedOperationException("Push notifier must only read the finished job");
        }
    }
}
