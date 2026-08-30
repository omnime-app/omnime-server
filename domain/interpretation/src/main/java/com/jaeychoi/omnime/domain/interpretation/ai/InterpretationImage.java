package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.util.UUID;

/**
 * 해석에 들어가는 이미지 한 장. 모델에게 건넬 <b>주소</b>와, 그 주소가 가리키는 <b>자산의 id</b>를
 * 함께 든다.
 *
 * <p>주소만 넘기던 시절에는 사진으로 만든 제안에서 원본으로 되돌아갈 방법이 없었다. 주소는 만료되는
 * 서명 주소라 저장해 둘 수 없고, 저장할 수 있는 것은 자산 id뿐이다 — 그래서 둘을 한 값으로 묶어
 * 해석까지 들고 온다.
 *
 * <p>{@code AiRequest}에는 주소만 실린다. 모델은 우리 자산 id를 알 필요가 없다.
 */
public record InterpretationImage(UUID assetId, URI url) {}
