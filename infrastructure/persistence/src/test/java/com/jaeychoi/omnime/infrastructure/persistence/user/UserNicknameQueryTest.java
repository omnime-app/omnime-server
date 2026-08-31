package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 닉네임 유일성 판정은 인덱스 표현식과 같은 SQL로만 증명된다 — Java에서 접어 비교하면 Postgres의
 * {@code lower()}·{@code normalize()}와 어긋날 수 있다. 유니크 인덱스가 깨졌을 때 어떤 도메인 예외가
 * 나오는지도 실제 드라이버 메시지에 달려 있다.
 *
 * <p>테스트를 감싸는 트랜잭션을 쓰지 않는다. 제약 위반은 트랜잭션을 롤백 전용으로 만들어 뒤따르는
 * 검증까지 못 쓰게 만든다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class UserNicknameQueryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private SocialIdentityJpaRepository socialIdentityJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UserRepository users;

    @BeforeEach
    void setUp() {
        users = new JpaUserRepository(
                userJpaRepository, socialIdentityJpaRepository, new TransactionTemplate(transactionManager));
    }

    @AfterEach
    void tearDown() {
        socialIdentityJpaRepository.deleteAll();
        userJpaRepository.deleteAll();
    }

    @Test
    void reportsNoOwnerForAFreeNickname() {
        register("재영", "kakao-sub-1");

        assertThat(users.existsOtherUserWithNickname(Nickname.of("아무도안쓰는이름"), UUID.randomUUID()))
                .isFalse();
    }

    @Test
    void findsAnOwnerIgnoringCase() {
        register("Jaeyong", "kakao-sub-1");

        assertThat(users.existsOtherUserWithNickname(Nickname.of("jaeYONG"), UUID.randomUUID()))
                .isTrue();
    }

    /** 조합형 한글이 도메인에서 NFC로 합쳐지므로, DB 쪽도 같은 기준으로 봐야 둘이 만난다. */
    @Test
    void findsAnOwnerIgnoringUnicodeNormalization() {
        register("재영", "kakao-sub-1");

        String decomposed = Normalizer.normalize("재영", Normalizer.Form.NFD);

        assertThat(users.existsOtherUserWithNickname(Nickname.of(decomposed), UUID.randomUUID()))
                .isTrue();
    }

    @Test
    void doesNotCountTheUsersOwnNickname() {
        User mine = register("재영", "kakao-sub-1");

        assertThat(users.existsOtherUserWithNickname(Nickname.of("재영"), mine.id()))
                .isFalse();
    }

    /** 검사와 저장 사이에 이름을 빼앗겨도 중복이 저장되지 않고 도메인 예외로 올라온다. */
    @Test
    void savingANicknameAnotherUserHasIsAConflict() {
        register("재영", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        assertThatThrownBy(() -> users.save(mine.withNickname(Nickname.of("재영"))))
                .isInstanceOf(NicknameAlreadyTakenException.class);
    }

    /** 가입이 다음 후보로 넘어갈 수 있으려면 이 예외여야 한다. 소셜 신원 충돌과 구분된다. */
    @Test
    void registeringANicknameAnotherUserHasIsAConflict() {
        register("재영", "kakao-sub-1");

        User newcomer = User.create("재영", ZoneId.of("Asia/Seoul"));

        assertThatThrownBy(() -> users.register(newcomer, SocialIdentity.of(newcomer.id(), identity("kakao-sub-2"))))
                .isInstanceOf(NicknameAlreadyTakenException.class);
        assertThat(userJpaRepository.count()).isEqualTo(1);
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(user, SocialIdentity.of(user.id(), identity(subject)));
    }

    private static VerifiedIdentity identity(String subject) {
        return new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false);
    }
}
