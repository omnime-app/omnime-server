package com.jaeychoi.omnime.domain.admin.activity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 한 사람의 활동을 새것부터. 뜻은 {@link ActivityKind}·{@link ActivityRecord}에 있다. */
public interface ActivityTimelineRepository {

    /** 탈퇴하지 않은 회원인지. 회원 상세와 같이 탈퇴한 회원은 없는 것으로 본다. */
    boolean userExists(UUID userId);

    /**
     * {@code before}보다 앞(시각이 이르거나, 같으면 열쇠가 작은) 활동을 {@code limit}개까지, 시각·열쇠 내림차순으로. 비어 있으면
     * 가장 새것부터다.
     */
    List<ActivityRecord> findBefore(UUID userId, Optional<Position> before, int limit);

    /** 목록 안의 자리. 커서가 이것을 싣는다. */
    record Position(Instant at, String key) {}
}
