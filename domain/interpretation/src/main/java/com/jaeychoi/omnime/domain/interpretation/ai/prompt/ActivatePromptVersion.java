package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.PromptActivation;

import lombok.RequiredArgsConstructor;

/**
 * 지시문 판을 켜고 되돌린다(운영 콘솔, OWNER). 켜면 이 서버는 곧바로, 다른 서버는 다음 새로 읽기에서 새 판으로 지시문을 만든다 — 그 뒤의
 * 해석과 분석은 새 판 이름으로 기록된다.
 *
 * <p><b>되돌리기는 켜기 한 줄이다.</b> 켠 기록에서 지금 판 바로 앞에 켜져 있던 다른 판을 다시 켠다. 두 번 되돌리면 다시 돌아온다.
 */
@RequiredArgsConstructor
public class ActivatePromptVersion {

    private final PromptVersions versions;
    private final PromptRegistry registry;
    private final Clock clock;

    /**
     * 이미 켜진 판이면 아무것도 쓰지 않고 그 기록을 돌려준다({@code changed} 거짓).
     *
     * @throws PromptVersionNotFoundException 그런 판이 없다(404)
     * @throws PromptVersionNotReadableException 이 서버가 읽지 못하는 답 모양이다(409)
     */
    public Activated activate(String key, String version, UUID adminId) {
        registry.registerBundled();
        PromptTemplate template =
                versions.find(key, version).orElseThrow(() -> new PromptVersionNotFoundException(key, version));
        if (!registry.reads(template)) {
            throw new PromptVersionNotReadableException(key, version, template.schema());
        }
        List<PromptActivation> history = versions.activations(key);
        if (!history.isEmpty() && history.get(0).version().equals(version)) {
            return new Activated(history.get(0), false);
        }
        PromptActivation activation = versions.activate(key, version, adminId, clock.instant());
        registry.invalidate();
        return new Activated(activation, true);
    }

    /**
     * @throws PromptVersionNotFoundException 켠 적이 없는 열쇠다(404)
     * @throws NoEarlierPromptVersionException 지금 판 말고 켠 적이 있는 판이 없다(409)
     */
    public Activated rollBack(String key, UUID adminId) {
        registry.registerBundled();
        List<PromptActivation> history = versions.activations(key);
        if (history.isEmpty()) {
            throw new PromptVersionNotFoundException(key, null);
        }
        String current = history.get(0).version();
        String earlier = history.stream()
                .map(PromptActivation::version)
                .filter(version -> !version.equals(current))
                .findFirst()
                .orElseThrow(() -> new NoEarlierPromptVersionException(key));
        return activate(key, earlier, adminId);
    }

    /** @param changed 이번에 새로 켰는가 */
    public record Activated(PromptActivation activation, boolean changed) {}
}
