package com.jaeychoi.omnime.domain.admin.notice.image;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** 공개 주소는 {@link #BASE} 뒤에 키를 붙인 것이다. 지운 키를 차례대로 적어 둔다. */
public final class FakeNoticeImageStorage implements NoticeImageStorage {

    public static final String BASE = "https://cdn.test/";

    public final List<String> deleted = new ArrayList<>();
    public RuntimeException failDeleteWith;

    @Override
    public PresignedNoticeImageUpload presignUpload(String objectKey, String mimeType, long sizeBytes) {
        return new PresignedNoticeImageUpload(
                URI.create("https://upload.test/" + objectKey + "?size=" + sizeBytes),
                Instant.parse("2026-10-23T00:10:00Z"));
    }

    @Override
    public String publicUrl(String objectKey) {
        return BASE + objectKey;
    }

    @Override
    public void delete(String objectKey) {
        if (failDeleteWith != null) {
            throw failDeleteWith;
        }
        deleted.add(objectKey);
    }
}
