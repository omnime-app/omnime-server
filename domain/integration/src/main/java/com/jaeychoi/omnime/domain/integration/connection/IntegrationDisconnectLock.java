package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Duration;
import java.util.Optional;

/**
 * 해제 작업({@link DisconnectIntegration#completeRequested}) 한 회차를 한 대만 돌게 하는 잠금. 겹쳐 돌아도 줄마다 다시 읽고 지우므로
 * 틀리지는 않지만, 같은 줄의 토큰 폐기를 제공자에게 두 번 보내지 않으려는 것이다.
 */
public interface IntegrationDisconnectLock {

    Optional<String> tryAcquire(Duration ttl);

    void release(String token);
}
