package com.jaeychoi.omnime.domain.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * presigned URL은 쥔 사람이 인증 없이 객체를 가져갈 수 있는 자격 증명이다. 그래서 이 유스케이스에서
 * 가장 중요한 것은 소유 확인이고, 그다음이 <b>같은 객체에 같은 주소</b>다.
 */
class GetAssetReadUrlTest {

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final InMemoryAssetReadUrlCache cache = new InMemoryAssetReadUrlCache();
    private final GetAssetReadUrl getAssetReadUrl = new GetAssetReadUrl(assets, storage, cache);

    private final UUID owner = UUID.randomUUID();

    /** 모임 사진처럼 볼 자격을 부르는 쪽이 이미 가린 자리. 지워진 자산은 실패가 아니라 없음이다. */
    @Test
    void handsOutTheUrlWithoutTheOwnerCheckAndNothingForADeletedAsset() {
        Asset asset = assets.save(uploaded(owner));

        assertThat(getAssetReadUrl.byIdWithoutOwnerCheck(asset.id()))
                .hasValueSatisfying(
                        readUrl -> assertThat(readUrl.url().toString()).contains(asset.objectKey()));
        assertThat(getAssetReadUrl.byIdWithoutOwnerCheck(UUID.randomUUID())).isEmpty();
    }

    @Test
    void handsOutTheUrlWithTheMomentItDies() {
        Asset asset = assets.save(uploaded(owner));
        Instant before = Instant.now();

        AssetReadUrl readUrl = getAssetReadUrl.byIdForUser(owner, asset.id());

        assertThat(readUrl.assetId()).isEqualTo(asset.id());
        assertThat(readUrl.url().toString()).contains(asset.objectKey());
        assertThat(readUrl.expiresAt()).as("앱이 언제까지 이 주소를 들고 있어도 되는지 알아야 한다").isAfter(before);
    }

    /**
     * 매번 새 서명을 주면 주소가 매번 달라지고, 클라이언트의 이미지 캐시에는 늘 처음 보는 URL이라
     * 같은 사진을 볼 때마다 다시 내려받는다. 캐시가 지키는 것은 서명 비용이 아니라 주소의 안정성이다.
     */
    @Test
    void givesTheSameUrlForTheSameObjectWhileTheCacheWindowIsOpen() {
        Asset asset = assets.save(uploaded(owner));

        AssetReadUrl first = getAssetReadUrl.byIdForUser(owner, asset.id());
        AssetReadUrl second = getAssetReadUrl.byIdForUser(owner, asset.id());

        assertThat(second.url()).isEqualTo(first.url());
        assertThat(second.expiresAt()).isEqualTo(first.expiresAt());
        assertThat(storage.signatureCount()).as("두 번째 요청은 다시 서명하지 않는다").isEqualTo(1);
    }

    /** 창이 닫히면 새로 서명한다. 그래야 만료된 주소를 영원히 내주지 않는다. */
    @Test
    void signsAFreshUrlOnceTheCacheWindowHasClosed() {
        Asset asset = assets.save(uploaded(owner));
        AssetReadUrl first = getAssetReadUrl.byIdForUser(owner, asset.id());

        cache.expireEverything();
        AssetReadUrl afterExpiry = getAssetReadUrl.byIdForUser(owner, asset.id());

        assertThat(afterExpiry.url()).isNotEqualTo(first.url());
        assertThat(storage.signatureCount()).isEqualTo(2);
    }

    /**
     * <b>이 테스트가 이 기능의 보안 경계다.</b> 주소를 받은 사람은 만료 전까지 인증 없이 객체를
     * 가져갈 수 있으므로, 남의 자산에 대해 주소가 나가면 그 사진은 그대로 새어 나간 것이다. 403이
     * 아니라 404인 이유는 존재 여부까지 감추기 위해서다 — {@code CategoryNotFoundException}과 같은 선이다.
     */
    @Test
    void refusesToSignAnotherUsersAsset() {
        Asset asset = assets.save(uploaded(owner));
        UUID stranger = UUID.randomUUID();

        assertThatThrownBy(() -> getAssetReadUrl.byIdForUser(stranger, asset.id()))
                .isInstanceOf(AssetNotFoundException.class);
        assertThat(storage.signatureCount()).as("거절된 요청은 서명 자체를 만들지 않는다").isZero();
    }

    @Test
    void treatsAMissingAssetAsNotFound() {
        assertThatThrownBy(() -> getAssetReadUrl.byIdForUser(owner, UUID.randomUUID()))
                .isInstanceOf(AssetNotFoundException.class);
    }

    /**
     * 사람 목록의 프로필 사진처럼 한 응답에 사진이 여럿일 때. 자산 질의는 한 번이고, 공개 주소는 서명도 캐시도 거치지 않는다. 비공개
     * 자산은 소유자를 보지 않는 이 자리에서 주소가 나가면 안 되므로 빠지고, 없는 id도 빠진다.
     */
    @Test
    void handsOutPermanentUrlsOnlyForPublicAssets() {
        Asset photo = assets.save(profilePhoto(UUID.randomUUID()));
        Asset screenshot = assets.save(uploaded(owner));

        Map<UUID, URI> urls = getAssetReadUrl.publicUrlsOf(List.of(photo.id(), screenshot.id(), UUID.randomUUID()));

        assertThat(urls).containsOnlyKeys(photo.id());
        assertThat(urls.get(photo.id()).toString())
                .isEqualTo(StubAssetStorage.PUBLIC_BASE_URL + "/" + photo.objectKey());
        assertThat(storage.signatureCount()).as("공개 주소는 서명하지 않는다").isZero();
        assertThat(cache.find(photo.objectKey())).as("늘 같은 주소라 캐시에 담지 않는다").isEmpty();
        assertThat(assets.findAllByIdInCalls()).as("자산은 질의 한 번").isEqualTo(1);
    }

    @Test
    void looksNothingUpForAnEmptyList() {
        assertThat(getAssetReadUrl.publicUrlsOf(List.of())).isEmpty();
        assertThat(assets.findAllByIdInCalls()).isZero();
    }

    private static Asset profilePhoto(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(
                        id,
                        ownerId,
                        AssetType.PROFILE_PHOTO,
                        "public/" + ownerId + "/" + id + ".jpg",
                        "image/jpeg",
                        2048)
                .markUploaded();
    }

    private static Asset uploaded(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded();
    }
}
