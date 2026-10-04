package com.jaeychoi.omnime.infrastructure.persistence.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 자산 저장소의 경계. 여기서 나가는 값은 presigned URL의 재료라 <b>소유 조건이 곧 보안 경계</b>이고,
 * 목록 조회는 인자가 컬렉션이라 빈 목록·중복·없는 id가 그대로 경계가 된다.
 *
 * <p>객체 키로 찾는 질의를 특히 본다. 키는 <b>클라이언트가 요청 본문에 담아 보내는 문자열</b>이라
 * {@code %}나 {@code _} 같은 글자가 섞여 들어올 수 있고, 그 자리가 {@code LIKE}였다면 남의 사진에
 * 닿는 키를 떠보는 길이 된다. 정확 일치라는 것을 실제 Postgres에서 못박는다.
 *
 * <p>컬럼 한계도 여기서만 드러난다 — {@code object_key}는 {@code VARCHAR(1024)}라 넘치면 잘리는 것이
 * 아니라 저장이 거절된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AssetBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private AssetJpaRepository assetJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private AssetRepository assets;
    private UUID userId;

    @BeforeEach
    void setUp() {
        assets = new JpaAssetRepository(assetJpaRepository);
        userId = insertUser();
    }

    /** 물어볼 id가 없으면 질의를 열지 않는다. {@code IN ()}은 SQL 문법부터 깨진다. */
    @Test
    void asksNothingWhenTheIdListIsEmpty() {
        save(uploaded(userId));

        assertThat(assets.findAllByIdInAndUserId(List.of(), userId)).isEmpty();
    }

    /**
     * 없는 id와 남의 id는 <b>빠질 뿐 오류가 아니다.</b> 지워진 자산을 가리키는 오래된 링크 하나가
     * 인박스 목록 전체를 실패시키면, 사진 한 장 지운 것이 화면을 통째로 막는다.
     */
    @Test
    void dropsMissingAndForeignIdsInsteadOfFailing() {
        Asset mine = save(uploaded(userId));
        UUID stranger = insertUser();
        Asset theirs = save(uploaded(stranger));

        assertThat(assets.findAllByIdInAndUserId(List.of(mine.id(), theirs.id(), UUID.randomUUID()), userId))
                .extracting(Asset::id)
                .containsExactly(mine.id());
    }

    /** 같은 id가 두 번 실려 와도 자산은 한 번만 나온다. 목록이 같은 사진을 두 장으로 그리면 안 된다. */
    @Test
    void returnsOneRowPerAssetEvenWhenAnIdRepeats() {
        Asset mine = save(uploaded(userId));

        assertThat(assets.findAllByIdInAndUserId(List.of(mine.id(), mine.id(), mine.id()), userId))
                .extracting(Asset::id)
                .containsExactly(mine.id());
    }

    /** 요청한 id가 가진 것보다 훨씬 많아도 있는 것만 돌아온다. 파라미터 상한에 걸려 통째로 죽지 않는다. */
    @Test
    void survivesAnIdListFarLongerThanWhatIsStored() {
        Asset mine = save(uploaded(userId));
        List<UUID> ids = new ArrayList<>();
        ids.add(mine.id());
        for (int index = 0; index < 600; index++) {
            ids.add(UUID.randomUUID());
        }

        assertThat(assets.findAllByIdInAndUserId(ids, userId))
                .extracting(Asset::id)
                .containsExactly(mine.id());
    }

    /**
     * 객체 키는 <b>정확 일치</b>다. 앞부분이 같은 다른 키에 닿으면, 클라이언트가 보낸 문자열 하나로
     * 남의 객체를 가리키는 자산을 집어낼 수 있다.
     */
    @Test
    void matchesTheObjectKeyExactlyNotAsAPrefix() {
        Asset exact = save(withObjectKey(userId, userId + "/photo.jpg"));
        save(withObjectKey(userId, userId + "/photo.jpg.bak"));

        assertThat(assets.findByObjectKeyAndUserId(userId + "/photo.jpg", userId))
                .map(Asset::id)
                .contains(exact.id());
    }

    /**
     * {@code %}와 {@code _}는 <b>글자 그대로</b>다. 이 자리가 {@code LIKE}였다면 클라이언트가 와일드카드
     * 한 글자로 남의 키를 떠볼 수 있고, 이스케이프를 빠뜨린 순간 그대로 열린다.
     */
    @Test
    void treatsWildcardCharactersInTheObjectKeyAsLiterals() {
        Asset literal = save(withObjectKey(userId, userId + "/a_b%c.jpg"));
        Asset lookalike = save(withObjectKey(userId, userId + "/axbyc.jpg"));

        assertThat(assets.findByObjectKeyAndUserId(userId + "/a_b%c.jpg", userId))
                .map(Asset::id)
                .contains(literal.id());
        assertThat(assets.findByObjectKeyAndUserId(userId + "/axbyc.jpg", userId))
                .map(Asset::id)
                .contains(lookalike.id());
    }

    /**
     * 같은 키를 남이 갖고 있어도 남의 것은 보이지 않는다. 키가 {@code {userId}/…}로 시작한다는 것은
     * 값의 성질이지 질의의 성질이 아니라, 소유 조건이 함께 걸려 있어야 한다.
     */
    @Test
    void hidesAnAssetWithTheSameObjectKeyThatBelongsToSomeoneElse() {
        UUID stranger = insertUser();
        String sharedKey = "shared/photo.jpg";
        Asset mine = save(withObjectKey(userId, sharedKey));
        save(withObjectKey(stranger, sharedKey));

        assertThat(assets.findByObjectKeyAndUserId(sharedKey, userId))
                .map(Asset::id)
                .contains(mine.id());
        assertThat(assets.findByIdAndUserId(mine.id(), stranger)).isEmpty();
    }

    /** 크기 칸은 {@code BIGINT}다. 0과 상한이 그대로 돌아와야 한도 검사가 저장 전후로 같은 값을 본다. */
    @Test
    void roundTripsTheSmallestAndLargestSizeTheColumnHolds() {
        Asset zero = save(sized(userId, 0L));
        Asset huge = save(sized(userId, Long.MAX_VALUE));

        assertThat(assets.findByIdAndUserId(zero.id(), userId).orElseThrow().sizeBytes())
                .isZero();
        assertThat(assets.findByIdAndUserId(huge.id(), userId).orElseThrow().sizeBytes())
                .isEqualTo(Long.MAX_VALUE);
    }

    /**
     * 업로드 완료 통보는 <b>같은 행을 뒤집는 것</b>이지 새 행을 만드는 것이 아니다. 한 자산이 두 줄이
     * 되면 키로 찾는 질의가 어느 줄을 돌려줄지 알 수 없게 된다.
     */
    @Test
    void flipsTheSameRowInsteadOfAddingASecondOne() {
        Asset pending = save(
                Asset.pending(UUID.randomUUID(), userId, AssetType.IMAGE, userId + "/one.jpg", "image/jpeg", 1024));

        save(pending.markUploaded());

        assertThat(assets.findAllByIdInAndUserId(List.of(pending.id()), userId))
                .singleElement()
                .satisfies(found -> assertThat(found.status()).isEqualTo(AssetStatus.UPLOADED));
        assertThat(assets.findByObjectKeyAndUserId(pending.objectKey(), userId)).isPresent();
    }

    /**
     * 객체 키 칸은 1024자다. 경계에 딱 맞는 키는 들어가고, 한 자 넘으면 <b>잘리는 것이 아니라
     * 거절된다</b> — 잘린 키로 저장되면 그 키로는 영영 객체를 찾지 못한다.
     */
    @Test
    void refusesAnObjectKeyOneCharacterOverTheColumn() {
        String atTheLimit = "k".repeat(1024);
        Asset saved = save(withObjectKey(userId, atTheLimit));

        assertThat(assets.findByObjectKeyAndUserId(atTheLimit, userId))
                .map(Asset::id)
                .contains(saved.id());
        assertThatThrownBy(() -> save(withObjectKey(userId, "k".repeat(1025))))
                .hasStackTraceContaining("character varying(1024)");
    }

    private Asset save(Asset asset) {
        Asset saved = assets.save(asset);
        entityManager.flush();
        entityManager.clear();
        return saved;
    }

    private static Asset uploaded(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded();
    }

    private static Asset withObjectKey(UUID ownerId, String objectKey) {
        return Asset.pending(UUID.randomUUID(), ownerId, AssetType.IMAGE, objectKey, "image/jpeg", 2048)
                .markUploaded();
    }

    private static Asset sized(UUID ownerId, long sizeBytes) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", sizeBytes);
    }

    /**
     * {@code isReferenced}가 보는 칸이 스키마에서 자산을 가리키는 외래 키 전부와 같아야 한다. 새 표가 자산을 가리키는데 여기를 고치지
     * 않으면, 프로필 사진을 바꿀 때 그 표의 사진이 함께 지워진다.
     */
    @Test
    void checksEveryForeignKeyThatPointsAtAssets() {
        @SuppressWarnings("unchecked")
        List<String> columns = entityManager
                .createNativeQuery(
                        """
                        SELECT c.conrelid::regclass::text || '.' || a.attname
                          FROM pg_constraint c
                          JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                         WHERE c.contype = 'f' AND c.confrelid = 'assets'::regclass
                         ORDER BY 1
                        """)
                .getResultList();

        assertThat(columns)
                .containsExactly(
                        "interpretation_assets.asset_id", "teams.image_asset_id", "users.profile_photo_asset_id");
    }

    @Test
    void seesAnAssetUsedAsAProfilePhotoAsReferenced() {
        Asset photo = save(uploaded(userId));
        Asset loose = save(uploaded(userId));
        entityManager
                .createNativeQuery("UPDATE users SET profile_photo_asset_id = :asset WHERE id = :id")
                .setParameter("asset", photo.id())
                .setParameter("id", userId)
                .executeUpdate();

        assertThat(assets.isReferenced(photo.id())).isTrue();
        assertThat(assets.isReferenced(loose.id())).isFalse();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}
