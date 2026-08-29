package com.jaeychoi.omnime.domain.asset;

public enum AssetStatus {
    /** presigned URL만 발급된 상태다. 클라이언트가 실제로 업로드했는지는 아직 모른다. */
    PENDING,
    /** 클라이언트가 업로드 완료를 통보해서 확정된 상태다. */
    UPLOADED
}
