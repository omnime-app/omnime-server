package com.jaeychoi.omnime.domain.asset;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/** 클라이언트에 내주는 읽기 주소. 언제 죽는지를 함께 준다 — 앱이 그때까지만 캐시할 수 있다. */
public record AssetReadUrl(UUID assetId, URI url, Instant expiresAt) {}
