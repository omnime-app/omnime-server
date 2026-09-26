package com.jaeychoi.omnime.domain.category;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class InMemorySharedCategoryColors implements SharedCategoryColors {

    private final Map<UUID, String> colors = new HashMap<>();

    @Override
    public Optional<String> colorOf(UUID userId) {
        return Optional.ofNullable(colors.get(userId));
    }

    @Override
    public void save(UUID userId, String color) {
        colors.put(userId, color);
    }
}
