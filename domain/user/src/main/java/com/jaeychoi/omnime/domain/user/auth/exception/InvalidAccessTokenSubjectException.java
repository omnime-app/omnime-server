package com.jaeychoi.omnime.domain.user.auth.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 액세스 토큰의 {@code sub}이 사용자 id가 아니다.
 *
 * <p>서명도 {@code aud=access}도 통과한 토큰만 여기까지 오므로 정상 동작 중에는 나오지 않는다. 그래도
 * 500이 아니라 인증 실패인 이유는 <b>어긋난 것이 우리 상태가 아니라 제시된 자격 증명</b>이기 때문이다 —
 * 서버는 멀쩡하고 이 토큰으로 할 수 있는 일이 없을 뿐이다. 앱이 할 일도 재시도가 아니라 재발급이다.
 */
public class InvalidAccessTokenSubjectException extends DomainException {

    public InvalidAccessTokenSubjectException(String message, Throwable cause) {
        super(message, cause);
    }
}
