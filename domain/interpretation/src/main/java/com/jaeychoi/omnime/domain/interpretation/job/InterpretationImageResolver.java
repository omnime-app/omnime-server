package com.jaeychoi.omnime.domain.interpretation.job;

import java.net.URI;
import java.util.List;

/**
 * 저장해 둔 객체 키를 AI 제공자가 실제로 가져갈 수 있는 주소로 바꾼다.
 *
 * <p><b>발급은 해석 직전에 한다.</b> 비공개 버킷의 읽기 주소는 만료되므로, 잡을 만들 때 발급해 두면
 * 재시도가 늦어졌을 때 이미 죽은 주소를 AI에 넘긴다.
 *
 * <p>자산이 사는 곳은 {@code domain:asset}이고 이 모듈은 그것을 알지 못한다. 잇는 일은
 * {@code app:api}가 한다.
 */
public interface InterpretationImageResolver {

    List<URI> resolve(List<String> objectKeys);
}
