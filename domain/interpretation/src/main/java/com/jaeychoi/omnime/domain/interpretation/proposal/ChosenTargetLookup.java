package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 사용자가 <b>직접 고른</b> 일정이 대상이 될 수 있는지. 서버가 내민 후보 밖에서 고를 수 있게 되면서 생긴
 * 자리다 — 후보는 이미 이 사용자의 일정으로만 추려져 있었지만, 검색에서 고른 id는 무엇이든 실려 올 수 있다.
 *
 * <p>일정·카테고리를 이 모듈이 알면 안 되므로 포트로 둔다. {@code app:api}가 채운다.
 */
public interface ChosenTargetLookup {

    /**
     * 키는 그 사용자의 일정과 편집자로 함께하는 일정 중 찾은 것뿐이다. <b>없는 일정과 고칠 수 없는 남의 일정은 키가 없다</b> — 둘을 가르면 남의
     * 일정이 있는지를 알려 주게 된다. 한 번에 읽는다: 여러 개를 고른 수락이 일정마다 질의를 내지 않게.
     */
    Map<UUID, ChosenTarget> findAll(UUID userId, Collection<UUID> scheduleIds);

    /**
     * @param writable 사용자 경로에서 고칠 수 있는지. 외부 캘린더에서 가져온 일정은 원본이 이기므로 아니다
     * @param todo 성격이 할 일(TODO)인 카테고리에 있는지(함께하는 일정은 소유자 종류). 하위 작업은 그 성격에서만 보인다
     * @param shared 편집자로 함께하는 남의 일정인지. 고칠 수는 있지만 지우기는 소유자만이다
     */
    record ChosenTarget(boolean writable, boolean todo, boolean shared) {}
}
