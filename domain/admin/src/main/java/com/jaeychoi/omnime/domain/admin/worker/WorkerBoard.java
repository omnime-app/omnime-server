package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;
import java.util.List;

/**
 * 운영 상태판의 워커 표.
 *
 * @param readAt 서버가 표를 읽은 때. 하트비트가 얼마나 묵었는지는 이 시각과 비교한다(관리자 기기 시계가 아니라)
 * @param workers 이 서버가 아는 워커 먼저(정기 작업 → 상주 워커, 이름 차례), 그 뒤에 지금은 없는 워커의 옛 줄
 */
public record WorkerBoard(Instant readAt, List<WorkerStatus> workers) {}
