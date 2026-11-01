package com.jaeychoi.omnime.domain.admin.snapshot;

/**
 * 상태판의 프로세스 값 — 수집한 인스턴스 자기 프로세스 안의 지표 레지스트리에서만 읽는다(바깥 호출 없음). 여러 대가 떠 있으면 그 회차에 잠금을 잡은 한
 * 대의 값이다. 없는 지표는 null로 둔다.
 */
public interface OpsProcessReadings {

    OpsSnapshot.ProcessReadings read();
}
