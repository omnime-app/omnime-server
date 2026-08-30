package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.PresignedRead;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;

/**
 * 해석에 들어갈 이미지를 객체 키에서 푸는 자리. {@code domain:interpretation}과 {@code domain:asset}을
 * 엮는 유일한 지점이라 규칙이 여기 있다.
 *
 * <p>객체 키는 <b>클라이언트가 요청 본문에 적어 보내는 문자열</b>이다. 예전에는 그것을 그대로 서명해
 * AI에 넘겨서, 남의 키를 적어 보내면 그 사진이 해석되고 내용이 제안으로 되돌아왔다. 자산 행을 거치는
 * 것이 그 구멍을 막고, 덤으로 자산 id를 얻어 제안의 근거로 남긴다.
 */
class InterpretationImageResolverTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final FakeAssets assets = new FakeAssets();
    private final InterpretationImageResolver resolver =
            new DomainConfig().interpretationImageResolver(assets, new StubStorage());

    @Test
    void resolvesEachObjectKeyIntoASignedUrlAndTheAssetItCameFrom() {
        Asset first = assets.save(image(USER_ID));
        Asset second = assets.save(image(USER_ID));

        List<InterpretationImage> images = resolver.resolve(USER_ID, List.of(first.objectKey(), second.objectKey()));

        assertThat(images)
                .extracting(InterpretationImage::assetId)
                .as("순서는 사용자가 고른 순서다")
                .containsExactly(first.id(), second.id());
        assertThat(images.getFirst().url().toString()).contains(first.objectKey());
    }

    /**
     * 남의 객체 키를 적어 보낸 요청이다. 통과시키면 그 사진이 해석돼 내용이 요청한 사람에게 돌아간다 —
     * 잡은 실패하고 아무것도 만들어지지 않아야 한다.
     */
    @Test
    void refusesAnObjectKeyThatBelongsToSomeoneElse() {
        Asset strangers = assets.save(image(UUID.randomUUID()));

        assertThatThrownBy(() -> resolver.resolve(USER_ID, List.of(strangers.objectKey())))
                .isInstanceOf(AssetNotFoundException.class)
                .as("키 자체를 메시지에 담지 않는다. 어느 키가 실재하는지 떠보는 실마리가 된다")
                .hasMessageNotContaining(strangers.objectKey());
    }

    @Test
    void refusesAnObjectKeyThatDoesNotExist() {
        assertThatThrownBy(() -> resolver.resolve(USER_ID, List.of("../../etc/passwd")))
                .isInstanceOf(AssetNotFoundException.class);
    }

    private static Asset image(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048);
    }

    private static final class FakeAssets implements AssetRepository {

        private final Map<UUID, Asset> stored = new LinkedHashMap<>();

        @Override
        public Asset save(Asset asset) {
            stored.put(asset.id(), asset);
            return asset;
        }

        @Override
        public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(stored.get(id))
                    .filter(asset -> asset.ownerId().equals(userId));
        }

        @Override
        public Optional<Asset> findByObjectKeyAndUserId(String objectKey, UUID userId) {
            return stored.values().stream()
                    .filter(asset -> asset.objectKey().equals(objectKey)
                            && asset.ownerId().equals(userId))
                    .findFirst();
        }

        @Override
        public List<Asset> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class StubStorage implements AssetStorage {

        @Override
        public PresignedUpload presignedUpload(
                String objectKey, String mimeType, long maxSizeBytes, Duration ttl, AssetVisibility visibility) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PresignedRead presignedRead(String objectKey, AssetVisibility visibility) {
            return new PresignedRead(
                    URI.create("https://signed.example/" + objectKey),
                    Instant.now().plus(Duration.ofHours(24)));
        }
    }
}
