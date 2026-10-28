package com.jaeychoi.omnime.domain.support.reply;

import java.time.Instant;
import java.util.UUID;

/**
 * 신고한 사람에게 남긴 마지막 말. 앱이 "문의·신고함"에서 보이기 전까지는 남겨 두기만 한다(기획 Q9) — 알림은 지금처럼 "신고를 처리했어요."
 * 한 줄이다(잠금 화면에도 보이므로 본문을 싣지 않는다).
 */
@FunctionalInterface
public interface ReporterMessages {

    /** 신고 하나에 한 번. 이미 있으면 그대로 둔다. */
    void record(UUID reportId, String body, Instant at);
}
