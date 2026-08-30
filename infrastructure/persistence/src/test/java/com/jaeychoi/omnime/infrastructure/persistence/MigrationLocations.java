package com.jaeychoi.omnime.infrastructure.persistence;

/**
 * 마이그레이션 location은 {@code application-datasource.yml}과 테스트 양쪽에 적혀야 하므로 한 곳에
 * 모아 둔다. 폴더를 각각 적는 이유는 그쪽에 적어 뒀다 — {@code classpath:db/migration} 하나로 묶으면
 * Flyway가 기록하는 스크립트 이름이 바뀌어 이미 쌓인 이력과 어긋난다.
 */
final class MigrationLocations {

    private static final String LEGACY = "classpath:db/migration/legacy";
    private static final String CURRENT = "classpath:db/migration/2026";

    /** {@code Flyway.configure().locations(...)}가 받는 형태. */
    static String[] all() {
        return new String[] {LEGACY, CURRENT};
    }

    /** {@code spring.flyway.locations}가 받는 형태. */
    static String property() {
        return LEGACY + "," + CURRENT;
    }

    private MigrationLocations() {}
}
