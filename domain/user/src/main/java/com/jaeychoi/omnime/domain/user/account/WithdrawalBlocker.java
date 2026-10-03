package com.jaeychoi.omnime.domain.user.account;

import java.util.List;
import java.util.UUID;

/**
 * 탈퇴를 <b>막는</b> 관심사. {@link WithdrawUser}가 탈퇴 표시를 남기기 전에 모두 묻고, 하나라도 막으면 아무것도 바꾸지 않고
 * {@link WithdrawalBlockedException}으로 끝난다.
 *
 * <p>{@link WithdrawalTeardown}과 따로 두는 이유는 실패를 대하는 방식이 반대이기 때문이다. 정리는 표시 <b>뒤에</b> 돌고 하나가
 * 넘어져도 나머지가 계속한다 — 막는 일에 쓰면 이미 탈퇴한 뒤다.
 *
 * <p>구현은 관심사마다 하나씩이고 {@code domain:user}는 그 관심사의 타입을 모른다 — 지금은 모임 하나이고 {@code app:api}가
 * 모임을 {@link WithdrawalBlock}으로 옮겨 담는다.
 */
public interface WithdrawalBlocker {

    /** 이 사람의 탈퇴를 막는 것들. 막지 않으면 비어 있다. */
    List<WithdrawalBlock> blocksOf(UUID userId);
}
