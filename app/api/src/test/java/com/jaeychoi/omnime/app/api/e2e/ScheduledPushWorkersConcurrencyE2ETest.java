package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;
import com.jaeychoi.omnime.domain.schedule.overtime.AskShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;

/**
 * 알림을 보내는 정기 작업 넷(시간 투표·근무표 신청 받기와 근무 바꾸기 마감·연장 근무 묻기·모임 수명)에는 회차 잠금이 없다. 여러 대가 같은 회차를
 * <b>한꺼번에</b> 돌아도 알림은 대상마다 한 번이고 빠지는 대상도 없는지를, 실제 스프링 빈(트랜잭션 프록시·커밋 뒤 발송)·실제 Postgres(행
 * 잠금·발송 원장)·기록용 게이트웨이로 본다.
 *
 * <p>"여러 대"는 같은 컨텍스트의 스레드 {@value #INSTANCES}개다. 서버 여러 대와 같은 점은 저마다 자기 커넥션·트랜잭션으로 같은 행을 두고
 * 겨룬다는 것이고, 막는 장치(행 잠금·조건부 쓰기·발송 원장)가 모두 데이터베이스에 있어 프로세스가 갈리는지는 결과를 바꾸지 않는다. 각 단계의 반환값
 * 합(바꾼 대상 수)이 대상 수와 같아야 한다 — 크면 두 번 한 것이고, 작으면 빠뜨린 것이다.
 */
class ScheduledPushWorkersConcurrencyE2ETest extends RosterE2ESupport {

    private static final int INSTANCES = 8;
    private static final Duration SETTLE = Duration.ofMillis(700);

    @Autowired
    private AdvanceTimePolls timePolls;

    @Autowired
    private AdvanceRosterRequests rosterRequests;

    @Autowired
    private ExpireRosterSwaps rosterSwaps;

    @Autowired
    private AskShiftOvertimes shiftOvertimes;

    @Autowired
    private AdvanceTeamLifecycle teamLifecycle;

    /** 마감(만든 사람에게 "응답이 마감됐어요", 답하지 않은 사람에게 불참)과 하루 뒤 "확정해 주세요"가 투표마다 한 번. */
    @Test
    void timePollDeadlineAndNudgeReachEachPersonOnce() throws Exception {
        UUID creator = person("만든이");
        UUID silent = person("안답함");
        UUID answered = person("답함");
        JsonNode team = team(creator, "디자인팀");
        joined(silent, team);
        joined(answered, team);
        List<String> polls = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            String pollId = poll(creator, idOf(team), "회식 " + index).get("id").asText();
            ResponseEntity<String> reply = answerPoll(answered, pollId, "19:00");
            assertThat(reply.getStatusCode()).as(reply.getBody()).isEqualTo(HttpStatus.OK);
            polls.add(pollId);
        }
        polls.forEach(poll -> jdbc.update(
                "UPDATE team_time_polls SET deadline_at = now() - interval '1 minute' WHERE id = ?::uuid", poll));
        pushes.clear();

        assertThat(together(() -> timePolls.closeDue(100))).as("마감한 투표 수").isEqualTo(polls.size());

        assertDeliveredExactly(Map.of(creator, polls.size(), silent, polls.size(), answered, 0));

        polls.forEach(poll -> jdbc.update(
                "UPDATE team_time_polls SET closed_at = now() - interval '25 hours' WHERE id = ?::uuid", poll));
        pushes.clear();

        assertThat(together(() -> timePolls.nudgeDue(100)))
                .as("확정해 주세요를 알린 투표 수")
                .isEqualTo(polls.size());

