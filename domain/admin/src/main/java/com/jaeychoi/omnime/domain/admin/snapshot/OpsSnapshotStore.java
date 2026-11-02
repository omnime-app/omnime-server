package com.jaeychoi.omnime.domain.admin.snapshot;

import java.util.Optional;

/**
 * 마지막 스냅샷 한 장. 모든 인스턴스가 같은 값을 내도록 공유 저장소(Redis 키 하나)에 둔다. 수명이 짧아(60초) 수집기가 멈추면 비고, 콘솔은 그것으로
 * "값이 오래됐다"를 안다.
 */
public interface OpsSnapshotStore {

    void putLatest(OpsSnapshot snapshot);

    Optional<OpsSnapshot> latest();
}
