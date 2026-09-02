package com.jaeychoi.omnime.app.api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.admin.BootstrapAdmin;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 기동 시 첫 OWNER 계정을 만든다. 판단은 전부 {@link BootstrapAdmin}이 하고 여기서는 설정값만 건넨다.
 *
 * <p>비밀번호는 로그에 남기지 않는다. 만들었는지 여부와 이메일까지만 남긴다 — 그래야 배포 후에
 * "계정이 생겼나"를 로그로 확인할 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AdminBootstrapRunner implements ApplicationRunner {

    private final BootstrapAdmin bootstrapAdmin;

    @Value("${admin.bootstrap.email:}")
    private String email;

    @Value("${admin.bootstrap.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        bootstrapAdmin
                .bootstrap(email, password)
                .ifPresent(admin -> log.info("Bootstrapped the first administrator account: {}", admin.email()));
    }
}