        assertDeliveredExactly(Map.of(creator, polls.size(), silent, 0, answered, 0));
    }

    /** 마감 하루 전("내일 마감돼요")은 보내지 않은 근무할 멤버에게 한 번, 마감 닫기는 근무표마다 한 번(계산 한 번). */
    @Test
    void rosterDueNoticeAndCloseHappenOncePerRoster() throws Exception {
        Cast cast = cast();
        String roster = requestsRoster(cast);
        ResponseEntity<String> opened = post("/v1/rosters/" + roster + "/open-requests", as(cast.a()), "{}");
        assertThat(opened.getStatusCode()).as(opened.getBody()).isEqualTo(HttpStatus.OK);
        jdbc.update(
                "UPDATE rosters SET request_deadline = ? WHERE id = ?::uuid",
                Timestamp.from(Instant.now().plus(Duration.ofHours(2))),
                roster);
        pushes.clear();

        assertThat(together(() -> rosterRequests.notifyDue(100))).as("알린 근무표 수").isOne();

        assertDeliveredExactly(Map.of(cast.a(), 0, cast.b(), 1, cast.g(), 1));

        jdbc.update(
                "UPDATE rosters SET request_deadline = ? WHERE id = ?::uuid",
                Timestamp.from(Instant.now().minusSeconds(1)),
                roster);

        assertThat(together(() -> rosterRequests.closeDue(100))).as("닫은 근무표 수").isOne();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_solve_runs WHERE roster_id = ?::uuid", Integer.class, roster))
                .as("닫을 때 실리는 계산도 한 번")
                .isOne();
        assertThat(jdbc.queryForObject("SELECT status FROM rosters WHERE id = ?::uuid", String.class, roster))
                .isEqualTo("CHOOSING");
    }

    /** 마감이 지난 근무 바꾸기는 한 번 닫히고, 닫힘 알림은 요청한 사람과 받는 사람에게 한 번씩. */
    @Test
    void expiredRosterSwapClosesOnceAndTellsBothSidesOnce() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        String swap = give(cast.b(), roster, start, cast.e());
        jdbc.update("UPDATE roster_swaps SET deadline = now() - interval '1 minute' WHERE id = ?::uuid", swap);
        pushes.clear();

        assertThat(together(() -> rosterSwaps.expireDue(100))).as("닫은 요청 수").isOne();

        assertThat(jdbc.queryForObject("SELECT status FROM roster_swaps WHERE id = ?::uuid", String.class, swap))
                .isEqualTo("EXPIRED");
        assertDeliveredExactly(Map.of(cast.b(), 1, cast.e(), 1, cast.a(), 0));
    }

    /** 끝난 근무마다 "연장 근무를 했나요?"는 주인에게 한 번. */
    @Test
    void shiftOvertimeAskReachesEachShiftOwnerOnce() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        List<UUID> owners = List.of(cast.b(), cast.e(), cast.g());
        for (UUID owner : owners) {
            UUID schedule = jdbc.queryForObject(
                    """
                    SELECT s.id FROM schedules s JOIN schedule_shifts f ON f.schedule_id = s.id
                      JOIN shift_types st ON st.id = f.shift_type_id
                      JOIN rosters r ON r.id = st.roster_id
                     WHERE r.id = ?::uuid AND s.user_id = ? AND s.deleted_at IS NULL
                    """,
                    UUID.class,
                    roster,
                    owner);
            jdbc.update(
                    """
                    UPDATE schedules SET start_at = now() - interval '9 hours', end_at = now() - interval '1 minute',
                           updated_at = now() - interval '10 hours'
                     WHERE id = ?
                    """,
                    schedule);
        }
        pushes.clear();

        assertThat(together(() -> shiftOvertimes.askDue(100))).as("물은 근무 수").isEqualTo(owners.size());

        Map<UUID, Integer> expected = new HashMap<>();
        owners.forEach(owner -> expected.put(owner, 1));
        expected.put(cast.a(), 0);
        assertDeliveredExactly(expected);
    }

    /** 곧 끝남 알림은 모임마다 멤버에게 한 번, 끝나는 날의 가입 신청 거절 알림은 신청자에게 한 번. */
    @Test
    void teamEndingNoticeAndEndReachEachPersonOnce() throws Exception {
        UUID owner = person("모임장");
        UUID member = person("멤버");
        List<String> ending = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            JsonNode team = team(owner, "곧끝남" + index);
            joined(member, team);
            ending.add(idOf(team));
        }
        ending.forEach(team -> jdbc.update(
                "UPDATE teams SET ends_at = now() + interval '1 day', end_policy = 'ARCHIVE' WHERE id = ?::uuid",
                team));
        pushes.clear();

        assertThat(together(() -> teamLifecycle.noticeEnding(100)))
                .as("곧 끝남을 알린 모임 수")
                .isEqualTo(ending.size());

        assertDeliveredExactly(Map.of(owner, ending.size(), member, ending.size()));

        UUID applicant = person("신청자");
        JsonNode approval = team(owner, "승인제", "APPROVAL");
        ResponseEntity<String> applied = join(applicant, approval);
        assertThat(applied.getStatusCode()).as(applied.getBody()).isEqualTo(HttpStatus.OK);
        jdbc.update(
                "UPDATE teams SET ends_at = now() - interval '1 minute', end_policy = 'ARCHIVE' WHERE id = ?::uuid",
                idOf(approval));
        ending.forEach(team -> jdbc.update(
                "UPDATE teams SET ends_at = now() - interval '1 minute', end_policy = 'ARCHIVE' WHERE id = ?::uuid",
                team));
        pushes.clear();

        assertThat(together(() -> teamLifecycle.endDue(100))).as("끝낸 모임 수").isEqualTo(ending.size() + 1);

        assertDeliveredExactly(Map.of(applicant, 1));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM team_join_requests WHERE user_id = ? AND status = 'DECLINED'",
                        Integer.class,
                        applicant))
                .isOne();
    }

    /**
     * 같은 회차를 {@value #INSTANCES}대가 한꺼번에 출발한다 — 모두 준비된 뒤 한 번에 놓는다.
     *
     * @return 각 대가 돌려준 "이번에 바꾼 대상 수"의 합
     */
    private static int together(IntSupplier pass) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(INSTANCES);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> runs = new ArrayList<>();
            for (int index = 0; index < INSTANCES; index++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    return pass.getAsInt();
                }));
            }
            start.countDown();
            int total = 0;
            for (Future<Integer> run : runs) {
                total += run.get(60, TimeUnit.SECONDS);
            }
            return total;
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 사람마다 받은 알림이 정확히 그 수인지. 모자라면 다 올 때까지 기다리고, 다 온 뒤에도 잠시 더 지켜봐 늦게 오는 겹침까지 잡는다.
     */
    private void assertDeliveredExactly(Map<UUID, Integer> expected) {
        awaitUntil(Duration.ofSeconds(10), () -> expected.entrySet().stream()
                .allMatch(entry -> pushes.deliveriesTo(entry.getKey()).size() >= entry.getValue()));
        awaitStaysFalse(SETTLE, () -> expected.entrySet().stream()
                .anyMatch(entry -> pushes.deliveriesTo(entry.getKey()).size() > entry.getValue()));
        expected.forEach((user, count) -> assertThat(pushes.deliveriesTo(user))
                .as("%s가 받은 알림", nicknameOf(user))
                .hasSize(count));
    }
}
