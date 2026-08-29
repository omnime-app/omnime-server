package com.jaeychoi.omnime.domain.user;

/**
 * 입력 중인 닉네임을 쓸 수 있는지에 대한 답. {@code nickname}은 실제로 저장될 정규화된 형태라,
 * 클라이언트가 자기가 친 값이 아니라 서버가 쓸 값을 그대로 보여줄 수 있다.
 *
 * <p>이 답은 조언이다. 확인과 변경 사이에 다른 사용자가 같은 이름을 가져갈 수 있으므로 클라이언트는
 * 변경 요청의 409를 여전히 처리해야 한다.
 */
public record NicknameAvailability(Nickname nickname, boolean available) {}
