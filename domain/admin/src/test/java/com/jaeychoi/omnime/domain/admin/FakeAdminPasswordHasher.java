package com.jaeychoi.omnime.domain.admin;

import java.util.ArrayList;
import java.util.List;

/** 해시는 {@code "hashed:" + 원문}이다. 비교 호출이 몇 번 일어났는지도 함께 센다. */
class FakeAdminPasswordHasher implements AdminPasswordHasher {

    private final List<String> comparisons = new ArrayList<>();

    @Override
    public String hash(String rawPassword) {
        return "hashed:" + rawPassword;
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        comparisons.add(rawPassword);
        return hash(rawPassword).equals(passwordHash);
    }

    @Override
    public boolean matchesNoAccount(String rawPassword) {
        comparisons.add(rawPassword);
        return false;
    }

    int comparisonCount() {
        return comparisons.size();
    }
}
