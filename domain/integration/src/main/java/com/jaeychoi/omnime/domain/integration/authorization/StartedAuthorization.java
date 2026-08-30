package com.jaeychoi.omnime.domain.integration.authorization;

import java.net.URI;

/** 앱이 {@code ASWebAuthenticationSession}으로 열 주소와, 콜백에서 되돌려 보낼 {@code state}. */
public record StartedAuthorization(URI authorizeUrl, String state) {}
