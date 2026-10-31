package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.AssetVisibility;
import com.jaeychoi.omnime.domain.asset.DeleteAsset;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.account.ChangeProfilePhoto;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.ProfilePhotoAssets;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 내 프로필 사진의 HTTP 계약 — 공개 버킷에 올린 사진(PROFILE_PHOTO)의 객체 키로 넣으면 만료 없는 공개 주소가 실리고, 바꾸면 옛
 * 사진이 공개 버킷에서 지워지고, 지우면 204. 남의 사진·비공개 사진(IMAGE)·사진이 아닌 자산은 404. 규칙 자체는
 * {@code ChangeProfilePhotoTest}가 본다.
 */
class MeProfilePhotoTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final StubAssetStorage storage = new StubAssetStorage();
    private final GetAssetReadUrl readUrls = new GetAssetReadUrl(assets, storage, new InMemoryAssetReadUrlCache());
    private final DeleteAsset deleteAsset = new DeleteAsset(assets, storage);
    private final User me = register("재용", "kakao-sub-1");

    /** {@code DomainConfig}의 {@code AssetProfilePhotos}와 같은 규칙 — 내가 올린 PROFILE_PHOTO만. */
    private final ProfilePhotoAssets photoAssets = new ProfilePhotoAssets() {
        @Override
        public Optional<UUID> imageOf(UUID userId, String objectKey) {
            return assets.findByObjectKeyAndUserId(objectKey, userId)
                    .filter(asset -> asset.type() == AssetType.PROFILE_PHOTO)
                    .map(Asset::id);
        }

        @Override
        public void delete(UUID userId, UUID assetId) {
            deleteAsset.delete(userId, assetId);
        }
    };

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    new GetUserProfile(users),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    new ChangeProfilePhoto(users, photoAssets),
                    new PeoplePhotos(users, readUrls),
                    TestGuards.allowing(),
                    null,
                    new ShiftBatchLimit(62)))
            .setCustomArgumentResolvers(new FixedAccessToken(me.id(), Instant.parse("2026-10-05T00:00:00Z")))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void setsReplacesAndClearsMyPhotoDeletingTheOldOne() throws Exception {
        Asset first = assets.save(upload(me.id(), AssetType.PROFILE_PHOTO));
        Asset second = assets.save(upload(me.id(), AssetType.PROFILE_PHOTO));

        mockMvc.perform(get("/v1/me")).andExpect(jsonPath("$.profilePhotoUrl").doesNotExist());
        mockMvc.perform(putPhoto(first.objectKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("재용"))
                .andExpect(jsonPath("$.profilePhotoUrl").value(publicUrlOf(first)))
                .andExpect(jsonPath("$.profilePhotoUrlExpiresAt").doesNotExist());
        mockMvc.perform(get("/v1/me")).andExpect(jsonPath("$.profilePhotoUrl").value(publicUrlOf(first)));

        mockMvc.perform(putPhoto(second.objectKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profilePhotoUrl").value(publicUrlOf(second)));

        assertThat(storage.deletedObjectKeys()).containsExactly(first.objectKey());
        assertThat(storage.deletedFrom(first.objectKey())).as("공개 버킷에서 지운다").isEqualTo(AssetVisibility.PUBLIC);
        assertThat(assets.findById(first.id())).isEmpty();

        mockMvc.perform(delete("/v1/me/profile-photo")).andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/me")).andExpect(jsonPath("$.profilePhotoUrl").doesNotExist());
        assertThat(storage.deletedObjectKeys()).containsExactly(first.objectKey(), second.objectKey());
        mockMvc.perform(delete("/v1/me/profile-photo")).andExpect(status().isNoContent());
    }

    /** 옛 사진을 다른 자리가 아직 가리키면 프로필에서만 빠지고 파일은 남는다. */
    @Test
    void replacingKeepsTheOldPhotoWhenSomethingElseStillUsesIt() throws Exception {
        Asset teamImage = assets.save(upload(me.id(), AssetType.PROFILE_PHOTO));
        Asset next = assets.save(upload(me.id(), AssetType.PROFILE_PHOTO));
        mockMvc.perform(putPhoto(teamImage.objectKey())).andExpect(status().isOk());
        assets.markReferenced(teamImage.id());

        mockMvc.perform(putPhoto(next.objectKey())).andExpect(status().isOk());
        mockMvc.perform(delete("/v1/me/profile-photo")).andExpect(status().isNoContent());

        assertThat(assets.findById(teamImage.id())).isPresent();
        assertThat(storage.deletedObjectKeys()).containsExactly(next.objectKey());
    }

    @Test
    void refusesSomeoneElsesPhotoAPrivateImageAndAnAssetThatIsNotAPhoto() throws Exception {
        Asset theirs = assets.save(upload(UUID.randomUUID(), AssetType.PROFILE_PHOTO));
        Asset screenshot = assets.save(upload(me.id(), AssetType.IMAGE));
        Asset document = assets.save(upload(me.id(), AssetType.DOCUMENT));

        mockMvc.perform(putPhoto(theirs.objectKey())).andExpect(status().isNotFound());
        mockMvc.perform(putPhoto(screenshot.objectKey())).andExpect(status().isNotFound());
        mockMvc.perform(putPhoto(document.objectKey())).andExpect(status().isNotFound());
        mockMvc.perform(putPhoto("   ")).andExpect(status().isBadRequest());

        assertThat(users.findById(me.id()).orElseThrow().profilePhotoAssetId()).isNull();
        assertThat(storage.deletedObjectKeys()).isEmpty();
    }

    private static MockHttpServletRequestBuilder putPhoto(String objectKey) {
        return put("/v1/me/profile-photo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"objectKey\":\"" + objectKey + "\"}");
    }

    private static String publicUrlOf(Asset asset) {
        return StubAssetStorage.PUBLIC_BASE_URL + "/" + asset.objectKey();
    }

    private static Asset upload(UUID ownerId, AssetType type) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, type, ownerId + "/" + id + ".bin", "image/jpeg", 2048)
                .markUploaded();
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(
                user, SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false)));
    }
}
