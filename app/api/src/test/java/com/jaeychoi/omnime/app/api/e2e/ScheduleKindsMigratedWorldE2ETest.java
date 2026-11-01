package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.category.DeleteCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleChangedException;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
import com.jaeychoi.omnime.domain.schedule.step.SetScheduleStepDone;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-E로 옮긴 운영 모양 세계에서 일정의 성격·출처·바탕을 쓰는 길을 돌린다(L1의 "옮긴 뒤 쓰기"). 세계는 응답 대조와 같은 길로 만든다
 * ({@link ProdShapeWorld#loadAtBaselineThenMigrate}). 읽기는 실제 HTTP, 쓰기는 앱이 부르는 유스케이스·저장소를 그대로 부른다.
 *
 * <ul>
 *   <li>옮긴 출처가 옛 응답 값으로 읽힌다(MANUAL·AI·CALENDAR·IMPORTED, status는 늘 ACTIVE, 기념일)
 *   <li>마지막 수정·충돌 안내 이름 — 10-09 전 공유 일정은 백필 줄로, 기록 목록은 LAST_EDIT 한 줄
 *   <li>만들기(손으로·아이폰 짝·서버 가져옴·AI)·고치기·지우기·되살리기에서 출처 줄은 만들 때의 사실 그대로
 *   <li>기념일 줄은 성격이 기념일일 때만(ScheduleShape), 단계 체크는 시작 날을 따라간다
 *   <li>혼자 하는 챌린지의 완료, 함께하는 챌린지의 완료(셈)와 완료 알림
 *   <li>종류 지우기 — 외래 키는 막고, 지우기 코드가 지운 일정까지 비우며 곁 줄을 정리한다
 *   <li>지운 모임을 고른 제안은 받은함에서 빠진다(PR-D에서 넘어온 것), 계정 파기 뒤 소속 없는 시간대가 남지 않는다(PR-C에서 넘어온 것)
 * </ul>
 *
 * 걸음마다 점검 조회문이 0줄이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(RosterCellsMigratedWorldE2ETest.NoOutsideAi.class)
class ScheduleKindsMigratedWorldE2ETest {

    private static final BlankPostgres POSTGRES = new BlankPostgres();
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static final LocalDate TODAY = ProdShapeWorld.today();
    private static final UUID JISU = id("a1000000-0000-4000-8000-000000000001");
    private static final UUID MINJI = id("a1000000-0000-4000-8000-000000000002");
    private static final UUID PENDING_WITHDRAWAL = id("a1000000-0000-4000-8000-000000000008");
    private static final UUID PLAIN = id("ca000001-0000-4000-8000-000000000001");
    private static final UUID ANNIVERSARY = id("ca000001-0000-4000-8000-000000000004");
    private static final UUID EXERCISE = id("ca000001-0000-4000-8000-000000000007");
    private static final UUID MINJI_SHIFT = id("ca000002-0000-4000-8000-000000000006");
    private static final UUID CAFE = id("7e000000-0000-4000-8000-000000000001");
    private static final UUID PURGED_TEAM = id("7e000000-0000-4000-8000-000000000006");

    static {
        POSTGRES.start();
        REDIS.start();
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), TODAY);
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TokenIssuer tokens;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ScheduleRepository schedules;

    @Autowired
    private UpdateSharedSchedule updateShared;

    @Autowired
    private DeleteSchedule deleteSchedule;

    @Autowired
    private RestoreSchedule restoreSchedule;

    @Autowired
    private SetScheduleStepDone setStepDone;

    @Autowired
    private CheckOccurrence checkOccurrence;

    @Autowired
    private ScheduleCompletions completions;

    @Autowired
    private DeleteCategory deleteCategory;

    @Autowired
    private ListScheduleProposals listProposals;

    @Autowired
    private WithdrawnUserPurger withdrawnUserPurger;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void everyScheduleWritePathAfterTheMigrationKeepsTheSideRowsAndTheChecksClean() throws Exception {
        theWorldHolds("옮긴 직후");

        // ---- 0. 옮긴 출처가 옛 응답 값으로 읽힌다.
        JsonNode manual = detail(JISU, "5c000000-0000-4000-8000-000000000101");
        assertThat(manual.get("source").asText()).as("내보낸 짝은 손으로 만든 일정 그대로").isEqualTo("MANUAL");
        assertThat(manual.get("status").asText()).isEqualTo("ACTIVE");
        JsonNode ai = detail(JISU, "5c000000-0000-4000-8000-000000000112");
        assertThat(ai.get("source").asText()).isEqualTo("AI");
        assertThat(ai.get("interpretationId").asText()).isEqualTo("1a000000-0000-4000-8000-000000000001");
        assertThat(detail(JISU, "5c000000-0000-4000-8000-000000000115")
                        .get("source")
                        .asText())
                .isEqualTo("CALENDAR");
        JsonNode booking = detail(JISU, "5c000000-0000-4000-8000-000000000116");
        assertThat(booking.get("source").asText()).isEqualTo("IMPORTED");
        assertThat(booking.get("readOnly").asBoolean()).isTrue();
        assertThat(booking.get("sourcePlatform").asText()).isEqualTo("naver_calendar");
        JsonNode anniversary = detail(JISU, "5c000000-0000-4000-8000-000000000107");
        assertThat(anniversary.get("anniversarySinceYear").asInt()).isEqualTo(2019);
        // 며칠째 회차는 반복 없는 기념일의 것이다 — 매년 기념일(0107)은 옮기기 전에도 도메인이 비워 내보냈다(줄에는 그대로 남는다).
        assertThat(anniversary.get("milestoneDays").toString()).isEqualTo("[]");

        // ---- 1. 마지막 수정: 10-09 전 공유 일정(0114)은 백필 줄 — 상세의 lastEdit, 기록 목록의 LAST_EDIT 한 줄, 충돌 안내 이름.
        UUID oldShared = id("5c000000-0000-4000-8000-000000000114");
        assertThat(detail(JISU, oldShared.toString())
                        .get("lastEdit")
                        .get("name")
                        .asText())
                .isEqualTo("민지");
        JsonNode history = ok(send(JISU, HttpMethod.GET, "/v1/schedules/" + oldShared + "/edit-history", null));
        assertThat(history.toString()).contains("LAST_EDIT");
        assertThat(history.findValues("kind")).hasSize(1);
        long version = jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, oldShared);
        assertThatThrownBy(() -> updateShared.update(JISU, oldShared, titled("옛 공유 일정 (지수)"), version - 1))
                .isInstanceOfSatisfying(ScheduleChangedException.class, changed -> assertThat(changed.lastEditorName())
                        .isEqualTo("민지"));
        updateShared.update(MINJI, oldShared, titled("옛 공유 일정 (민지)"), version);
        assertThat(detail(JISU, oldShared.toString())
                        .get("lastEdit")
                        .get("name")
                        .asText())
                .isEqualTo("민지");
        JsonNode edited = ok(send(JISU, HttpMethod.GET, "/v1/schedules/" + oldShared + "/edit-history", null));
        assertThat(edited.toString())
                .as("기록이 생기면 지어 낸 줄은 없다")
                .doesNotContain("LAST_EDIT")
                .contains("EDITED");
        theWorldHolds("공유 일정 고친 뒤");

        // ---- 2. 만들기: 손으로·아이폰 짝·서버 가져옴·AI — 출처 줄은 만들 때의 사실.
        Schedule hand = schedules.save(Schedule.create(JISU, plain("손으로 만든 일정", PLAIN, null)));
        Schedule paired = schedules.save(Schedule.create(
                JISU,
                new NewSchedule(
                        "아이폰에서 온 일정",
                        null,
                        at(3, 9),
                        at(3, 10),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        PLAIN,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null,
                        new ExternalCalendarLink("apple_local", "ios-evt-new"),
                        List.of(),
                        null,
                        List.of())));
        Schedule imported = schedules.save(Schedule.imported(
                JISU,
                new ImportedScheduleContent("네이버 새 예약", null, at(4, 13), at(4, 14), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver_calendar", "/calendar/booking/", "네이버 예약", "naver-evt-new")));
        Schedule fromAi = schedules.save(Schedule.createFromInterpretation(
                JISU,
                plain("메신저에서 온 일정", PLAIN, null),
                id("1a000000-0000-4000-8000-000000000002"),
                new ScheduleOrigin("discord", "ROOM-CAFE", "카페팀 공지", "msg-2002")));
        assertThat(kindOf(hand.id())).isNull();
        assertThat(kindOf(paired.id())).isEqualTo("CALENDAR_DEVICE");
        assertThat(kindOf(imported.id())).isEqualTo("CALENDAR_SERVER");
        assertThat(kindOf(fromAi.id())).isEqualTo("AI");
        assertThat(detail(JISU, paired.id().toString()).get("source").asText()).isEqualTo("CALENDAR");
        assertThat(detail(JISU, imported.id().toString()).get("source").asText())
                .isEqualTo("IMPORTED");
        JsonNode messenger = detail(JISU, fromAi.id().toString());
        assertThat(messenger.get("sourcePlatform").asText()).isEqualTo("discord");
        assertThat(messenger.get("sourceChannelName").asText()).isEqualTo("카페팀 공지");

        // 고치기·지우기·되살리기: 출처는 그대로다(짝을 풀어도 남는 것은 JdbcExternalCalendarPairsTest가 본다).
        schedules.update(paired.id(), JISU, current -> current.applying(titled("아이폰 일정 (고침)")));
        assertThat(kindOf(paired.id())).isEqualTo("CALENDAR_DEVICE");
        deleteSchedule.delete(JISU, fromAi.id(), ScheduleDeletedVia.APP);
        assertThat(kindOf(fromAi.id())).as("지운 일정도 출처 줄은 남는다").isEqualTo("AI");
        restoreSchedule.restore(JISU, fromAi.id());
        assertThat(detail(JISU, fromAi.id().toString()).get("source").asText()).isEqualTo("AI");
        theWorldHolds("만들기·고치기·지우기·되살리기 뒤");

        // ---- 3. 기념일 줄은 성격이 기념일일 때만 — 기본 종류로 옮기면 사라진다(ScheduleShape).
        Schedule birthday = schedules.save(Schedule.create(
                JISU,
                new NewSchedule(
                        "생일",
                        null,
                        at(30, 0),
                        at(31, 0),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        ANNIVERSARY,
                        List.of(),
                        ScheduleRecurrence.YEARLY,
                        null,
                        null,
                        List.of(),
                        1990,
                        List.of())));
        assertThat(detail(JISU, birthday.id().toString())
                        .get("anniversarySinceYear")
                        .asInt())
                .isEqualTo(1990);
        Schedule moved = schedules
                .update(birthday.id(), JISU, current -> current.applying(categorised(PLAIN)))
                .orElseThrow();
        assertThat(moved.anniversarySinceYear()).isNull();
        assertThat(detail(JISU, birthday.id().toString())
                        .get("anniversarySinceYear")
                        .isNull())
                .isTrue();
        theWorldHolds("기념일 종류 옮긴 뒤");

        // ---- 4. 단계 체크: 반복 없는 할 일(0103)은 시작 날 한 줄이고, 시각을 하루 옮기면 따라간다.
        UUID todo = id("5c000000-0000-4000-8000-000000000103");
        UUID step = id("57000000-0000-4000-8000-000000000002");
        setStepDone.set(JISU, todo, step, true);
        assertThat(stepDone(JISU, todo, step)).isTrue();
        Schedule todoNow = schedules.findByIdAndUserId(todo, JISU).orElseThrow();
        schedules.update(
                todo,
                JISU,
                current -> current.applying(new ScheduleUpdate(
                        null,
                        null,
                        todoNow.startAt().plusDays(1),
                        todoNow.endAt() == null ? null : todoNow.endAt().plusDays(1),
                        null,
                        null,
                        null,
                        null,
                        List.of())));
        assertThat(stepDone(JISU, todo, step)).as("체크가 새 시작 날로 옮겨 간다").isTrue();
        setStepDone.set(JISU, todo, step, false);
        assertThat(stepDone(JISU, todo, step)).isFalse();
        theWorldHolds("단계 체크 뒤");

        // ---- 5. 챌린지: 혼자(0105)는 체크가 곧 완료, 함께(0106)는 모두 해냈을 때 — 셈이고 완료 알림이 간다.
        UUID alone = id("5c000000-0000-4000-8000-000000000105");
        checkOccurrence.check(JISU, alone, TODAY, ProdShapeWorld.SEOUL, JISU);
        assertThat(completedOn(alone, TODAY)).isTrue();
        UUID together = id("5c000000-0000-4000-8000-000000000106");
        assertThat(completions
                        .datesIn(List.of(together), TODAY.minusDays(7), TODAY)
                        .get(together))
                .as("D-4는 둘 다 했다, D-1은 지수만")
                .containsExactly(TODAY.minusDays(4));
        checkOccurrence.check(JISU, together, TODAY, ProdShapeWorld.SEOUL, JISU);
        assertThat(completedOn(together, TODAY)).as("민지가 아직이다").isFalse();
        checkOccurrence.check(JISU, together, TODAY, ProdShapeWorld.SEOUL, MINJI);
        assertThat(completedOn(together, TODAY)).isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM push_deliveries WHERE notification_key LIKE ?",
                        Long.class,
                        "%" + together + "%" + TODAY + "%completed%"))
                .as("모두 해냈다는 알림 — 두 사람에게 한 번씩")
                .isEqualTo(2L);
        checkOccurrence.uncheck(JISU, together, TODAY, ProdShapeWorld.SEOUL, MINJI);
        assertThat(completedOn(together, TODAY)).isFalse();
        theWorldHolds("챌린지 체크 뒤");

        // ---- 6. 종류 지우기: DB가 몰래 비우지 않는다(외래 키가 막는다) — 지우기 코드가 지운 일정까지 비우고 곁 줄을 정리한다.
        assertThatThrownBy(() -> jdbc.update("DELETE FROM schedule_categories WHERE id = ?", EXERCISE))
                .isInstanceOf(DataIntegrityViolationException.class);
        deleteCategory.delete(JISU, EXERCISE);
        assertThat(jdbc.queryForObject(
                        "SELECT category_id IS NULL FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000109'",
                        Boolean.class))
                .isTrue();
        deleteCategory.delete(JISU, ANNIVERSARY);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_anniversaries WHERE schedule_id = '5c000000-0000-4000-8000-000000000107'",
                        Long.class))
                .as("종류 없는 일정은 기념일이 아니다")
                .isZero();
        deleteCategory.delete(MINJI, MINJI_SHIFT);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedules WHERE category_id = ? OR id = '5c000000-0000-4000-8000-000000000204'"
                                + " AND category_id IS NOT NULL",
                        Long.class,
                        MINJI_SHIFT))
                .as("지운 근무(0204)의 종류도 비운다")
                .isZero();
        theWorldHolds("종류 지운 뒤");

        // ---- 7. 지운 모임을 고른 제안은 받은함에서 빠진다(예전에는 CASCADE로 사라졌다).
        UUID toPurged = proposal(PURGED_TEAM, "사라진 모임에 넣을 일정");
        UUID toCafe = proposal(CAFE, "카페팀에 넣을 일정");
        assertThat(listProposals.list(JISU, ProposalStatus.PENDING))
                .extracting(ScheduleProposal::id)
                .contains(toCafe)
                .doesNotContain(toPurged);

        // ---- 8. 계정 파기 뒤 소속 없는 시간대(지움 표시, 아무 근무도 가리키지 않음)가 남지 않는다.
        UUID orphanType = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shift_types (id, name, code, night, sort_order, revision, deleted_at)"
                        + " VALUES (?, '고아', 'X', FALSE, 0, 1, now())",
                orphanType);
        assertThat(withdrawnUserPurger.purge(PENDING_WITHDRAWAL, Instant.now())).isTrue();
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM shift_types t WHERE t.category_id IS NULL AND t.roster_id IS NULL
                           AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.shift_type_id = t.id)
                        """,
                        Long.class))
                .isZero();
        theWorldHolds("계정 파기 뒤");
    }

    private UUID proposal(UUID team, String title) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretations (id, user_id, model, prompt_version, confidence, status, created_at, type,
                                             proposed_start_at, proposed_end_at, proposed_title_enc, original_message_enc,
                                             asked_team_id)
                SELECT ?, user_id, model, prompt_version, confidence, 'PENDING', now(), 'CREATE', proposed_start_at,
                       proposed_end_at, proposed_title_enc, original_message_enc, ?
                  FROM interpretations WHERE id = '1a000000-0000-4000-8000-000000000001'
                """,
                id,
                team);
        return id;
    }

    private boolean completedOn(UUID scheduleId, LocalDate date) {
        return completions
                .datesIn(List.of(scheduleId), date, date)
                .getOrDefault(scheduleId, List.of())
                .contains(date);
    }

    private boolean stepDone(UUID owner, UUID scheduleId, UUID stepId) throws Exception {
        for (JsonNode step : detail(owner, scheduleId.toString()).get("steps")) {
            if (stepId.toString().equals(step.get("id").asText())) {
                return step.get("done").asBoolean();
            }
        }
        throw new AssertionError("no step " + stepId);
    }

    private String kindOf(UUID scheduleId) {
        return jdbc
                .queryForList("SELECT kind FROM schedule_origins WHERE schedule_id = ?", String.class, scheduleId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private static NewSchedule plain(String title, UUID category, Integer sinceYear) {
        return new NewSchedule(
                title,
                null,
                at(2, 9),
                at(2, 10),
                false,
                "Asia/Seoul",
                null,
                null,
                category,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                sinceYear,
                List.of());
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(title, null, null, null, null, null, null, null, List.of());
    }

    private static ScheduleUpdate categorised(UUID category) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, category, false, null, null, null, false);
    }

    private static OffsetDateTime at(int days, int hour) {
        return TODAY.plusDays(days).atTime(hour, 0).atZone(ProdShapeWorld.SEOUL).toOffsetDateTime();
    }

    private JsonNode detail(UUID user, String scheduleId) throws Exception {
        return ok(send(user, HttpMethod.GET, "/v1/schedules/" + scheduleId, null));
    }

    private void theWorldHolds(String when) {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).as(when + ": 점검 조회문").isEmpty();
    }

    private JsonNode ok(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getStatusCode() + " " + response.getBody())
                .isTrue();
        return response.getBody() == null || response.getBody().isBlank()
                ? json.createObjectNode()
                : json.readTree(response.getBody());
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokens.issueAccessToken(user).value());
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private static UUID id(String value) {
        return UUID.fromString(value);
    }
}
