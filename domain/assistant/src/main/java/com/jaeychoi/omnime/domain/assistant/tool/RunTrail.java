package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 실행 한 번이 만든 것(제안 등). 도구가 적고, 실행이 끝나면 부른 쪽이 읽어 앱에 알린다. 맡긴 에이전트도 같은 것에 적는다.
 */
public final class RunTrail {
    public record Produced(EntityKind kind, UUID id) {}

    private final List<Produced> produced = new ArrayList<>();

    public synchronized void produced(EntityKind kind, UUID id) {
        produced.add(new Produced(kind, id));
    }

    public synchronized List<Produced> all() {
        return List.copyOf(produced);
    }

    public List<UUID> idsOf(EntityKind kind) {
        return all().stream()
                .filter(item -> item.kind().equals(kind))
                .map(Produced::id)
                .toList();
    }
}
