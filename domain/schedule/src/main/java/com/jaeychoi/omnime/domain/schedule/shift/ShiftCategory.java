package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 내 근무 종류 하나와 그 시간대(차례대로).
 *
 * @param name 종류 이름 — 제목을 비워 넣은 근무의 제목이 된다
 */
public record ShiftCategory(UUID id, String name, List<ShiftTypeRef> types) {

    public ShiftCategory {
        types = List.copyOf(types);
    }

    public Optional<ShiftTypeRef> type(UUID typeId) {
        return types.stream().filter(type -> type.id().equals(typeId)).findFirst();
    }
}
