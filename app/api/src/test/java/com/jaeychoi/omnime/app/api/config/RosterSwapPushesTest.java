package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 근무 바꾸기 알림 — 화면 기획 5절·2-2절 문구 그대로, 받는 사람(W5 포함), {@code data}, 열쇠({@code team:roster-swap:{swapId}:{event}:{user}}).
 * 같은 알림은 한 번이고, 한 일을 한 사람·모임을 떠난 사람에게는 가지 않는다. 멤버에게 가는 문구는 그 요청의 상대 이름만 싣는다.
 *
 * <p>12월 근무표(서울). 민지 12일 오픈, 서연 12일 마감. 지훈·준호·도윤은 그날 쉰다.
 */
class RosterSwapPushesTest {

    private static final UUID ROSTER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-0000000000dd");
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID MINJI = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID SEOYEON = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID JIHOON = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID JUNHO = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final UUID DOYUN = UUID.fromString("00000000-0000-0000-0000-000000000006");
    private static final LocalDate DEC_12 = LocalDate.of(2026, 12, 12);
    private static final LocalDate DEC_14 = LocalDate.of(2026, 12, 14);
    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-10T22:00:00Z");
    private static final Roster ROSTER_ROW = new Roster(
            ROSTER,
            TEAM,
            "12월 근무표",
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 31),
            RosterMode.DIRECT,
            RosterStatus.PUBLISHED,
            null,
            RosterFixtures.cafe(),
            null,
            1,
            OWNER,
            Instant.EPOCH,
            Instant.EPOCH,
            ZoneId.of("Asia/Seoul"),
            RosterDetails.none(),
            null,
            0);

    /** 보낸 것 — "받는 사람|열쇠|본문". */
    private final List<Sent> sent = new ArrayList<>();

    private final Set<String> claimed = new HashSet<>();
    private final Set<UUID> teamMembers = new HashSet<>(Set.of(OWNER, MINJI, SEOYEON, JIHOON, JUNHO, DOYUN));
    private final Set<UUID> blockedWithMinji = new HashSet<>();
    private final InMemoryScheduleMembers names = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private RosterSwapPushes pushes;

    private record Sent(UUID to, String key, String title, String body, Map<String, String> data) {}

    @BeforeEach
    void wire() {
        names.nicknames.putAll(
                Map.of(OWNER, "모임장", MINJI, "민지", SEOYEON, "서연", JIHOON, "지훈", JUNHO, "준호", DOYUN, "도윤"));
        PushDeliveryLedger ledger = new PushDeliveryLedger() {
            @Override
            public boolean claim(UUID userId, NotificationKey key, Instant now) {
                return claimed.add(userId + "|" + key.value());
            }

            @Override
            public void release(UUID userId, NotificationKey key) {
                claimed.remove(userId + "|" + key.value());
            }

            @Override
            public void forgetSentBefore(Instant threshold) {}
        };
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        List.of(OWNER, MINJI, SEOYEON, JIHOON, JUNHO, DOYUN).forEach(active::with);
        List<NotificationKey> keys = new ArrayList<>();
        SendPushNotification push = new SendPushNotification(
                active,
                (userId, category) -> true,
                new PushDeliveryLedger() {
                    @Override
                    public boolean claim(UUID userId, NotificationKey key, Instant now) {
                        keys.add(key);
                        return ledger.claim(userId, key, now);
                    }

                    @Override
                    public void release(UUID userId, NotificationKey key) {
                        ledger.release(userId, key);
                    }

                    @Override
                    public void forgetSentBefore(Instant threshold) {}
                },
                (userId, notification) -> {
                    sent.add(new Sent(
                            userId,
                            keys.getLast().value(),
                            notification.title(),
                            notification.body(),
                            notification.data()));
                    return new PushDelivery(1, 1);
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
        // 바꿈의 칸은 근무 멤버 번호로 든다 — 받는 사람의 칸을 찾으려면 게시된 근무표의 멤버 줄이 있어야 한다(옮긴 지금 줄처럼 번호가 같다).
        InMemoryRosters rosters = new InMemoryRosters();
        rosters.insert(
                ROSTER_ROW,
                java.util.stream.Stream.of(MINJI, SEOYEON, JIHOON, JUNHO, DOYUN, OWNER)
                        .map(person -> new com.jaeychoi.omnime.domain.roster.RosterMember(
                                person,
                                person,
                                List.of(RosterFixtures.BARISTA),
                                null,
                                com.jaeychoi.omnime.domain.roster.MemberJoin.START))
                        .toList(),
                List.of());
        pushes = new RosterSwapPushes(
                push,
                directory(),
                names,
                rosters,
                userId -> userId.equals(MINJI)
                        ? Set.copyOf(blockedWithMinji)
                        : blockedWithMinji.contains(userId) ? Set.of(MINJI) : Set.of(),
                Runnable::run);
    }

    // ---- 요청 · 초대 ----

    @Test
    void theTargetIsAskedByNameAndInviteesAreAskedForTheShiftOnly() {
        RosterSwap swap = swap();
        RosterSwap give = give(JIHOON);
        RosterSwap call = openCall();

        pushes.requested(ROSTER_ROW, swap);
        pushes.requested(ROSTER_ROW, give);
        pushes.invited(ROSTER_ROW, call, List.of(JUNHO, DOYUN));

        assertThat(sent)
                .extracting(Sent::to, Sent::body)
                .containsExactly(
                        tuple(SEOYEON, "민지님이 근무를 바꾸자고 해요."),
                        tuple(JIHOON, "민지님이 근무를 맡아 달라고 해요."),
                        tuple(JUNHO, "12월 12일(토) 오픈을 맡아 줄 수 있나요?"),
                        tuple(DOYUN, "12월 12일(토) 오픈을 맡아 줄 수 있나요?"));
        Sent asked = sent.getFirst();
        assertThat(asked.title()).isEqualTo("카페팀");
        assertThat(asked.key()).isEqualTo("team:roster-swap:" + swap.id() + ":request:" + SEOYEON);
        assertThat(asked.data())
                .containsOnlyKeys("type", "swapId", "rosterId", "teamId", "event")
                .containsEntry("type", "roster_swap")
                .containsEntry("swapId", swap.id().toString())
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString())
                .containsEntry("event", "request");
        assertThat(sent.get(2).key()).isEqualTo("team:roster-swap:" + call.id() + ":invite:" + JUNHO);
        assertThat(sent.get(2).data()).containsEntry("event", "invite");
        assertThat(sent.get(2).body() + sent.get(2).data())
                .as("대신할 사람 찾기의 초대는 요청한 사람을 싣지 않는다")
                .doesNotContain("민지", MINJI.toString());
    }

    // ---- 수락 · 맡음 · 승인 대기 ----

    @Test
    void acceptingTellsTheRequesterAndTheOwnerByName() {
        RosterSwap swap = swap().accepted(SwapStatus.PENDING_APPROVAL, NOW);
        RosterSwap give = give(JIHOON).accepted(SwapStatus.PENDING_APPROVAL, NOW);

        pushes.awaitingApproval(ROSTER_ROW, swap);
        pushes.awaitingApproval(ROSTER_ROW, give);

        assertThat(sent)
                .extracting(Sent::to, Sent::body, sent -> sent.data().get("event"))
                .containsExactly(
                        tuple(MINJI, "서연님이 근무 바꾸기를 수락했어요.", "accepted"),
                        tuple(OWNER, "민지·서연 근무 바꾸기 승인을 기다려요.", "approval"),
                        tuple(MINJI, "지훈님이 근무를 맡기로 했어요.", "accepted"),
                        tuple(OWNER, "민지·지훈 근무 바꾸기 승인을 기다려요.", "approval"));
        assertThat(sent.get(1).key()).isEqualTo("team:roster-swap:" + swap.id() + ":approval:" + OWNER);
    }

    /** 맡으면 늘 승인 대기나 반영이 따른다 — 요청한 사람에게는 그쪽 한 통만. */
    @Test
    void takingAnOpenCallSendsTheRequesterOneNoticeNotTwo() {
        RosterSwap taken = openCall().takenBy(JUNHO, NOW);

        pushes.taken(ROSTER_ROW, taken);
        assertThat(sent).isEmpty();

        pushes.awaitingApproval(ROSTER_ROW, taken.accepted(SwapStatus.PENDING_APPROVAL, NOW));

        assertThat(sent)
                .extracting(Sent::to, Sent::body, Sent::key)
                .containsExactly(
                        tuple(MINJI, "준호님이 맡기로 했어요.", "team:roster-swap:" + taken.id() + ":taken:" + MINJI),
                        tuple(
                                OWNER,
                                "민지·준호 근무 바꾸기 승인을 기다려요.",
                                "team:roster-swap:" + taken.id() + ":approval:" + OWNER));

        sent.clear();
        RosterSwap applied =
                openCall().takenBy(DOYUN, NOW).accepted(SwapStatus.APPLIED, NOW).applied(2, false, NOW);
        pushes.taken(ROSTER_ROW, applied);
        pushes.applied(ROSTER_ROW, applied);

        assertThat(sent)
                .as("바로 반영되면 맡은 사람(한 사람)은 빼고 요청한 사람에게 하나, 승인하지 않은 모임장에게 하나")
                .extracting(Sent::to, Sent::body)
                .containsExactly(
                        tuple(MINJI, "근무가 넘어갔어요. 12월 12일(토) 오픈 → 쉬는 날."), tuple(OWNER, "민지·도윤 근무 바꾸기가 반영됐어요."));
    }

    // ---- 반영 ----

    /** W5 — 두 사람과 모임장만. 승인한 모임장은 반영 알림을 받지 않고, 초안을 그대로 뒀으면(W1) 한 줄을 받는다. */
    @Test
    void applyingTellsTheTwoPeopleTheirOwnChangeAndTheOwnerOnlyWhatTheyDidNotDo() {
        RosterSwap approved = swap().accepted(SwapStatus.PENDING_APPROVAL, NOW)
                .decided(SwapStatus.APPLIED, OWNER, false, NOW)
                .applied(2, true, NOW);

        pushes.applied(ROSTER_ROW, approved);

        assertThat(sent)
                .extracting(Sent::to, Sent::body, sent -> sent.data().get("event"))
                .containsExactly(
                        tuple(MINJI, "근무가 바뀌었어요. 12월 12일(토) 오픈 → 마감.", "applied"),
                        tuple(SEOYEON, "근무가 바뀌었어요. 12월 12일(토) 마감 → 오픈.", "applied"),
                        tuple(OWNER, "근무 바꾸기가 반영됐는데 초안의 같은 칸은 그대로 뒀어요.", "draft-kept"));
        assertThat(sent.getLast().key()).isEqualTo("team:roster-swap:" + approved.id() + ":draft-kept:" + OWNER);

        sent.clear();
        RosterSwap withoutApproval =
                give(JIHOON).accepted(SwapStatus.APPLIED, NOW).applied(2, false, NOW);
        pushes.applied(ROSTER_ROW, withoutApproval);

        assertThat(sent)
                .as("승인 없이 수락하자마자 반영 — 수락한 지훈은 빼고")
                .extracting(Sent::to, Sent::body)
                .containsExactly(
                        tuple(MINJI, "근무가 넘어갔어요. 12월 12일(토) 오픈 → 쉬는 날."), tuple(OWNER, "민지·지훈 근무 바꾸기가 반영됐어요."));
    }

    /** 바뀐 날의 근무는 반영된 게시본에서 읽는다 — 그날 다른 근무도 함께, 다른 날끼리 맞교환이면 두 날. */
    @Test
    void theChangeLineReadsThePublishedDayAndSpansBothDaysOfACrossDaySwap() {
        RosterSwap acrossDays = RosterSwap.create(
                ROSTER,
                SwapKind.SWAP,
                MINJI,
                SEOYEON,
                null,
                DEADLINE,
                true,
                List.of(
                        cell(SwapCell.Side.FROM, MINJI, DEC_12, RosterFixtures.OPEN),
                        cell(SwapCell.Side.TO, SEOYEON, DEC_14, RosterFixtures.CLOSE)),
                NOW);
        List<RosterAssignment> after = List.of(
                RosterAssignment.manual(SEOYEON, DEC_12, RosterFixtures.OPEN, RosterFixtures.BARISTA),
                RosterAssignment.manual(MINJI, DEC_14, RosterFixtures.CLOSE, RosterFixtures.BARISTA),
                RosterAssignment.manual(MINJI, DEC_14, RosterFixtures.NIGHT, RosterFixtures.BARISTA));

        assertThat(RosterSwapPushes.changesOf(
                        ROSTER_ROW,
                        MINJI,
                        RosterSwap.changeOf(
                                MINJI,
                                SEOYEON,
                                acrossDays.fromCell(),
                                acrossDays.toCell().orElseThrow()),
                        after))
                .isEqualTo("12월 12일(토) 오픈 → 쉬는 날 · 12월 14일(월) 나이트 → 마감, 나이트");
        assertThat(RosterSwapPushes.changesOf(
                        ROSTER_ROW,
                        SEOYEON,
                        RosterSwap.changeOf(
                                MINJI,
                                SEOYEON,
                                acrossDays.fromCell(),
                                acrossDays.toCell().orElseThrow()),
                        after))
                .isEqualTo("12월 12일(토) 쉬는 날 → 오픈 · 12월 14일(월) 마감 → 쉬는 날");
    }

    // ---- 닫힘 ----

    @Test
    void closingTellsThePeopleItConcerns() {
        pushes.closed(ROSTER_ROW, swap().closed(SwapStatus.DECLINED, null, NOW), SEOYEON);
        pushes.closed(ROSTER_ROW, give(JIHOON).closed(SwapStatus.DECLINED, null, NOW), JIHOON);
        pushes.closed(
                ROSTER_ROW,
                swap().accepted(SwapStatus.PENDING_APPROVAL, NOW).decided(SwapStatus.REJECTED, OWNER, false, NOW),
                OWNER);
        pushes.closed(ROSTER_ROW, swap().closed(SwapStatus.CANCELLED, null, NOW), MINJI);
        pushes.closed(
                ROSTER_ROW,
                swap().accepted(SwapStatus.PENDING_APPROVAL, NOW).closed(SwapStatus.CANCELLED, null, NOW),
                SEOYEON);
        pushes.closed(ROSTER_ROW, openCall().closed(SwapStatus.CANCELLED, null, NOW), MINJI);

        assertThat(sent)
                .extracting(Sent::to, Sent::body, sent -> sent.data().get("event"))
                .containsExactly(
                        tuple(MINJI, "서연님이 근무를 바꾸기 어렵대요.", "declined"),
                        tuple(MINJI, "지훈님이 맡기 어렵대요.", "declined"),
                        tuple(MINJI, "모임장이 근무 바꾸기를 거절했어요. 근무는 그대로예요.", "rejected"),
                        tuple(SEOYEON, "모임장이 근무 바꾸기를 거절했어요. 근무는 그대로예요.", "rejected"),
                        tuple(SEOYEON, "민지님이 근무 바꾸기를 취소했어요.", "cancelled"),
                        tuple(MINJI, "서연님이 근무 바꾸기를 취소했어요.", "cancelled"));
    }

    @Test
    void expiryAndStaleUseThePlanCopyAndADeletedRosterSendsNothing() {
        RosterSwap expired = swap().closed(SwapStatus.EXPIRED, null, NOW);
        RosterSwap nobodyTook = openCall().closed(SwapStatus.EXPIRED, null, NOW);
        RosterSwap stale = swap().closed(SwapStatus.STALE, RosterSwap.ClosedReason.PAIR_BLOCKED, NOW);
        RosterSwap deleted = swap().closed(SwapStatus.STALE, RosterSwap.ClosedReason.ROSTER_DELETED, NOW);

        pushes.closed(ROSTER_ROW, expired, null);
        pushes.closed(ROSTER_ROW, nobodyTook, null);
        pushes.closed(ROSTER_ROW, stale, null);
        pushes.closed(ROSTER_ROW, deleted, null);
        pushes.allDeclined(ROSTER_ROW, openCall().closed(SwapStatus.DECLINED, null, NOW));

        assertThat(sent)
                .extracting(Sent::to, Sent::body, sent -> sent.data().get("event"))
                .containsExactly(
                        tuple(MINJI, "시간이 지나 근무 바꾸기가 닫혔어요.", "expired"),
                        tuple(SEOYEON, "시간이 지나 근무 바꾸기가 닫혔어요.", "expired"),
                        tuple(MINJI, "대신할 사람을 찾지 못했어요.", "expired"),
                        tuple(MINJI, "근무표가 바뀌어 근무 바꾸기가 닫혔어요.", "stale"),
                        tuple(SEOYEON, "근무표가 바뀌어 근무 바꾸기가 닫혔어요.", "stale"),
                        tuple(MINJI, "대신할 사람을 찾지 못했어요.", "declined"));
        assertThat(sent.getFirst().key()).isEqualTo("team:roster-swap:" + expired.id() + ":expired:" + MINJI);
        assertThat(sent).as("닫힌 까닭(차단)을 드러내지 않는다").noneMatch(found -> found.body()
                .contains("차단"));
    }

    // ---- 모임장에게 알리기 ----

    @Test
    void theOwnerIsAlertedByNameWithOrWithoutARequest() {
        RosterSwap call = openCall().closed(SwapStatus.DECLINED, null, NOW).ownerAlerted(NOW);

        pushes.ownerAlerted(ROSTER_ROW, call);
        pushes.shiftOwnerAlerted(ROSTER_ROW, MINJI, DEC_12, RosterFixtures.OPEN);

        assertThat(sent).extracting(Sent::to).containsOnly(OWNER);
        assertThat(sent.getFirst().body()).isEqualTo("민지님이 12월 12일(토) 오픈을 대신할 사람을 찾지 못했어요.");
        assertThat(sent.getFirst().key()).isEqualTo("team:roster-swap:" + call.id() + ":owner-alert:" + OWNER);
        assertThat(sent.getFirst().data()).containsEntry("type", "roster_swap").containsEntry("event", "owner-alert");
        Sent noCandidates = sent.get(1);
        assertThat(noCandidates.body()).isEqualTo("민지님이 12월 12일(토) 오픈을 대신할 사람을 찾고 있어요.");
        assertThat(noCandidates.key())
                .isEqualTo("team:roster-swap-call:" + ROSTER + ":" + MINJI + ":2026-12-12:" + RosterFixtures.OPEN);
        assertThat(noCandidates.data())
                .containsOnlyKeys("type", "rosterId", "teamId", "userId", "date", "shiftId")
                .containsEntry("type", "roster_swap_no_candidates")
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString())
                .containsEntry("userId", MINJI.toString())
                .containsEntry("date", "2026-12-12")
                .containsEntry("shiftId", RosterFixtures.OPEN);
    }

    // ---- 한 번 · 떠난 사람 · 차단 ----

    /** 같은 소식을 두 번 불러도(다시 돈 작업·두 번 커밋) 한 사람에게 한 통 — 재전송 큐는 없고 열쇠가 막는다. */
    @Test
    void theSameNoticeIsDeliveredOnce() {
        RosterSwap expired = swap().closed(SwapStatus.EXPIRED, null, NOW);
        RosterSwap call = openCall();

        pushes.closed(ROSTER_ROW, expired, null);
        pushes.closed(ROSTER_ROW, expired, null);
        pushes.invited(ROSTER_ROW, call, List.of(JUNHO));
        pushes.invited(ROSTER_ROW, call, List.of(JUNHO));
        pushes.shiftOwnerAlerted(ROSTER_ROW, MINJI, DEC_12, RosterFixtures.OPEN);
        pushes.shiftOwnerAlerted(ROSTER_ROW, MINJI, DEC_12, RosterFixtures.OPEN);

        assertThat(sent).extracting(Sent::to).containsExactly(MINJI, SEOYEON, JUNHO, OWNER);
    }

    @Test
    void peopleWhoLeftTheTeamGetNothingAndABlockedCounterpartIsNotNamed() {
        teamMembers.remove(SEOYEON);
        pushes.closed(ROSTER_ROW, swap().closed(SwapStatus.STALE, RosterSwap.ClosedReason.MEMBER_LEFT, NOW), null);
        assertThat(sent).extracting(Sent::to).containsExactly(MINJI);

        sent.clear();
        teamMembers.add(SEOYEON);
        blockedWithMinji.add(SEOYEON);
        pushes.closed(ROSTER_ROW, swap().closed(SwapStatus.CANCELLED, null, NOW), MINJI);
        pushes.closed(ROSTER_ROW, swap().closed(SwapStatus.DECLINED, null, NOW), SEOYEON);

        assertThat(sent)
                .extracting(Sent::to, Sent::body)
                .containsExactly(tuple(SEOYEON, "근무 바꾸기가 닫혔어요."), tuple(MINJI, "근무 바꾸기가 닫혔어요."));
    }

    @Test
    void keysFollowTheContract() {
        UUID swapId = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
        assertThat(NotificationKey.rosterSwap(swapId, "applied", MINJI).value())
                .isEqualTo("team:roster-swap:" + swapId + ":applied:" + MINJI);
        assertThat(NotificationKey.rosterSwapCall(ROSTER, MINJI, DEC_12, "open").value())
                .isEqualTo("team:roster-swap-call:" + ROSTER + ":" + MINJI + ":2026-12-12:open");
        assertThat(RosterSwapPushes.Event.values())
                .extracting(RosterSwapPushes.Event::token)
                .containsExactly(
                        "request",
                        "invite",
                        "accepted",
                        "taken",
                        "approval",
                        "applied",
                        "draft-kept",
                        "declined",
                        "rejected",
                        "cancelled",
                        "expired",
                        "stale",
                        "owner-alert");
    }

    private RosterSwap swap() {
        return RosterSwap.create(
                ROSTER,
                SwapKind.SWAP,
                MINJI,
                SEOYEON,
                null,
                DEADLINE,
                true,
                List.of(
                        cell(SwapCell.Side.FROM, MINJI, DEC_12, RosterFixtures.OPEN),
                        cell(SwapCell.Side.TO, SEOYEON, DEC_12, RosterFixtures.CLOSE)),
                NOW);
    }

    private RosterSwap give(UUID to) {
        return RosterSwap.create(
                ROSTER,
                SwapKind.GIVE,
                MINJI,
                to,
                null,
                DEADLINE,
                true,
                List.of(cell(SwapCell.Side.FROM, MINJI, DEC_12, RosterFixtures.OPEN)),
                NOW);
    }

    private RosterSwap openCall() {
        return RosterSwap.create(
                ROSTER,
                SwapKind.OPEN_CALL,
                MINJI,
                null,
                null,
                DEADLINE,
                true,
                List.of(cell(SwapCell.Side.FROM, MINJI, DEC_12, RosterFixtures.OPEN)),
                NOW);
    }

    private static SwapCell cell(SwapCell.Side side, UUID userId, LocalDate date, String shiftId) {
        return new SwapCell(side, userId, date, shiftId, RosterFixtures.BARISTA);
    }

    private TeamDirectory directory() {
        return new TeamDirectory() {
            @Override
            public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
                return Optional.empty();
            }

            @Override
            public Optional<TeamLifecycle> statusOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public Optional<Instant> endsAtOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public List<TeamMembership> membersOf(UUID teamId) {
                return teamMembers.stream()
                        .sorted()
                        .map(userId -> new TeamMembership(
                                userId,
                                userId.equals(OWNER) ? TeamMemberRole.OWNER : TeamMemberRole.MEMBER,
                                Instant.EPOCH))
                        .toList();
            }

            @Override
            public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
                return Map.of(TEAM, new TeamCard(TEAM, "카페팀", "blue"));
            }
        };
    }
}
