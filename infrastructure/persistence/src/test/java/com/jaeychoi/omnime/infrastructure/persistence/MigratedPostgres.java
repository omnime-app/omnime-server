package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 경계 테스트가 띄우는 Postgres 한 대. 컨테이너와 그 접속 정보를 한 타입이 함께 들고 있어서, 테스트는
 * 자기가 확인하려는 것만 적으면 된다. 마이그레이션 위치와 {@code ddl-auto}가 여기 있는 이유도 같다 —
 * 스키마를 어떻게 세우는지는 개별 테스트의 관심사가 아니라 이 컨테이너의 성질이다.
 *
 * <p><b>테스트 클래스마다 한 대씩 띄운다.</b> 한 대를 여러 클래스가 나눠 쓰면
 * {@code @Transactional(NOT_SUPPORTED)}로 도는 테스트들이 커밋한 행이 서로에게 새어 든다 — 사용자를
 * 가리지 않고 "전부"를 보는 스윕 질의가 바로 그것에 걸린다. 그래서 이 타입은 컨테이너를 공유하지
 * 않고 준비 절차만 한곳에 모은다.
 */
public final class MigratedPostgres extends PostgreSQLContainer<MigratedPostgres> {

    public MigratedPostgres() {
        super(PostgresImage.NAME);
    }

    /** 이 컨테이너를 가리키도록 데이터 원본과 마이그레이션 설정을 등록한다. */
    public void describeTo(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", this::getJdbcUrl);
        registry.add("spring.datasource.username", this::getUsername);
        registry.add("spring.datasource.password", this::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }
}
