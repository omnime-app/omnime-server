package com.jaeychoi.omnime.infrastructure.ai;

import java.util.List;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;

import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;

import lombok.extern.slf4j.Slf4j;

/**
 * 기동 직후에 임베딩 모델을 미리 올려 둔다.
 *
 * <p><b>지연 로딩을 없애는 것이 아니라 그 값을 누가 내는지를 옮기는 것이다.</b> 모델은 처음 쓸 때
 * 준비되고 그 준비는 십수 초가 걸린다(모델 135MB 내려받기 + 토크나이저 + ORT 세션). 아무도 미리
 * 부르지 않으면 그 시간을 <b>사용자의 첫 변경·취소 요청이 낸다</b> — 배포 직후 한 사람이 매번 그
 * 값을 치르고, 같은 기계에서 도는 다른 요청까지 함께 느려진다.
 *
 * <p><b>기동을 막지 않는다.</b> 별도 스레드에서 돌고 실패해도 삼킨다. 빈을 만들 때 모델을 준비하지
 * 않는 이유가 {@link LocalEmbeddingGateway}에 적혀 있다 — 판정기는 없어도 되지만 서버는 떠야 한다.
 * 그 판단을 뒤집지 않으려면 여기도 같은 자리에 서야 한다. 실패하면 예전처럼 첫 요청이 다시 시도한다.
 *
 * <p>{@link ApplicationReadyEvent}를 듣는 이유는 그때가 <b>서버가 이미 요청을 받고 있는</b> 시점이기
 * 때문이다. 더 이른 신호에 걸면 준비가 기동 시간에 섞여 들어가 헬스체크가 그만큼 늦게 통과한다.
 *
 * <p><b>{@code load()}가 아니라 실제 임베딩을 한 번 부른다.</b> 준비는 여러 단계이고 그중 일부는
 * 첫 추론에서야 일어난다(네이티브 지연 초기화). 한 번 실제로 돌려 봐야 전부 데워진다.
 */
@Slf4j
final class EmbeddingWarmUp implements ApplicationListener<ApplicationReadyEvent> {

    /** 무엇을 넣어도 되지만, 실제로 판정하는 것과 같은 결의 한국어 한 줄이 토크나이저까지 데운다. */
    private static final String PROBE = "내일 오후 3시 회의";

    private final EmbeddingGateway embeddings;
    private final boolean enabled;

    EmbeddingWarmUp(EmbeddingGateway embeddings, boolean enabled) {
        this.embeddings = embeddings;
        this.enabled = enabled;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!enabled) {
            log.info("embedding warm-up disabled");
            return;
        }
        // 데몬으로 둔다. 준비가 끝나지 않은 채 종료 신호가 와도 그것 때문에 기다리지 않는다.
        Thread.ofPlatform().name("embedding-warmup").daemon(true).start(this::warmUp);
    }

    private void warmUp() {
        long startedAt = System.nanoTime();
        try {
            embeddings.embedAll(List.of(PROBE), EmbeddingRole.QUERY);
            log.info("embedding model warmed up in {} ms", (System.nanoTime() - startedAt) / 1_000_000);
        } catch (RuntimeException failure) {
            // 여기서 실패해도 서버는 멀쩡하다. 첫 요청이 다시 시도하고, 그때도 안 되면 부르는 쪽이
            // "판정할 수 없음"으로 읽어 메시지를 통과시킨다.
            log.warn("embedding warm-up failed, the first request will retry: {}", failure.toString());
        }
    }
}
