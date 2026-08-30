package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Instant;

/**
 * 업로드가 끝난 객체를 읽을 수 있는 주소와 그 주소가 죽는 시각.
 *
 * <p>{@code expiresAt}이 비어 있으면 만료가 없다는 뜻이다 — {@link AssetVisibility#PUBLIC} 자산의
 * 영구 주소가 그렇다. 비공개 자산은 항상 값을 갖는다.
 */
public record PresignedRead(URI url, Instant expiresAt) {}
