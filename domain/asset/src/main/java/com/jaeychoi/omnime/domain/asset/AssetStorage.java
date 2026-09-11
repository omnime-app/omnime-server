package com.jaeychoi.omnime.domain.asset;

import java.time.Duration;

public interface AssetStorage {

    /**
     * 클라이언트가 서버를 거치지 않고 직접 업로드할 수 있는 presigned PUT URL을 발급한다.
     *
     * <p>{@code maxSizeBytes}는 요청 조건에 포함돼 업로드 바이트 수를 서버가 강제하는 근거가 된다 —
     * 클라이언트 검증만으로는 막을 수 없다.
     */
    PresignedUpload presignedUpload(
            String objectKey, String mimeType, long maxSizeBytes, Duration ttl, AssetVisibility visibility);

    /**
     * 업로드가 끝난 객체를 읽을 수 있는 주소다. 네트워크 호출 없이 서명만 계산한다.
     *
     * <p>{@code PRIVATE}이면 <b>공개 주소가 아니다.</b> 정해진 시간이 지나면 만료된다. 수명은 어댑터가
     * 설정에서 받는다 — 도메인은 알 필요가 없고, 만료 시각은 결과가 들고 온다. {@code PUBLIC}이면
     * 만료 없는 영구 주소다.
     */
    PresignedRead presignedRead(String objectKey, AssetVisibility visibility);

    /**
     * 객체를 지운다. 발급과 달리 <b>저장소로 요청이 나간다.</b> 없는 객체를 지우는 것은 오류가 아니다 —
     * 업로드되지 않은 채 남은 자산이나 도중에 멈춘 정리를 다시 돌려도 되게 한다.
     */
    void delete(String objectKey, AssetVisibility visibility);
}
