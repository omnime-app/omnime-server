package com.jaeychoi.omnime.domain.roster.check;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;

/**
 * 신청을 보는 규칙 — "안 돼요"는 반드시(그날 칸은 경고, 칸 후보는 넣을 수 없음·물어볼 수 있음), 휴무 희망·원해요는 되도록(경고 없음, 칸
 * 후보의 까닭, 합계의 신청 반영), 사전 점검의 날마다 부족. 근무표는 2026-12-07(월)~13(일), 카페 근무 규칙이다.
 */
class RosterRulesRequestsTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 7);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate SUN = MON.plusDays(6);
    private static final Instant SENT = Instant.parse("2026-11-20T03:00:00Z");

    private static final UUID MINJI = UUID.randomUUID();
    private static final UUID JIHOON = UUID.randomUUID();
    private static final UUID HAEUN = UUID.randomUUID();
    private static final UUID SEOYEON = UUID.randomUUID();

    private static final List<RosterMember> MEMBERS =
            List.of(member(MINJI, BARISTA), member(JIHOON, BARISTA), member(HAEUN, BARISTA), member(SEOYEON, CASHIER));

    @Test
    void aCellOnAnUnavailableDayIsAWarningButAnOffWishIsNot() {
        SubmittedRequests requests = requests(
                request(MINJI, new RequestDay(WED, RequestKind.UNAVAILABLE, null)),
                request(JIHOON, new RequestDay(WED, RequestKind.OFF_WISH, null)));
        List<RosterAssignment> cells = List.of(
                RosterAssignment.manual(MINJI, WED, OPEN, BARISTA).withForced(true),
                RosterAssignment.manual(JIHOON, WED, CLOSE, BARISTA));

        RosterCheck check = rules(cells, requests).check();

        assertThat(check.violations())
                .filteredOn(violation -> violation.kind() == ViolationKind.UNAVAILABLE)
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.userIds()).containsExactly(MINJI);
                    assertThat(violation.dates()).containsExactly(WED);
                    assertThat(violation.waived()).isFalse();
                });
        assertThat(check.violations()).noneMatch(violation -> violation.kind() == ViolationKind.OFF_WISH);
    }

    @Test
    void anUnavailableMemberCannotBeAddedButCanBeAsked() {
        SubmittedRequests requests = requests(request(MINJI, new RequestDay(WED, RequestKind.UNAVAILABLE, null)));

        CellCandidates found = rules(List.of(), requests).candidates(WED, OPEN, BARISTA);

        assertThat(found.candidates())
                .filteredOn(candidate -> candidate.userId().equals(MINJI))
                .singleElement()
                .satisfies(candidate -> {
                    assertThat(candidate.kind()).isEqualTo(CandidateKind.CANNOT);
                    assertThat(candidate.reason()).isEqualTo(ViolationKind.UNAVAILABLE);
                    assertThat(candidate.askable()).isTrue();
                });
        assertThat(found.candidates())
                .filteredOn(candidate -> candidate.userId().equals(SEOYEON))
                .singleElement()
                .satisfies(candidate -> {
                    assertThat(candidate.kind()).isEqualTo(CandidateKind.CANNOT);
                    assertThat(candidate.reason()).isEqualTo(ViolationKind.POSITION_NOT_ALLOWED);
                    assertThat(candidate.askable()).isFalse();
                });
    }

    @Test
    void anOffWishMemberCanOnlyBeAddedByIgnoringConditions() {
        SubmittedRequests requests = requests(request(JIHOON, new RequestDay(WED, RequestKind.OFF_WISH, null)));

        CellCandidates found = rules(List.of(), requests).candidates(WED, OPEN, BARISTA);

        assertThat(found.candidates())
                .filteredOn(candidate -> candidate.userId().equals(JIHOON))
                .singleElement()
                .satisfies(candidate -> {
                    assertThat(candidate.kind()).isEqualTo(CandidateKind.IGNORE_CONDITIONS);
                    assertThat(candidate.breaks()).containsExactly(ViolationKind.OFF_WISH);
                    assertThat(candidate.askable()).isFalse();
                });
        assertThat(found.candidates())
                .filteredOn(candidate -> candidate.userId().equals(HAEUN))
                .singleElement()
                .satisfies(candidate -> assertThat(candidate.kind()).isEqualTo(CandidateKind.CAN_ADD));
    }

    @Test
    void talliesCountMetRequestsAndExplainTheUnmetOnes() {
        SubmittedRequests requests = requests(
                request(
                        MINJI,
                        new RequestDay(MON, RequestKind.OFF_WISH, null),
                        new RequestDay(WED, RequestKind.OFF_WISH, null),
                        new RequestDay(MON.plusDays(4), RequestKind.SHIFT_WISH, OPEN),
                        new RequestDay(MON.plusDays(5), RequestKind.SHIFT_WISH, CLOSE),
                        new RequestDay(SUN, RequestKind.UNAVAILABLE, null)),
                request(JIHOON, new RequestDay(WED, RequestKind.OFF_WISH, null)),
                request(HAEUN, new RequestDay(WED, RequestKind.OFF_WISH, null)));
        List<RosterAssignment> cells = List.of(
                RosterAssignment.manual(MINJI, WED, OPEN, BARISTA),
                RosterAssignment.manual(MINJI, MON.plusDays(4), OPEN, BARISTA),
                RosterAssignment.manual(MINJI, MON.plusDays(5), OPEN, BARISTA));

        MemberTally tally = rules(cells, requests).tallyOf(MINJI);

        assertThat(tally.requestsTotal()).as("안 돼요는 신청 반영에 세지 않는다").isEqualTo(4);
        assertThat(tally.requestsMet()).isEqualTo(2);
        assertThat(tally.unmet()).hasSize(2);
        assertThat(tally.unmet().get(0)).satisfies(unmet -> {
            assertThat(unmet.date()).isEqualTo(WED);
            assertThat(unmet.kind()).isEqualTo(RequestKind.OFF_WISH);
            assertThat(unmet.shiftId()).isEqualTo(OPEN);
            assertThat(unmet.positionId()).isEqualTo(BARISTA);
            assertThat(unmet.sameRequests()).as("그날 휴무 희망 셋").isEqualTo(3);
            assertThat(unmet.required()).isEqualTo(1);
        });
        assertThat(tally.unmet().get(1)).satisfies(unmet -> {
            assertThat(unmet.kind()).isEqualTo(RequestKind.SHIFT_WISH);
            assertThat(unmet.shiftId()).isEqualTo(CLOSE);
            assertThat(unmet.sameRequests()).isEqualTo(1);
            assertThat(unmet.required()).as("토요일 마감 바리스타 2 + 캐셔 1").isEqualTo(3);
        });
        assertThat(rules(cells, requests).check().tallies())
                .filteredOn(found -> found.userId().equals(JIHOON))
                .singleElement()
                .satisfies(found -> {
                    assertThat(found.requestsTotal()).isEqualTo(1);
                    assertThat(found.requestsMet()).isEqualTo(1);
                    assertThat(found.unmet()).isEmpty();
                });
    }

    @Test
    void precheckListsDaysWhereUnavailableLeavesTooFewPeople() {
        SubmittedRequests requests = requests(
                request(MINJI, new RequestDay(SUN, RequestKind.UNAVAILABLE, null)),
                request(JIHOON, new RequestDay(SUN, RequestKind.UNAVAILABLE, null)),
                request(SEOYEON, new RequestDay(WED, RequestKind.UNAVAILABLE, null)));

        RosterPrecheck precheck = rules(List.of(), requests).precheck();

        assertThat(precheck.days())
                .filteredOn(day -> day.date().equals(SUN) && day.shiftId().equals(OPEN))
                .filteredOn(day -> BARISTA.equals(day.positionId()))
                .singleElement()
                .satisfies(day -> {
                    assertThat(day.needed()).isEqualTo(2);
                    assertThat(day.available()).isEqualTo(1);
                });
        assertThat(precheck.days())
                .filteredOn(day -> day.date().equals(WED))
                .extracting(RosterPrecheck.DayShortage::positionId)
                .containsOnly(CASHIER);
        assertThat(precheck.days()).noneMatch(day -> day.date().equals(MON));
    }

    private static RosterRules rules(List<RosterAssignment> cells, SubmittedRequests requests) {
        return new RosterRules(new RosterSheet(
                MON,
                SUN,
                RosterFixtures.cafe(List.of(), List.of()),
                MEMBERS,
                List.of(),
                cells,
                Set.of(),
                PublishedNeighbours.NONE,
                requests));
    }

    private static SubmittedRequests requests(MemberRequest... requests) {
        return SubmittedRequests.of(List.of(requests));
    }

    private static MemberRequest request(UUID userId, RequestDay... days) {
        return new MemberRequest(userId, List.of(days), null, null, SENT);
    }

    private static RosterMember member(UUID userId, String position) {
        return new RosterMember(userId, List.of(position), null, MemberJoin.START);
    }
}
