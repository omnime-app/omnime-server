package com.jaeychoi.omnime.domain.category;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 테스트 전용 인메모리 구현. 삽입 순서를 시퀀스로 흉내내 실제 어댑터의 {@code (sortOrder, createdAt)}
 * 정렬을 재현한다.
 */
final class InMemoryScheduleCategoryRepository implements ScheduleCategoryRepository {

    private final Map<UUID, ScheduleCategory> stored = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> insertionOrder = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();

    final List<ReassignCall> reassignedCalls = new ArrayList<>();

    @Override
    public List<ScheduleCategory> findAllByUserId(UUID userId) {
        return stored.values().stream()
                .filter(category -> category.userId().equals(userId))
                .sorted(Comparator.comparing(ScheduleCategory::sortOrder)
                        .thenComparing(category -> insertionOrder.get(category.id())))
                .toList();
    }

    @Override
    public Optional<ScheduleCategory> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(category -> category.userId().equals(userId));
    }

    @Override
    public Optional<ScheduleCategory> findByUserIdAndBuiltInKey(UUID userId, BuiltInCategory builtInKey) {
        return stored.values().stream()
                .filter(category -> category.userId().equals(userId) && builtInKey.equals(category.builtInKey()))
                .findFirst();
    }

    @Override
    public boolean existsByUserIdAndName(UUID userId, String name) {
        return stored.values().stream()
                .anyMatch(category ->
                        category.userId().equals(userId) && category.name().equals(name));
    }

    @Override
    public long countByUserId(UUID userId) {
        return stored.values().stream()
                .filter(category -> category.userId().equals(userId))
                .count();
    }

    @Override
    public ScheduleCategory save(ScheduleCategory category) {
        insertionOrder.putIfAbsent(category.id(), sequence.getAndIncrement());
        stored.put(category.id(), category);
        return category;
    }

    @Override
    public void deleteById(UUID id) {
        stored.remove(id);
    }

    @Override
    public void reassignSchedules(UUID categoryId, UUID reassignToCategoryId) {
        reassignedCalls.add(new ReassignCall(categoryId, reassignToCategoryId));
    }

    record ReassignCall(UUID from, UUID to) {}
}
