package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * 관리자가 한도를 초기화한 기록. <b>잡 행을 지우지 않는다</b> — 잡은 과금 이력이자 품질 지표의 원천이라,
 * 지우면 초기화와 함께 그 둘이 사라진다. 대신 "이 시각부터 다시 센다"만 남긴다.
 */
public interface QuotaResetRepository {

    /** 가장 최근에 초기화한 시각. 한 번도 없었으면 빈 값이다. */
    Optional<Instant> latestResetAt(UUID userId);

    /** 초기화를 남긴다. 회원이 없거나 탈퇴했으면 아무것도 쓰지 않고 {@code false}다. */
    boolean record(UUID userId, UUID adminId, Instant resetAt);
}
