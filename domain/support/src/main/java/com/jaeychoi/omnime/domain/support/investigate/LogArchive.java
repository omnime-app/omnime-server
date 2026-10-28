package com.jaeychoi.omnime.domain.support.investigate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 서버 기록 읽기. <b>범위를 받아서만 읽는다</b> — 한 사용자, 정해진 시간 창, 줄 수 상한. 다른 사람의 줄은 오지 않는다. 글은 아직 가리지
 * 않았다(쓰는 쪽이 가린다).
 */
public interface LogArchive {

    List<LogLine> read(UUID userId, Instant from, Instant to, int maxLines);

    /** @param text 메시지와 그 뒤의 스택 몇 줄 */
    record LogLine(Instant at, String level, String requestId, String text) {}
}
