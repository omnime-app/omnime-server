package com.jaeychoi.omnime.domain.user.auth.model;

public record IssuedTokens(AccessToken accessToken, RefreshToken refreshToken) {}
