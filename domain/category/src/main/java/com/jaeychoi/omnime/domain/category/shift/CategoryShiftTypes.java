package com.jaeychoi.omnime.domain.category.shift;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 근무 종류의 근무 시간대({@code shift_types}의 개인 근무 줄). 차례(sort_order)대로, 살아 있는 줄만 돌려준다.
 *
 * <p>시간대를 지우면 지움 표시만 한다 — 그 시간대로 넣은 근무가 계속 가리킨다. 값을 고치면 바뀌기 직전 값이 이력으로 가고 revision이 오른다
 * (재설계 4-1). 지운 시간대의 id가 다시 오면 지움 표시를 푼다.
 */
public interface CategoryShiftTypes {

    List<CategoryShiftType> findByCategoryId(UUID categoryId);

    /** 그 종류에 있었던 시간대 id — 지운 것까지. 저장할 때 "이 종류의 시간대인가"를 이것으로 본다(지운 것을 되살릴 수 있게). */
    Set<UUID> knownIds(UUID categoryId);

    /** 종류마다의 시간대. 시간대가 없는 종류는 빠진다. */
    Map<UUID, List<CategoryShiftType>> findByCategoryIds(Collection<UUID> categoryIds);

    /**
     * 그 종류의 시간대를 이 목록으로 바꾼다 — 줄마다 견주어 값이 바뀐 줄만 직전 값을 이력에 남기고 revision을 올리고, 없는 id는 넣고,
     * 목록에 없는 살아 있는 줄은 지움 표시하고, 지운 줄의 id가 다시 오면 표시를 푼다. 한 트랜잭션이고 종류 행을 잠가 같은 종류를 동시에
     * 바꾸는 두 요청이 섞이지 않는다. 목록의 차례가 저장 차례다(차례만 바뀐 줄은 revision이 그대로다).
     *
     * @return 저장된 목록(차례대로)
     */
    List<CategoryShiftType> replace(UUID categoryId, List<CategoryShiftType> shiftTypes);
}
