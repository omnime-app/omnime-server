package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsField;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsPatch;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 알림 설정을 동시에 고칠 때 <b>아무 스위치도 되살아나지 않는다</b>는 것.
 *
 * <p>고치기 전에는 설정을 통째로 읽어 통째로 썼다. 서로 다른 스위치를 동시에 끈 두 요청 중 하나가
 * 상대의 변경을 자기가 읽어 둔 <b>켜짐</b>으로 되돌려 놓았고, 둘 다 200을 받고도 스위치 하나는 켜진
 * 채로 남았다 — 사용자는 껐다는 응답을 받고도 알림을 계속 받는다.
 *
 * <p>최초 생성도 같은 창을 갖고 있었다. 앱이 화면 둘에서 설정을 동시에 읽으면 둘 다 "행이 없다"를
 * 보고 둘 다 INSERT를 시도해 한쪽이 기본키 충돌로 죽었다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 감싸 두면 스레드들이 서로의 커밋을 보지
 * 못해 경합 자체가 일어나지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class NotificationSettingsConcurrencyTest {

    /** 따로 끌 수 있는 스위치 전부. 하나씩 다른 스레드가 맡는다. */
    private static final List<NotificationSettingsField> SWITCHES = List.of(
            NotificationSettingsField.PUSH_ENABLED,
            NotificationSettingsField.CONNECTED_SOURCE_ENABLED,
            NotificationSettingsField.REQUESTED_ANALYSIS_ENABLED,
            NotificationSettingsField.EVENT_REMINDER_ENABLED,
            NotificationSettingsField.HELD_REQUEST_ENABLED,
            NotificationSettingsField.MARKETING_PUSH_ENABLED);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private NotificationSettingsJpaRepository notificationSettingsJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private TransactionTemplate transactions;
    private NotificationSettingsRepository settings;
    private UUID userId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        settings = new JpaNotificationSettingsRepository(notificationSettingsJpaRepository);
        // 테스트 트랜잭션이 없어 앞 시험이 남긴 행이 그대로 있다. 행 수를 세는 시험이 있으므로 비운다.
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM notification_settings")
                .executeUpdate());
        userId = insertUser();
    }

    /** 여섯 갈래를 여섯 요청이 동시에 끈다. 하나라도 켜진 채 남으면 그 요청의 변경이 되돌려진 것이다. */
    @Test
    void keepsEverySwitchThatWasTurnedOffAtTheSameTime() throws Exception {
        settings.apply(NotificationSettingsPatch.replacing(allOn()));

        allAtOnce(SWITCHES.stream()
                .map(field -> (Callable<NotificationSettings>) () -> settings.apply(turningOff(field)))
                .toList());

        NotificationSettings found = settings.findByUserId(userId).orElseThrow();
        assertThat(List.of(
                        found.pushEnabled(),
                        found.connectedSourceEnabled(),
                        found.requestedAnalysisEnabled(),
                        found.eventReminderEnabled(),
                        found.heldRequestEnabled(),
                        found.marketingPushEnabled()))
                .as("껐다는 응답을 받고도 알림이 계속 오면 안 된다")
                .containsOnly(false);
    }

    /** 설정 화면을 두 곳에서 동시에 여는 것. 예전에는 한쪽이 기본키 충돌로 죽었다. */
    @Test
    void survivesTwoFirstReadsArrivingTogether() throws Exception {
        List<NotificationSettings> created = allAtOnce(List.of(
                () -> settings.apply(NotificationSettingsPatch.creating(NotificationSettings.defaults(userId))),
                () -> settings.apply(NotificationSettingsPatch.creating(NotificationSettings.defaults(userId)))));

        assertThat(created).hasSize(2).allSatisfy(one -> assertThat(one.userId())
                .isEqualTo(userId));
        assertThat(notificationSettingsJpaRepository.count())
                .as("사용자당 행이 둘이 되면 어느 쪽이 설정인지 알 수 없다")
                .isEqualTo(1);
    }

    private NotificationSettings allOn() {
        return new NotificationSettings(
                userId, true, true, true, true, true, true, Instant.parse("2026-09-01T00:00:00Z"));
    }

    /** 이 한 칸만 쓴다. 나머지 칸의 값은 넘기되 {@code changed}에 없으므로 저장에 닿지 않는다. */
    private NotificationSettingsPatch turningOff(NotificationSettingsField field) {
        return new NotificationSettingsPatch(
                new NotificationSettings(
                        userId,
                        field != NotificationSettingsField.PUSH_ENABLED,
                        field != NotificationSettingsField.CONNECTED_SOURCE_ENABLED,
                        field != NotificationSettingsField.REQUESTED_ANALYSIS_ENABLED,
                        field != NotificationSettingsField.EVENT_REMINDER_ENABLED,
                        field != NotificationSettingsField.HELD_REQUEST_ENABLED,
                        field != NotificationSettingsField.MARKETING_PUSH_ENABLED,
                        null),
                Set.of(field));
    }

    /** 모두가 같은 순간에 출발하게 만든다. 하나씩 부르면 경합이 일어나지 않아 고치기 전 코드도 통과한다. */
    private <T> List<T> allAtOnce(List<Callable<T>> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(work.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> one : work) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return one.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}
