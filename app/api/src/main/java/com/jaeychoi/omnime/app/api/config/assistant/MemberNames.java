package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 모델이 적은 이름을 사람 하나에 맞춘다 — 똑같으면(공백·대소문자·끝의 "씨"·"님" 무시) 그 사람, 없으면 그 말을 품은 사람이 딱 하나일 때
 * 그 사람. 둘 이상이거나 없으면 맞추지 않는다. 사람의 id는 모델에게 가지 않는다.
 */
final class MemberNames {
    private MemberNames() {}

    static Optional<UUID> match(String said, Map<UUID, String> people) {
        String wanted = normalized(said);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        List<UUID> same = people.entrySet().stream()
                .filter(person -> normalized(person.getValue()).equals(wanted))
                .map(Map.Entry::getKey)
                .toList();
        if (!same.isEmpty()) {
            return same.size() == 1 ? Optional.of(same.getFirst()) : Optional.empty();
        }
        List<UUID> containing = people.entrySet().stream()
                .filter(person -> normalized(person.getValue()).contains(wanted))
                .map(Map.Entry::getKey)
                .toList();
        return containing.size() == 1 ? Optional.of(containing.getFirst()) : Optional.empty();
    }

    private static String normalized(String name) {
        String plain = name == null ? "" : name.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return plain.length() > 1 && (plain.endsWith("님") || plain.endsWith("씨"))
                ? plain.substring(0, plain.length() - 1)
                : plain;
    }
}
