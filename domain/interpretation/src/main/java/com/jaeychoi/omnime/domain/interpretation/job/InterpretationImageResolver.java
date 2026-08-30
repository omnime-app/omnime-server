package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;

/**
 * 저장해 둔 객체 키를 실제로 가져갈 수 있는 주소로 바꾸고, 그 키가 가리키는 자산 id를 함께 돌려준다.
 *
 * <p><b>발급은 해석 직전에 한다.</b> 비공개 버킷의 읽기 주소는 만료되므로, 잡을 만들 때 발급해 두면
 * 재시도가 늦어졌을 때 이미 죽은 주소를 AI에 넘긴다.
 *
 * <p><b>소유 확인도 여기서 한다.</b> 객체 키는 클라이언트가 요청 본문에 적어 보내는 문자열이라,
 * 남의 키를 적으면 그 사진이 해석돼 내용이 되돌아올 수 있다. 자기 자산이 아닌 키는 구현이 거부한다.
 *
 * <p>자산이 사는 곳은 {@code domain:asset}이고 이 모듈은 그것을 알지 못한다. 잇는 일은
 * {@code app:api}가 한다.
 */
public interface InterpretationImageResolver {

    List<InterpretationImage> resolve(UUID userId, List<String> objectKeys);
}
