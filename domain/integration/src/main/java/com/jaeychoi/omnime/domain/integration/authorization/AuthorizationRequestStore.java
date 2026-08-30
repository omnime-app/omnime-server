package com.jaeychoi.omnime.domain.integration.authorization;

import java.util.Optional;

/**
 * 시작한 인가 흐름을 콜백까지 붙잡아 두는 포트.
 *
 * <p>{@link #consume}은 <b>원자적으로</b> 꺼내면서 지워야 한다. 읽고 나서 지우면 같은 {@code state}로
 * 동시에 들어온 두 콜백이 둘 다 통과한다. 만료된 값은 꺼내지 않고, 청소는 저장소가 알아서 한다.
 */
public interface AuthorizationRequestStore {

    void save(AuthorizationRequest request);

    Optional<AuthorizationRequest> consume(String state);
}
