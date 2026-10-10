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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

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
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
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

    /** 유예 동안 닉네임은 그대로 묶여 있다. 복구할 때 되돌릴 것이 없어야 하고, 이름은 익명화가 비운다. */
    @Test
    void keepsTheNicknameReservedWhileTheWithdrawalCanBeUndone() {
        User first = register("재영", "kakao-sub-1");

        users.softDeleteById(first.id(), Instant.now());

        User again = User.create("재영", ZoneId.of("Asia/Seoul"));
        assertThat(users.existsOtherUserWithNickname(again.nickname(), again.id()))
                .isTrue();
    }

    /** 두 번 불러도 탈퇴 시각이 바뀌지 않는다. 재시도로 같은 요청이 두 번 올 수 있다. */
    @Test
    void doesNothingWhenTheUserHasAlreadyGone() {
        User user = register("재영", "kakao-sub-1");
        Instant first = Instant.parse("2026-01-01T00:00:00Z");
        users.softDeleteById(user.id(), first);

        users.softDeleteById(user.id(), first.plusSeconds(60));

        assertThat(users.findWithdrawnById(user.id())
                        .map(com.jaeychoi.omnime.domain.user.account.WithdrawnUser::withdrawnAt))
                .contains(first);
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
     * 유예 동안 소셜 신원은 그대로다. 같은 소셜 계정으로 새로 가입하면 {@code (provider, subject)} 유니크
     * 제약에 걸리고, 로그인은 이 계정을 탈퇴한 계정으로 찾아 복구를 권한다.
     */
    @Test
    void keepsTheSocialIdentityWhileTheWithdrawalCanBeUndone() {
        User first = register("재영", "kakao-sub-1");
        users.softDeleteById(first.id(), Instant.now());

        User again = User.create("다른이름", ZoneId.of("Asia/Seoul"));
        assertThatCode(() -> users.register(again, SocialIdentity.of(again.id(), identity("kakao-sub-1"))))
                .isInstanceOf(
                        com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException.class);
        assertThat(users.findBySocial(SocialProvider.KAKAO, "kakao-sub-1")).isEmpty();
        assertThat(users.findWithdrawnBySocial(SocialProvider.KAKAO, "kakao-sub-1"))
                .isPresent();
    }

    /** 유예가 끝난 뒤 로그인이 신원을 풀면, 익명화를 기다리지 않고 같은 소셜 계정으로 새로 가입할 수 있다. */
    @Test
    void releasingTheIdentityLetsTheSameSocialAccountSignUpAgain() {
        User first = register("재영", "kakao-sub-1");
        users.softDeleteById(first.id(), Instant.now());

        users.releaseIdentity(first.id());

        User again = User.create("다른이름", ZoneId.of("Asia/Seoul"));
        assertThatCode(() -> users.register(again, SocialIdentity.of(again.id(), identity("kakao-sub-1"))))
                .doesNotThrowAnyException();
    }

    @Test
    void restoringBringsTheUserBack() {
        User user = register("재영", "kakao-sub-1");
        users.softDeleteById(user.id(), Instant.now());

        assertThat(users.restore(user.id(), Instant.now())).isTrue();

        assertThat(users.findById(user.id())).isPresent();
        assertThat(users.findBySocial(SocialProvider.KAKAO, "kakao-sub-1")).isPresent();
        assertThat(users.restore(user.id(), Instant.now()))
                .as("살아 있는 계정은 되살릴 것이 없다")
                .isFalse();
    }

    @Test
    void findsOnlyWithdrawalsOlderThanTheCutoff() {
        User old = register("오래전", "kakao-sub-1");
        User recent = register("최근", "kakao-sub-2");
        users.softDeleteById(old.id(), Instant.parse("2026-01-01T00:00:00Z"));
        users.softDeleteById(recent.id(), Instant.parse("2026-01-25T00:00:00Z"));

        assertThat(users.findWithdrawnBefore(Instant.parse("2026-01-10T00:00:00Z"), 10))
                .containsExactly(old.id());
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
