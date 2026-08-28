package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;

import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.nimbusds.jose.jwk.JWKSet;

/**
 * 제공자 공개키 캐시.
 *
 * <p>공개키는 이미 외부에 공개된 자원이므로 인스턴스별 로컬 메모리로 충분하다.
 *
 * <p>TTL만으로는 키 로테이션 때 장애가 난다. 제공자가 새 키로 서명하기 시작하면 캐시에 그
 * {@code kid}가 없어 TTL이 끝날 때까지 해당 제공자 로그인이 전부 실패한다. 그래서 모르는
 * {@code kid}를 만나면 {@link #refresh}로 1회 강제 갱신한다.
 *
 * <p>메서드가 public인 것은 Spring 캐시 프록시가 오버라이드할 수 있어야 하기 때문이고,
 * {@code refresh}가 {@code get}을 직접 부르지 않는 것은 자기호출이 프록시를 타지 않기 때문이다.
 */
public class JwkSetCache {

    static final String CACHE_NAME = "socialJwkSets";

    private static final Logger log = LoggerFactory.getLogger(JwkSetCache.class);

    private final JwkSetFetcher fetcher;
    private final SocialProperties properties;
    private final Clock clock;
    private final Map<SocialProvider, Instant> lastForcedRefresh = new ConcurrentHashMap<>();

    JwkSetCache(JwkSetFetcher fetcher, SocialProperties properties, Clock clock) {
        this.fetcher = fetcher;
        this.properties = properties;
        this.clock = clock;
    }

    @Cacheable(cacheNames = CACHE_NAME, key = "#provider")
    public JWKSet get(SocialProvider provider) {
        return fetcher.fetch(properties.provider(provider).jwksUri());
    }

    /** 최소 갱신 간격 안이면 갱신을 건너뛴다. 건너뛴 경우 {@code false}. */
    public boolean allowForcedRefresh(SocialProvider provider) {
        Instant now = clock.instant();
        Instant last = lastForcedRefresh.get(provider);
        if (last != null
                && last.plus(properties.jwkCache().minRefreshInterval()).isAfter(now)) {
            log.debug("{} 공개키 강제 갱신을 최소 간격 때문에 건너뛴다", provider);
            return false;
        }
        lastForcedRefresh.put(provider, now);
        return true;
    }

    @CacheEvict(cacheNames = CACHE_NAME, key = "#provider")
    public void evict(SocialProvider provider) {
        log.info("{} 공개키 캐시를 비웠다. 키 로테이션으로 보고 다시 받는다", provider);
    }
}
