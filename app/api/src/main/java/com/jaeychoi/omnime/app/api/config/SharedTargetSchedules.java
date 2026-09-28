package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 이 사람이 <b>편집자로</b> 함께하는 일정 — AI가 이름·때로 고칠 대상을 찾을 때 내 일정에 더한다. 보기 전용 공유와 가져온
 * 일정, 지운 일정은 들지 않는다. 사람마다 몇 개뿐이라 한 번에 읽고 조건은 부르는 쪽이 건다.
 */
interface SharedTargetSchedules {

    /** 함께하는 일정이 없는 자리(시험). */
    SharedTargetSchedules NONE = userId -> List.of();

    List<SharedTarget> editableBy(UUID userId);

    /**
     * @param seen 이 사람이 보는 모습 — 가린 메모·장소는 비어 있고 종류도 비어 있다. {@code userId}는 소유자다
     * @param memoHidden 메모를 가렸는가. 가렸으면 뜻(벡터)으로 찾지 않는다 — 소유자의 벡터에 메모가 들어 있다
     * @param todo 소유자 종류의 성격이 할 일인가
     */
    record SharedTarget(Schedule seen, boolean memoHidden, boolean todo) {}
}
