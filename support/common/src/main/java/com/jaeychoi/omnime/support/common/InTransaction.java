package com.jaeychoi.omnime.support.common;

import java.util.function.Supplier;

/**
 * 여러 저장을 한 DB 트랜잭션으로 묶는다 — 함께 커밋되거나 함께 사라진다.
 *
 * <p>도메인은 스프링을 모르므로 트랜잭션 경계를 이 포트로 빌린다. 이미 트랜잭션 안에서 불리면 그 트랜잭션에 합류한다.
 *
 * <p>쓰는 자리는 <b>상태 줄과 발송 기록을 한 번에 커밋해야 하는 정기 작업</b>이다. 둘이 따로 커밋되면 그 사이에 서버가 죽었을 때
 * "알렸음"은 남고 다시 보낼 기록은 없는 흔적 없는 누락이 생긴다.
 */
@FunctionalInterface
public interface InTransaction {

    <T> T call(Supplier<T> work);

    /** 트랜잭션 없이 곧바로 부른다. 시험과 트랜잭션이 없는 조립에서 쓴다. */
    InTransaction NONE = Supplier::get;
}
