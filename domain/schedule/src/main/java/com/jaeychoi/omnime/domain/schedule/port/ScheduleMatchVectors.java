package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchText;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;

/**
 * 일정마다 저장해 두는 <b>의미 벡터</b>. 날짜 없이 이름만 말한 변경·취소("PT 취소해줘")가 가까운 20건 밖의 일정을
 * 가리킬 때 그것을 찾는 데 쓴다.
 *
 * <p><b>벡터도 잠가서 둔다.</b> 제목을 잠가 두고 그 뜻을 평문 벡터로 남기면 잠근 의미가 반쯤 사라진다 — 벡터에서
 * 원문을 어느 정도 되살리는 방법이 알려져 있다. 그래서 DB가 벡터끼리 견주지 못하고(색인 없음), 사용자 한 사람의
 * 것을 꺼내 서버가 풀어서 잰다.
 *
 * <p><b>일정 행과 따로 둔다.</b> 다시 뜨는 일이 일정 애그리거트(버전)를 건드리면 안 된다. 제목·설명이 바뀌면
 * 저장소가 그 행을 지우고, 새로 뜨는 일은 커밋 뒤에({@link ScheduleTextChanges}) 또는 채우기 작업이 한다.
 *
 * <p>{@code model}은 벡터를 뜬 모델이다. 다른 모델의 벡터는 좌표계가 달라 견줄 수 없으므로 <b>없는 것으로</b> 읽는다.
 */
public interface ScheduleMatchVectors {

    /**
     * 대상이 될 수 있는 일정(살아 있고 가져온 것이 아닌)의 벡터를 {@code query.anchor}에 가까운 순으로
     * {@code query.limit}건. 기간은 보지 않는다 — 날짜를 말하지 않은 요청에 쓰는 조회다. 종일·종류 조건은 건다.
     * 장소는 잠긴 칸이라 걸지 않는다(부르는 쪽이 후보를 읽을 때 건다).
     */
    List<ScheduleMatchVector> findForTargets(UUID userId, ScheduleTargetQuery query, String model);

    /**
     * 그 일정들의 벡터(소유자와 상관없이). 대상이 될 수 없는 일정은 빠진다. 함께하는 일정을 뜻으로 찾을 때 쓴다 — 거름(종일·종류·
     * 가린 칸)은 부르는 쪽이 이미 걸었다.
     */
    List<ScheduleMatchVector> findForSchedules(Collection<UUID> scheduleIds, String model);

    /** 이 사용자의 이 일정들의 글. 없는 것·남의 것은 빠지고, {@link #findMissing}처럼 가져온 일정·지운 일정도 빠진다. */
    List<ScheduleMatchText> textsOf(UUID userId, Collection<UUID> scheduleIds);

    /**
     * 이 모델의 벡터가 없는 일정의 글을 id 순으로 {@code after} 다음부터. 채우기 작업이 쓴다. 가져온 일정은 대상이
     * 아니라 빼고, 지운 일정도 뺀다. 못 뜬 행이 앞을 막지 않게 이어 읽을 자리를 받는다.
     */
    List<ScheduleMatchText> findMissing(String model, UUID after, int limit);

    /**
     * 벡터를 저장한다. <b>일정이 {@code version} 그대로일 때만</b> — 뜨는 사이 제목이 바뀌었으면 옛 제목의 벡터를
     * 남기지 않는다. 저장했으면 참이다.
     */
    boolean store(UUID scheduleId, long version, String model, float[] vector);
}
