package com.jaeychoi.omnime.app.api.e2e;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 이 E2E가 쓰는 Postgres와 Redis 한 대씩. <b>손으로 만들어 둔 자원에 기대지 않는다</b> — 개발 기계의
 * 공유 컨테이너도, 미리 만들어 둔 데이터베이스도 CI에는 없고, 있다 해도 같은 기계에서 도는 다른
 * 작업과 같은 자리를 쓰게 된다.
 *
 * <p><b>두 시험 클래스가 한 벌을 나눠 쓴다.</b> 클래스마다 띄우면 컨테이너 넷이 뜨고 스프링
 * 컨텍스트도 둘이 된다. 여기서 그래도 되는 이유는 두 시험이 <b>각자 만든 사용자 id로만</b> 세고
 * 끝나면 지우기 때문이다 —— {@code infrastructure:persistence}의 경계 시험이 클래스마다 자기
 * 데이터베이스를 받는 것과 갈리는 지점이 이것이다. 그쪽은 사용자를 가리지 않고 "전부"를 훑는 질의를 본다.
 *
 * <p>멈추지 않는다. 두 클래스 중 어느 한쪽이 끝났다고 멈추면 아직 캐시된 스프링 컨텍스트가 죽은
 * 데이터 원본을 들고 남는다. 뒷정리는 Testcontainers의 Ryuk이 JVM이 끝날 때 한다.
 */
final class E2EContainers {

    /** {@code docker-compose.yml}과 같은 이미지. 다르면 개발 환경과 시험이 서로 다른 Redis를 본다. */
    private static final DockerImageName REDIS_IMAGE = DockerImageName.parse("redis:7-alpine");

    private static final MigratedPostgres POSTGRES = new MigratedPostgres();
    private static final GenericContainer<?> REDIS = new GenericContainer<>(REDIS_IMAGE).withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    /** 데이터 원본·마이그레이션·Redis 접속을 이 컨테이너들로 돌린다. */
    static void describeTo(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    private E2EContainers() {}
}
