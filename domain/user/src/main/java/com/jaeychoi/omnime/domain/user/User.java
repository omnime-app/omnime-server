package com.jaeychoi.omnime.domain.user;

import java.time.ZoneId;
import java.util.UUID;

public record User(UUID id, String appleSubject, ZoneId timezone) {}
