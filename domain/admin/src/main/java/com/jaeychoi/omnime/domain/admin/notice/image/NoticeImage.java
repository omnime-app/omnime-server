package com.jaeychoi.omnime.domain.admin.notice.image;

import java.time.Instant;
import java.util.UUID;

/**
 * 공지에 넣는 사진 한 장. {@code noticeId}가 비면 아직 어느 공지에도 묶이지 않은 것이다.
 *
 * @param url 본문 마크다운에 적히는 공개 주소. 만료가 없다.
 */
public record NoticeImage(
        UUID id,
        UUID noticeId,
        String objectKey,
        String url,
        String mimeType,
        long sizeBytes,
        int width,
        int height,
        NoticeImageStatus status,
        UUID uploadedBy,
        Instant createdAt) {

    public boolean isUploaded() {
        return status == NoticeImageStatus.UPLOADED;
    }

    /** 이 공지에 넣을 수 있나. 다른 공지에 이미 묶인 사진은 안 된다 — 한쪽에서 빼면 다른 쪽 사진까지 지워진다. */
    public boolean canBeUsedBy(UUID targetNoticeId) {
        return isUploaded() && (noticeId == null || noticeId.equals(targetNoticeId));
    }
}
