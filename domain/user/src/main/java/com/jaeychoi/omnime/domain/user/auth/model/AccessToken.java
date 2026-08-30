package com.jaeychoi.omnime.domain.user.auth.model;

import java.time.Instant;

public record AccessToken(String value, Instant expiresAt) {}
