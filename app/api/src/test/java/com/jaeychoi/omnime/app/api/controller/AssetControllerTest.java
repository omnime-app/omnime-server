package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStorage;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.CompleteAssetUpload;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.PresignedRead;
import com.jaeychoi.omnime.domain.asset.PresignedUpload;
import com.jaeychoi.omnime.domain.asset.RequestAssetUpload;

/**
 * 읽기 주소 발급의 HTTP 계약. <b>사용자는 토큰에서만 온다</b> — 경로에도 쿼리에도 사용자를 받는
 * 자리가 없어야 하고, 남의 자산을 물으면 403이 아니라 404여야 한다.
 */
class AssetControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID STRANGER_ID = UUID.randomUUID();

    private final FakeAssets assets = new FakeAssets();
    private final StubStorage storage = new StubStorage();

    private final AssetController controller = new AssetController(
            new RequestAssetUpload(assets, storage, Duration.ofMinutes(10)),
            new CompleteAssetUpload(assets, storage),
            new GetAssetReadUrl(assets, storage, new NoCache()));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void handsOutASignedUrlWithItsExpiryForTheCallersOwnAsset() throws Exception {
        Asset asset = assets.save(image(USER_ID));

        mockMvc.perform(get("/v1/assets/{id}/read-url", asset.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assetId").value(asset.id().toString()))
                .andExpect(jsonPath("$.url").value("https://signed.example/" + asset.objectKey()))
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    /**
     * <b>이 기능의 보안 경계다.</b> presigned URL은 쥔 사람이 인증 없이 객체를 가져갈 수 있는 자격
     * 증명이라, 남의 자산에 대해 주소가 나가면 그 사진은 그대로 새어 나간 것이다. 403이 아니라 404인
     * 이유는 {@code CategoryNotFoundException}과 같다 — 존재 여부까지 감춘다.
     */
    @Test
    void refusesToSignAnotherUsersAssetAndHidesThatItExists() throws Exception {
        Asset strangers = assets.save(image(STRANGER_ID));

        mockMvc.perform(get("/v1/assets/{id}/read-url", strangers.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.url").doesNotExist());
    }

    /** 없는 자산과 남의 자산이 같은 응답이어야 존재 여부가 감춰진다. */
    @Test
    void answersAMissingAssetTheSameWayAsAnotherUsersAsset() throws Exception {
        mockMvc.perform(get("/v1/assets/{id}/read-url", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private static Asset image(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded();
    }

    private record FixedAccessToken(UUID userId) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Jwt.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return Jwt.withTokenValue("access")
                    .header("alg", "HS256")
                    .subject(userId.toString())
                    .issuedAt(NOW)
                    .expiresAt(NOW.plus(Duration.ofMinutes(30)))
                    .build();
        }
    }

    /** 캐시 동작은 {@code GetAssetReadUrlTest}와 Redis 어댑터가 고정한다. 여기서는 지나가게만 둔다. */
    private static final class NoCache implements AssetReadUrlCache {

        @Override
        public Optional<PresignedRead> find(String objectKey) {
            return Optional.empty();
        }

        @Override
        public PresignedRead putIfAbsent(String objectKey, PresignedRead read) {
            return read;
        }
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
            throw new UnsupportedOperationException();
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
            return new PresignedUpload(URI.create("https://upload.example/" + objectKey), NOW.plus(ttl));
        }

        @Override
        public PresignedRead presignedRead(String objectKey, AssetVisibility visibility) {
            return new PresignedRead(URI.create("https://signed.example/" + objectKey), NOW.plus(Duration.ofHours(24)));
        }
    }
}
