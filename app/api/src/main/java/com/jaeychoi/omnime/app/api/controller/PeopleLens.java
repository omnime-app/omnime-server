package com.jaeychoi.omnime.app.api.controller;

import java.util.Set;
import java.util.UUID;

/**
 * 한 사람이 보는 사람 줄의 차단 가림(기획 2026-10-08 P4·S3·S6·T3·M3). 사람 수는 실제대로 두고 이름·사진만 뺀다.
 *
 * <ul>
 *   <li><b>내가 차단한 사람</b> — 줄은 남고 {@code blocked: true}, 이름·사진은 비어 있다. 앱이 앞으로의 일정에서는 "외 N명"으로 묶고,
 *       지난 일정에서는 "차단한 사용자"로 쓴다.
 *   <li><b>나를 차단한 사람</b> — 줄은 남고 이름·사진만 비어 있다. {@code blocked}는 거짓이다 — 차단당한 사실을 드러내지 않는다(P5).
 *       앱에는 탈퇴해 이름이 없는 사람과 같게 보인다("알 수 없는 사용자").
 * </ul>
 *
 * @param blockedByViewer 보는 사람이 차단한 사람
 * @param hidden 이름·사진을 뺄 사람 — 어느 쪽으로든 차단 관계
 */
record PeopleLens(Set<UUID> blockedByViewer, Set<UUID> hidden) {

    static final PeopleLens NONE = new PeopleLens(Set.of(), Set.of());

    PeopleLens {
        blockedByViewer = Set.copyOf(blockedByViewer);
        hidden = Set.copyOf(hidden);
    }

    boolean blocked(UUID userId) {
        return userId != null && blockedByViewer.contains(userId);
    }

    String name(UUID userId, String name) {
        return userId != null && hidden.contains(userId) ? null : name;
    }

    String photo(UUID userId, String photoUrl) {
        return userId != null && hidden.contains(userId) ? null : photoUrl;
    }
}
