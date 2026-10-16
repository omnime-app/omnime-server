package com.jaeychoi.omnime.app.api.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptRegistry;

import lombok.RequiredArgsConstructor;

/**
 * 뜰 때 이 서버에 실린 AI 지시문 판을 DB에 올린다 — 첫 해석이 아니라 배포 직후에 "판 이름이 같은데 글이 다르다" 경고와 스스로 켠 판이 로그에
 * 남게. 올리기는 {@link PromptRegistry}가 처음 물을 때도 하므로 이것이 없어도 맞게 돈다. 워커를 끈 자리(HTTP 경계만 보는 시험)는 DB에
 * 붙지 않는다.
 */
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
class PromptRegistrationRunner implements ApplicationRunner {

    private final PromptRegistry promptRegistry;

    @Override
    public void run(ApplicationArguments args) {
        promptRegistry.registerBundled();
    }
}
