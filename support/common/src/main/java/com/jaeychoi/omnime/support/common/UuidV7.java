package com.jaeychoi.omnime.support.common;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * RFC 9562의 UUID version 7. 앞 48비트가 생성 시각(밀리초)이라 값 자체가 시간순으로 정렬된다.
 *
 * <p>무작위인 v4와 달리 B-tree 오른쪽 끝에만 삽입되어 인덱스가 조각나지 않는다. 컬럼 타입은
 * 그대로 {@code UUID}라 마이그레이션이 필요 없다.
 *
 * <p><b>정렬 기준은 "생성 시각"이지 "일정 시각"이 아니다.</b> 일정 목록 정렬에 이 id를 쓰면 안 된다.
 *
 * <p>단조 증가 상태를 인스턴스가 들고 있다. 일반 호출은 {@link #generate()}로 공유 인스턴스를 쓰고,
 * 테스트는 {@code new UuidV7()}으로 격리된 상태를 만든다.
 *
 * <p>주의: {@link UUID#compareTo}는 부호 있는 long 비교라 이 정렬 순서와 다르다. 정렬이 필요하면
 * {@link #compare}를 쓰거나 DB에 맡긴다(PostgreSQL의 uuid 비교는 바이트 단위 무부호다).
 */
public final class UuidV7 {

    private static final long VERSION_7 = 0x7000L;
    private static final long VARIANT_RFC = 0x8000000000000000L;
    private static final int COUNTER_BITS = 12;
    private static final long COUNTER_MASK = (1L << COUNTER_BITS) - 1;

    private static final UuidV7 SHARED = new UuidV7();

    private final SecureRandom random = new SecureRandom();
    private long lastMillis = -1L;
    private long counter;

    public static UUID generate() {
        return SHARED.next(Instant.now());
    }

    public static UUID generate(Instant at) {
        return SHARED.next(at);
    }

    /**
     * 같은 밀리초 안에서는 12비트 카운터로 단조 증가를 보장한다. 카운터가 넘치거나 시계가 뒤로 가면
     * 시각을 1ms 앞당겨 쓴다 — 순서만 유지되면 되고, 시계를 기다리며 멈추는 것보다 낫다.
     */
    public synchronized UUID next(Instant at) {
        long millis = at.toEpochMilli();
        if (millis > lastMillis) {
            lastMillis = millis;
            counter = random.nextInt(1 << (COUNTER_BITS - 1)); // 상위 절반은 증가 여유로 남긴다
        } else if (millis == lastMillis && counter < COUNTER_MASK) {
            counter++;
        } else {
            lastMillis++;
            counter = 0L;
            millis = lastMillis;
        }

        long mostSignificant = (millis & 0xFFFF_FFFF_FFFFL) << 16 | VERSION_7 | counter & COUNTER_MASK;
        long leastSignificant = random.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL | VARIANT_RFC;

        return new UUID(mostSignificant, leastSignificant);
    }

    /** 생성 시각(밀리초)을 되꺼낸다. */
    public static Instant timestampOf(UUID uuid) {
        if (uuid.version() != 7) {
            throw new IllegalArgumentException("Not a UUID version 7: " + uuid);
        }
        return Instant.ofEpochMilli(uuid.getMostSignificantBits() >>> 16);
    }

    /** 바이트 단위 무부호 비교. {@link UUID#compareTo}는 부호 있는 비교라 여기서 쓸 수 없다. */
    public static int compare(UUID left, UUID right) {
        int high = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
        return high != 0 ? high : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
    }
}
