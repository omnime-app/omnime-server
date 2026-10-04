package com.jaeychoi.omnime.domain.user.account;

import java.util.Objects;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 내 프로필 사진을 넣고, 바꾸고, 뺀다. 사진은 하나만 둔다 — <b>바꾸거나 빼면 옛 사진은 저장소에서 지운다</b>(기획 2026-10-04).
 *
 * <p><b>새 사진을 저장한 뒤에 옛 사진을 지운다.</b> 거꾸로 하면 저장이 실패했을 때 사진이 지워진 자산을 가리킨 채 남는다. 지우기가
 * 실패해도 바꾸기는 성공으로 답한다 — 사용자가 고른 사진은 이미 저장됐고, 남은 옛 파일은 계정을 지울 때 함께 지워진다.
 *
 * <p>지금 쓰는 사진을 다시 고르면 아무것도 지우지 않는다. 그대로 지웠다가는 방금 고른 사진이 사라진다.
 */
@Slf4j
@RequiredArgsConstructor
public class ChangeProfilePhoto {

    private final UserRepository users;
    private final ProfilePhotoAssets photos;

    /** @throws ProfilePhotoNotFoundException 내 사진이 아니거나 없다(404) */
    public UserProfile change(UUID userId, String objectKey) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        UUID photo = photos.imageOf(userId, objectKey).orElseThrow(ProfilePhotoNotFoundException::new);
        User changed = replace(user, photo);
        return UserProfile.of(changed, users.findIdentityByUserId(userId).orElse(null));
    }

    /** 사진이 없으면 아무 일도 하지 않는다. */
    public void clear(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        replace(user, null);
    }

    private User replace(User user, UUID photo) {
        UUID previous = user.profilePhotoAssetId();
        if (Objects.equals(previous, photo)) {
            return user;
        }
        User changed = users.save(user.withProfilePhoto(photo));
        if (previous != null) {
            discard(user.id(), previous);
        }
        return changed;
    }

    private void discard(UUID userId, UUID assetId) {
        try {
            photos.delete(userId, assetId);
        } catch (RuntimeException failure) {
            log.warn(
                    "previous profile photo was not deleted: userId={} assetId={} reason={}",
                    userId,
                    assetId,
                    failure.toString());
        }
    }
}
