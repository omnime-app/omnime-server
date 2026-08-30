package com.jaeychoi.omnime.domain.user.auth.port;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;

/**
 * 리프레시 토큰 저장소 포트.
 *
 * <p>토큰 값 생성은 저장소가 한다. 도메인은 난수를 만들지 않는다.
 */
public interface RefreshTokenStore {

    RefreshToken issue(UUID userId, UUID familyId);

    Optional<RefreshTokenRecord> find(String value);

    /**
     * 토큰을 사용됨으로 표시한다. 이미 사용된 토큰이면 {@code false}.
     *
     * <p>동시 요청에서도 한 쪽만 {@code true}를 받아야 한다. 구현은 원자적이어야 한다.
     */
    boolean markUsed(String value);

    /**
     * 한 계열을 통째로 폐기한다. 재사용이 감지됐을 때 쓴다.
     *
     * <p>{@code userId}가 필요한 이유는 저장소 구현이 사용자별로 키를 묶어서 관리하기 때문이다
     * (Redis 구현은 해시 태그로 세 종류의 키를 같은 슬롯에 둔다). familyId만으로는 그 키를 조립할 수
     * 없다.
     */
    void revokeFamily(UUID userId, UUID familyId);

    /**
     * 그 사용자가 발급받은 모든 계열을 폐기한다. 회원 탈퇴처럼 사용자 전체를 로그아웃시켜야 할 때 쓴다.
     *
     * <p>{@code revokeFamily}는 계열 하나만 알아서, 한 사용자가 여러 기기에서 로그인해 여러 계열을
     * 갖고 있으면 전부 지울 수 없다. 이 메서드는 그 사용자가 가진 계열 전체를 폐기한다.
     */
    void revokeAllForUser(UUID userId);
}
