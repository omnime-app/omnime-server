package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions.Registration;

import lombok.extern.slf4j.Slf4j;

/**
 * DB에서 켜진 지시문 판(2026-10-16 결정). 글은 저장소에서 검토·시험하고, 어느 판을 쓸지만 운영 콘솔에서 정한다 — 운영에서 글을 고치는 길은
 * 없다.
 *
 * <p><b>실린 판 올리기.</b> 처음 물을 때(워커가 뜰 때 미리) 이 서버에 실린 판을 모두 DB에 올린다. 새 판은 <b>후보</b>다 — 운영 콘솔에서
 * 켤 때까지 켜진 판을 그대로 쓴다. 서버가 스스로 켜는 것은 둘뿐이다: 그 열쇠에 켜진 판이 아직 없거나, 켜진 판의 답 모양을 이 서버가 읽지
 * 못할 때. 판 이름이 같은데 글이 다르면(판 이름 올리기를 잊었다) 경고를 남기고 새 글로 덮는다.
 *
 * <p><b>들고 있기.</b> 켜진 판을 {@code refresh}마다 한 번 다시 읽는다. 켠 서버는 곧바로 버리고({@link #invalidate}) 다른 서버는 다음
 * 새로 읽기에서 따라온다(금칙어 표와 같다). 판이 없는 조각(HINT)은 언제나 실린 것이다.
 *
 * <p>서버가 알아서 옛 판으로 돌아가는 장치는 없다. 되돌리기는 사람이 한다({@link ActivatePromptVersion#rollBack}).
 */
@Slf4j
public class PromptRegistry implements PromptSource {

    private final PromptVersions versions;
    private final PromptCatalog bundled;
    private final Duration refresh;
    private final Clock clock;

    private volatile boolean registered;
    private volatile Snapshot snapshot;

    public PromptRegistry(PromptVersions versions, PromptCatalog bundled, Duration refresh, Clock clock) {
        this.versions = versions;
        this.bundled = bundled;
        this.refresh = refresh;
        this.clock = clock;
    }

    @Override
    public PromptCatalog current() {
        if (!registered) {
            registerBundled();
        }
        Instant now = clock.instant();
        Snapshot held = snapshot;
        if (held == null || !now.isBefore(held.loadedAt().plus(refresh))) {
            held = new Snapshot(load(), now);
            snapshot = held;
        }
        return held.catalog();
    }

    /** 들고 있던 판을 버린다. 다음 물음이 DB를 다시 읽는다. */
    public void invalidate() {
        snapshot = null;
    }

    /**
     * 이 서버가 그 판을 쓸 수 있는가 — 답 모양이 같고, 글이 바라는 값을 이 서버가 모두 채운다. 아니면 켤 수 없다(켜면 답을 읽지 못하거나
     * 지시문을 만들지 못해 해석이 모두 실패한다).
     */
    public boolean reads(PromptTemplate template) {
        return reads(template.key(), template.schema())
                && bundled.find(template.key())
                        .map(own -> own.values().containsAll(template.values()))
                        .orElse(false);
    }

    /** 이 서버가 그 열쇠의 그 답 모양을 읽는가. 실린 목록에 없는 열쇠(내린 지시문)는 읽지 않는다. */
    public boolean reads(String key, int schema) {
        return bundled.find(key)
                .filter(own -> own.version() != null && own.schema() == schema)
                .isPresent();
    }

    /** 실린 판을 DB에 올린다. 서버마다 한 번이고, 여럿이 함께 올려도 같은 결과다. */
    public synchronized void registerBundled() {
        if (registered) {
            return;
        }
        Instant now = clock.instant();
        List<PromptTemplate> own = bundled.templates().stream()
                .filter(template -> template.version() != null)
                .toList();
        for (PromptTemplate template : own) {
            if (versions.register(template, now) == Registration.REPLACED) {
                log.warn(
                        "Prompt {} {} changed without a new version name; the stored text was replaced",
                        template.key(),
                        template.version());
            }
        }
        Map<String, PromptTemplate> active = byKey(versions.active());
        for (PromptTemplate template : own) {
            PromptTemplate on = active.get(template.key());
            if (on == null || !reads(on)) {
                versions.activate(template.key(), template.version(), null, now);
                log.info(
                        "Activated prompt {} {} ({})",
                        template.key(),
                        template.version(),
                        on == null ? "none was active" : "the active one has an answer schema this server cannot read");
            }
        }
        registered = true;
        snapshot = null;
    }

    private PromptCatalog load() {
        Map<String, PromptTemplate> active = byKey(versions.active());
        List<PromptTemplate> templates = new ArrayList<>();
        for (PromptTemplate own : bundled.templates()) {
            if (own.version() == null) {
                templates.add(own);
                continue;
            }
            PromptTemplate on = active.get(own.key());
            if (on == null) {
                throw new IllegalStateException("no active prompt: " + own.key());
            }
            templates.add(on);
        }
        return PromptCatalog.of(templates);
    }

    private static Map<String, PromptTemplate> byKey(List<PromptTemplate> templates) {
        return templates.stream().collect(Collectors.toMap(PromptTemplate::key, Function.identity()));
    }

    private record Snapshot(PromptCatalog catalog, Instant loadedAt) {}
}
