package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;

import com.jaeychoi.omnime.support.common.AfterCommit;
import com.jaeychoi.omnime.support.common.InTransaction;

/**
 * 엔티티와 Spring Data 리포지터리가 {@code app:api} 패키지 밖에 있어 자동 탐지 범위를 벗어난다.
 * 스캔 범위를 이 설정에서 명시한다. 두 애너테이션 모두 하위 패키지까지 훑으므로 관심사별 패키지를
 * 각각 적지 않는다.
 *
 * <p>포트 배선은 관심사별 {@code *PersistenceConfiguration}이 나눠 갖는다. 여기서 전부 배선하면
 * 어댑터와 엔티티를 이 패키지에서 볼 수 있어야 해서 관심사 패키지를 전부 열어야 한다. 나눠 두면
 * 각 어댑터가 자기 패키지 안에서만 보이면 되므로 package-private로 남는다.
 */
@Configuration
@EntityScan(basePackageClasses = PersistenceConfiguration.class)
@EnableJpaRepositories(basePackageClasses = PersistenceConfiguration.class)
public class PersistenceConfiguration {

    /**
     * 커밋 뒤로 미루는 장치. 관심사별 설정이 아니라 여기 있는 이유는 <b>어느 관심사에도 속하지 않기
     * 때문이다</b> — 기준이 되는 사건("커밋")이 이 모듈 전체의 것이다.
     */
    @Bean
    AfterCommit afterCommit() {
        return new SpringAfterCommit();
    }

    /** 도메인이 빌리는 트랜잭션 경계. 상태 줄과 발송 기록을 한 번에 커밋해야 하는 정기 작업이 쓴다. */
    @Bean
    InTransaction inTransaction(PlatformTransactionManager transactionManager) {
        return new SpringInTransaction(transactionManager);
    }

    /** 서버가 뜰 때 밀린 마이그레이션은 한 트랜잭션으로 — 하나가 멈추면 배포 전 DB 그대로다({@link PendingMigrations}). */
    @Bean
    FlywayMigrationStrategy pendingMigrationsInOneTransaction() {
        return PendingMigrations::migrate;
    }
}
