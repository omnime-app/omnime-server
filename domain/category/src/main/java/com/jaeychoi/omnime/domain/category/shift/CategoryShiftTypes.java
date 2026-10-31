package com.jaeychoi.omnime.domain.category.shift;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 근무 종류의 근무 시간대 표({@code category_shift_types}). 차례(sort_order)대로 돌려준다.
 *
 * <p>시간대를 지우면 행을 실제로 지운다 — 일정 데이터가 아니라 종류의 설정이다. 그 시간대로 넣은 근무는 시간대 id만 비고 복사해 둔
 * 약칭·이름·색은 남는다(외래 키 SET NULL).
 */
public interface CategoryShiftTypes {

    List<CategoryShiftType> findByCategoryId(UUID categoryId);

    /** 종류마다의 시간대. 시간대가 없는 종류는 빠진다. */
    Map<UUID, List<CategoryShiftType>> findByCategoryIds(Collection<UUID> categoryIds);

    /**
     * 그 종류의 시간대를 이 목록으로 바꾼다 — 있는 id는 고치고, 없는 id는 넣고, 목록에 없는 것은 지운다. 한 트랜잭션이고 종류 행을
     * 잠가 같은 종류를 동시에 바꾸는 두 요청이 섞이지 않는다. 목록의 차례가 저장 차례다.
     *
     * @return 저장된 목록(차례대로)
     */
    List<CategoryShiftType> replace(UUID categoryId, List<CategoryShiftType> shiftTypes);
}
