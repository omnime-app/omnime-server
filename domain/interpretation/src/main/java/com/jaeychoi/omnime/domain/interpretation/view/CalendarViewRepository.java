package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** 요청(잡)마다 남는 보기의 답. 요청 하나에 하나이고, 요청이 지워지면 함께 지워진다. */
public interface CalendarViewRepository {

    /**
     * 이 요청의 답을 남긴다. <b>이미 있으면 갈아 끼운다</b> — 답을 남긴 뒤 잡을 끝내지 못해 다시 돈 시도는 새로 찾은 답을 남긴다.
     */
    void save(UUID jobId, CalendarViewAnswer answer);

    /** 이 요청이 달력에 물은 말에 답을 남겼는지. 답을 풀지 않고 있는지만 본다. */
    boolean answered(UUID jobId);

    /** 요청 여럿의 답을 <b>한 번에</b>. 답이 없는 요청은 키가 없다. */
    Map<UUID, CalendarViewAnswer> findByJobIds(Collection<UUID> jobIds);
}
