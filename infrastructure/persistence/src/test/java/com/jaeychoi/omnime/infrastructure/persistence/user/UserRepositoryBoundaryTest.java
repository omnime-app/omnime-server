package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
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
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 사용자 조회·저장의 경계값. {@code UserNicknameQueryTest}가 "같은 이름으로 보는가"를 다루므로 여기서는
 * 그 반대편 — <b>같게 보면 안 되는 것</b>과 <b>컬럼·제약의 끝</b>을 건다.
 *
 * <p>닉네임과 소셜 subject는 접는 규칙이 정반대다. 닉네임은 대소문자·유니코드 인코딩·공백을 접어
 * 한 사람으로 보고, subject는 제공자가 발급한 식별자라 한 글자라도 다르면 다른 계정이다. 두 규칙이
 * 한 테이블에 있으므로 어느 한쪽으로 새는지는 실제 Postgres에 걸어야 보인다.
 *
 * <p>테스트를 감싸는 트랜잭션을 쓰지 않는다. 제약 위반은 트랜잭션을 롤백 전용으로 만들어 뒤따르는
 * 검증까지 못 쓰게 만든다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class UserRepositoryBoundaryTest {

    /** {@code users.nickname VARCHAR(50)}. Postgres의 길이는 바이트가 아니라 문자 수다. */
    private static final int NICKNAME_LIMIT = 50;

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

    /** 저장 값이 공백 축약을 거치므로, 어떻게 띄어 써서 물어도 같은 사람에 닿아야 한다. */
    @Test
    void collapsesWhitespaceOnBothSidesOfTheComparison() {
        register("김   재영", "kakao-sub-1");

        assertThat(users.existsOtherUserWithNickname(Nickname.of("  김 재영  "), UUID.randomUUID()))
                .isTrue();
    }

    /** 접는 것은 같은 이름의 다른 표기뿐이다. 앞부분이 겹치는 다른 이름까지 가져오면 안 된다. */
    @Test
    void doesNotTreatALongerNicknameAsTheSameName() {
        register("재영2", "kakao-sub-1");

        assertThat(users.existsOtherUserWithNickname(Nickname.of("재영"), UUID.randomUUID()))
                .isFalse();
    }

    /** 한글 50자는 UTF-8로 150바이트다. 컬럼 길이를 바이트로 세면 여기서 잘린다. */
    @Test
    void acceptsANicknameExactlyAtTheColumnLimit() {
        String longest = "가".repeat(NICKNAME_LIMIT);

        User saved = register(longest, "kakao-sub-1");

        assertThat(users.findById(saved.id()))
                .hasValueSatisfying(user -> assertThat(user.nickname().value()).isEqualTo(longest));
    }

    /** 이름을 비켜 갈 때 붙는 숫자 꼬리가 컬럼 길이를 넘기면, 충돌을 피하려다 저장이 죽는다. */
    @Test
    void stillFitsAfterTheNumericSuffixThatAvoidsACollision() {
        Nickname taken = Nickname.of("가".repeat(NICKNAME_LIMIT));
        register(taken.value(), "kakao-sub-1");

        Nickname avoided = taken.withSuffix(2);
        User newcomer = User.create(avoided.value(), ZoneId.of("Asia/Seoul"));

        assertThatCode(() -> users.register(newcomer, SocialIdentity.of(newcomer.id(), identity("kakao-sub-2"))))
                .doesNotThrowAnyException();
        assertThat(avoided.value().codePointCount(0, avoided.value().length())).isEqualTo(NICKNAME_LIMIT);
    }

    /**
     * subject는 제공자가 발급한 문자열 그대로다. 닉네임처럼 접으면 다른 계정에 로그인시킬 수 있으므로,
     * 대소문자와 앞뒤 공백이 다르면 못 찾는 것이 맞다.
     */
    @Test
    void matchesTheSocialSubjectByteForByte() {
        register("재영", "kakao-sub-1");

        assertThat(users.findBySocial(SocialProvider.KAKAO, "KAKAO-SUB-1")).isEmpty();
        assertThat(users.findBySocial(SocialProvider.KAKAO, " kakao-sub-1")).isEmpty();
        assertThat(users.findBySocial(SocialProvider.KAKAO, "kakao-sub-1")).isPresent();
    }

    /** subject는 제공자 안에서만 유일하다. 값이 같아도 제공자가 다르면 남남이다. */
    @Test
    void keepsTheSameSubjectApartAcrossProviders() {
        User kakao = register("재영", SocialProvider.KAKAO, "shared-subject");
        User google = register("재영2", SocialProvider.GOOGLE, "shared-subject");

        assertThat(users.findBySocial(SocialProvider.KAKAO, "shared-subject"))
                .map(User::id)
                .contains(kakao.id());
        assertThat(users.findBySocial(SocialProvider.GOOGLE, "shared-subject"))
                .map(User::id)
                .contains(google.id());
    }

    /**
     * 가입 요청이 두 번 들어온 경우. 소셜 신원이 막혀 실패했는데 사용자 행만 남으면, 그 계정은 아무
     * 신원으로도 로그인할 수 없는 유령이 되고 닉네임만 계속 점유한다.
     */
    @Test
    void leavesNoUserBehindWhenTheSocialIdentityIsAlreadyRegistered() {
        register("재영", "kakao-sub-1");
        User newcomer = User.create("두번째", ZoneId.of("Asia/Seoul"));

        assertThatThrownBy(() -> users.register(newcomer, SocialIdentity.of(newcomer.id(), identity("kakao-sub-1"))))
                .isInstanceOf(SocialIdentityAlreadyRegisteredException.class);

        assertThat(userJpaRepository.count()).isEqualTo(1);
    }

    /** 없음은 {@code null}이 아니라 빈 {@link Optional}이다. */
    @Test
    void reportsNothingRatherThanNullForAnIdThatIsNotThere() {
        UUID stranger = UUID.randomUUID();

        assertThat(users.findById(stranger)).isEmpty();
        assertThat(users.findIdentityByUserId(stranger)).isEmpty();
    }

    /**
     * <b>행을 지우지 않는다.</b> 지우면 열네 개 표가 CASCADE로 함께 사라져 탈퇴한 사람이 남긴 기록도
     * 없어진다. 남기기로 한 결정이 여기서 지켜진다.
     */
    @Test
    void keepsTheRowAndMarksItInstead() {
        User user = register("재영", "kakao-sub-1");

        users.softDeleteById(user.id(), Instant.now());

        assertThat(userJpaRepository.count()).as("행은 남는다").isEqualTo(1);
        assertThat(users.findById(user.id())).as("살아 있는 것으로 세지는 않는다").isEmpty();
    }

    /** 접두어가 유니크를 풀어 준다. 풀지 않으면 쓰던 닉네임을 아무도 다시 쓸 수 없다. */
    @Test
    void freesTheNicknameWhenTheUserGoesAway() {
        User first = register("재영", "kakao-sub-1");

        users.softDeleteById(first.id(), Instant.now());

        User again = User.create("재영", ZoneId.of("Asia/Seoul"));
        assertThat(users.existsOtherUserWithNickname(again.nickname(), again.id()))
                .as("탈퇴한 사람이 쓰던 이름은 비어 있어야 한다")
                .isFalse();
    }

    /** 두 번 불러도 접두어가 두 겹으로 붙지 않는다. 재시도로 같은 요청이 두 번 올 수 있다. */
    @Test
    void doesNothingWhenTheUserHasAlreadyGone() {
        User user = register("재영", "kakao-sub-1");
        users.softDeleteById(user.id(), Instant.now());
        String afterFirst =
                userJpaRepository.findAll().getFirst().toDomain().nickname().value();

        users.softDeleteById(user.id(), Instant.now());

        assertThat(userJpaRepository.findAll().getFirst().toDomain().nickname().value())
                .isEqualTo(afterFirst);
    }

    /** 존재 확인은 유스케이스가 먼저 한다. 여기까지 온 이상 이미 없는 것은 이미 원하는 상태다. */
    @Test
    void withdrawingSomeoneWhoIsNotThereDoesNothing() {
        register("재영", "kakao-sub-1");

        assertThatCode(() -> users.softDeleteById(UUID.randomUUID(), Instant.now()))
                .doesNotThrowAnyException();
        assertThat(userJpaRepository.count()).isEqualTo(1);
    }

    /**
     * 탈퇴가 소셜 신원까지 놓지 못하면 그 사람은 같은 계정으로 다시 가입할 수 없다 — 남아 있는 행이
     * {@code (provider, subject)} 유니크 제약에 걸린다.
     */
    @Test
    void freesTheSocialIdentityWhenTheUserGoesAway() {
        User first = register("재영", "kakao-sub-1");

        users.softDeleteById(first.id(), Instant.now());

        User again = User.create("재영", ZoneId.of("Asia/Seoul"));
        assertThatCode(() -> users.register(again, SocialIdentity.of(again.id(), identity("kakao-sub-1"))))
                .doesNotThrowAnyException();
    }

    private User register(String nickname, String subject) {
        return register(nickname, SocialProvider.KAKAO, subject);
    }

    private User register(String nickname, SocialProvider provider, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(user, SocialIdentity.of(user.id(), new VerifiedIdentity(provider, subject, null, false)));
    }

    private static VerifiedIdentity identity(String subject) {
        return new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false);
    }
}
