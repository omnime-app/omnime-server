package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Duration;

public interface AssetStorage {

    /**
     * 클라이언트가 서버를 거치지 않고 직접 업로드할 수 있는 presigned PUT URL을 발급한다.
     *
     * <p>{@code maxSizeBytes}는 요청 조건에 포함돼 업로드 바이트 수를 서버가 강제하는 근거가 된다 —
     * 클라이언트 검증만으로는 막을 수 없다.
     */
    PresignedUpload presignedUpload(String objectKey, String mimeType, long maxSizeBytes, Duration ttl);

    /** 업로드가 끝난 객체에 접근할 수 있는 URL이다. 네트워크 호출 없이 조합만 한다. */
    URI publicUrl(String objectKey);
}
