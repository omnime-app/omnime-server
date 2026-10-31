package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.Optional;

/**
 * 항목 목록({@link ToolParamType#OBJECT_LIST})의 항목 하나. 관문이 칸 모양을 항목마다 따로 검사했다 — 맞으면 {@code input}이 있고, 어긋났으면
 * 비어 있고 {@code problem}에 모델에게 돌려줄 까닭이 있다. 한 항목이 어긋나도 나머지는 그대로 쓴다.
 *
 * @param position 모델이 보낸 목록에서의 차례(1부터)
 */
public record ToolItem(int position, Optional<ToolInput> input, String problem) {
    public ToolItem {
        Objects.requireNonNull(input, "input");
        problem = problem == null ? "" : problem;
        if (input.isPresent() == !problem.isEmpty()) {
            throw new IllegalArgumentException("an item is either valid or has a problem");
        }
    }

    static ToolItem valid(int position, ToolInput input) {
        return new ToolItem(position, Optional.of(input), "");
    }

    static ToolItem invalid(int position, String problem) {
        return new ToolItem(position, Optional.empty(), problem);
    }
}
