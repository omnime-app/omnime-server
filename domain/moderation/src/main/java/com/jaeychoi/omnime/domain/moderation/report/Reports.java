package com.jaeychoi.omnime.domain.moderation.report;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** 신고 표({@code reports}). 처리는 운영 콘솔의 것이라 여기는 넣고 찾기만 한다. */
public interface Reports {

    void add(Report report);

    /** 이 사람이 이 대상을 {@code since} 뒤에 신고해 아직 처리를 기다리는 가장 이른 줄. 처리한 줄은 보지 않는다. */
    Optional<Report> earliestSince(UUID reporterId, ReportTargetType type, UUID targetId, Instant since);
}
