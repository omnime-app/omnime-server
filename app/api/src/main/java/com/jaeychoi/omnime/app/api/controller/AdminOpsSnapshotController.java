package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Instant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminOpsSnapshotApiSpec;
import com.jaeychoi.omnime.domain.admin.snapshot.GetOpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.GetOpsTrend;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsTrend;

import lombok.RequiredArgsConstructor;

/**
 * 운영 상태판(관리 콘솔 개편 4절·5-1). 수집기가 만들어 둔 것만 읽는다 — 이 끝점이 Redis·DB 큐 표를 직접 세지 않는다. {@code VIEWER} 이상
 * ({@link AdminRoleInterceptor} 기본값).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/ops")
public class AdminOpsSnapshotController implements AdminOpsSnapshotApiSpec {

    private final GetOpsSnapshot getOpsSnapshot;
    private final GetOpsTrend getOpsTrend;
    private final Clock clock;

    @Override
    @GetMapping("/snapshot")
    public SnapshotResponse snapshot() {
        return new SnapshotResponse(clock.instant(), getOpsSnapshot.latest().orElse(null));
    }

    @Override
    @GetMapping("/snapshot/trend")
    public OpsTrend trend() {
        return getOpsTrend.last24Hours();
    }

    /**
     * @param now 서버가 답한 때. 콘솔은 {@code now - snapshot.capturedAt}으로 "몇 초 전 값"을 그린다
     * @param snapshot 마지막 한 장. 수집기가 수명(75초) 넘게 쓰지 않았으면 null — 콘솔은 "오래된 값"으로 그린다
     */
    public record SnapshotResponse(Instant now, OpsSnapshot snapshot) {}
}
