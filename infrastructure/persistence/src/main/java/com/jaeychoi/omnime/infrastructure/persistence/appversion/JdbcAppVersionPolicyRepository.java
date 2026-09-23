package com.jaeychoi.omnime.infrastructure.persistence.appversion;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.appversion.AppVersionPolicy;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class JdbcAppVersionPolicyRepository implements AppVersionPolicyRepository {

    private static final String SELECT =
            "SELECT platform, minimum_version, latest_version, updated_at FROM app_version_policies";

    private final JdbcTemplate jdbc;

    @Override
    public Optional<AppVersionPolicy> find(String platform) {
        return jdbc.query(SELECT + " WHERE platform = ?", JdbcAppVersionPolicyRepository::row, platform).stream()
                .findFirst();
    }

    @Override
    public List<AppVersionPolicy> findAll() {
        return jdbc.query(SELECT + " ORDER BY platform", JdbcAppVersionPolicyRepository::row);
    }

    @Override
    public boolean update(String platform, String minimumVersion, String latestVersion) {
        return jdbc.update(
                        "UPDATE app_version_policies SET minimum_version = ?, latest_version = ?, updated_at = now()"
                                + " WHERE platform = ?",
                        minimumVersion,
                        latestVersion,
                        platform)
                == 1;
    }

    private static AppVersionPolicy row(ResultSet rs, int row) throws SQLException {
        return new AppVersionPolicy(
                rs.getString("platform"),
                rs.getString("minimum_version"),
                rs.getString("latest_version"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
