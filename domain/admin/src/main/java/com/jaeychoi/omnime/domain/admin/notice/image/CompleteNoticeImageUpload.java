package com.jaeychoi.omnime.domain.admin.notice.image;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 다 올렸다는 알림. 저장소에 정말 있는지는 묻지 않는다 — 프로필 사진과 같은 정책이다. 올리지 않고 알렸다면 본문의 사진이 빈칸으로
 * 보이고, 그 사진은 쓴 관리자 화면에서 먼저 깨져 보인다.
 */
@RequiredArgsConstructor
public class CompleteNoticeImageUpload {

    private final NoticeImageRepository images;

    public NoticeImage complete(UUID imageId) {
        return images.markUploaded(imageId).orElseThrow(() -> new NoticeImageNotFoundException(imageId));
    }
}
