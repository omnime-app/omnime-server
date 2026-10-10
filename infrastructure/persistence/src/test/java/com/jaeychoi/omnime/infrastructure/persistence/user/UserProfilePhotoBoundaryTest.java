package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 프로필 사진 칸을 실제 스키마에 건다. 탈퇴한 사람을 가리는 조건, 자산이 지워질 때의 외래 키, 익명화·완전 삭제와의 얽힘(사용자 →
 * 자산 → 사용자로 도는 외래 키)은 Postgres에서만 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class UserProfilePhotoBoundaryTest {

    private static final Instant WITHDRAWN_AT = Instant.parse("2026-01-01T00:00:00Z");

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

    @Autowired
    private JdbcTemplate jdbc;

    private UserRepository users;
    private TransactionTemplate transactions;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        users = new JpaUserRepository(userJpaRepository, socialIdentityJpaRepository, transactions);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM users");
    }

    @Test
    void storesAndReadsBackTheProfilePhoto() {
        User me = register("사진", "kakao-photo");
        UUID photo = photoOf(me.id());

        users.save(me.withProfilePhoto(photo));

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isEqualTo(photo);
        users.save(users.findById(me.id()).orElseThrow().withNickname(Nickname.of("새이름")));
        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId())
                .as("다른 칸을 바꿔도 사진은 그대로다")
                .isEqualTo(photo);
    }

    /** 한 번에 묻는다. 사진이 없는 사람과 탈퇴한 사람(유예 중이어도)은 빠진다. */
    @Test
    void readsPhotosOfLivePeopleOnlyInOneGo() {
        User withPhoto = register("있음", "kakao-1");
        User withoutPhoto = register("없음", "kakao-2");
        User withdrawn = register("탈퇴", "kakao-3");
        UUID photo = photoOf(withPhoto.id());
        users.save(withPhoto.withProfilePhoto(photo));
        users.save(withdrawn.withProfilePhoto(photoOf(withdrawn.id())));
        users.softDeleteById(withdrawn.id(), WITHDRAWN_AT);

        assertThat(users.profilePhotosOf(List.of(withPhoto.id(), withoutPhoto.id(), withdrawn.id())))
                .containsExactly(Map.entry(withPhoto.id(), photo));
        assertThat(users.profilePhotosOf(List.of())).isEmpty();
    }

    /** 유예 중에는 사진을 남겨 둔다 — 복구하면 다시 보인다. */
    @Test
    void restoringBringsThePhotoBack() {
        User me = register("복구", "kakao-restore");
        UUID photo = photoOf(me.id());
        users.save(me.withProfilePhoto(photo));
        users.softDeleteById(me.id(), WITHDRAWN_AT);

        users.restore(me.id(), Instant.now());

        assertThat(users.profilePhotosOf(List.of(me.id()))).containsEntry(me.id(), photo);
    }

    @Test
    void deletingThePhotoAssetEmptiesTheColumn() {
        User me = register("지움", "kakao-delete");
        UUID photo = photoOf(me.id());
        users.save(me.withProfilePhoto(photo));

        jdbc.update("DELETE FROM assets WHERE id = ?", photo);

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isNull();
    }

    @Test
    void anonymizingEmptiesTheColumnButLeavesTheAssetForTheUseCaseToDelete() {
        User me = register("익명", "kakao-anon");
        UUID photo = photoOf(me.id());
        users.save(me.withProfilePhoto(photo));
        users.softDeleteById(me.id(), WITHDRAWN_AT);

        boolean anonymized = new JdbcWithdrawnUserAnonymizer(jdbc, transactions)
                .anonymize(me.id(), Instant.parse("2026-02-01T00:00:00Z"));

        assertThat(anonymized).isTrue();
        assertThat(jdbc.queryForObject("SELECT profile_photo_asset_id FROM users WHERE id = ?", UUID.class, me.id()))
                .isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assets WHERE id = ?", Integer.class, photo))
                .isEqualTo(1);
    }

    /** 사용자 → 자산(CASCADE) → 사용자(SET NULL)로 도는 외래 키가 계정 완전 삭제를 막지 않는다. */
    @Test
    void purgingAnAccountWithAPhotoStillDeletesEverything() {
        User me = register("완전삭제", "kakao-purge");
        UUID photo = photoOf(me.id());
        users.save(me.withProfilePhoto(photo));
        users.softDeleteById(me.id(), WITHDRAWN_AT);

        boolean purged = new JdbcWithdrawnUserPurger(jdbc).purge(me.id(), Instant.parse("2030-01-01T00:00:00Z"));

        assertThat(purged).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assets WHERE id = ?", Integer.class, photo))
                .isZero();
    }

    private UUID photoOf(UUID userId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO assets (id, user_id, type, object_key, mime_type, size_bytes, status)
                VALUES (?, ?, 'IMAGE', ?, 'image/jpeg', 2048, 'UPLOADED')
                """,
                id,
                userId,
                userId + "/" + id + ".jpg");
        return id;
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(
                user,
                SocialIdentity.of(
                        user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, "someone@example.com", true)));
    }
}
