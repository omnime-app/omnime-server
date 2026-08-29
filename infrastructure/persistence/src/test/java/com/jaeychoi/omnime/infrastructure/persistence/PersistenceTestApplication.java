package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * {@code @DataJpaTest}가 요구하는 {@code @SpringBootConfiguration}. 이 모듈에는 부트 애플리케이션이
 * 없다 — {@code app:api}가 유일한 composition root이고, 여기서는 엔티티와 Spring Data 리포지터리만
 * 띄우면 된다.
 */
@SpringBootApplication
class PersistenceTestApplication {}
