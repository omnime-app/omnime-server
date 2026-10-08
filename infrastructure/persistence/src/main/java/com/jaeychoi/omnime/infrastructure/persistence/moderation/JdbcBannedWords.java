package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.word.BannedWord;
import com.jaeychoi.omnime.domain.moderation.word.BannedWordCategory;
import com.jaeychoi.omnime.domain.moderation.word.BannedWords;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 금칙어 표. 낱말은 평문이다 — 사용자가 쓴 글이 아니라 운영자가 정한 낱말이고, 부분 일치로 찾아야 한다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcBannedWords implements BannedWords {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<String> activeWords() {
        return jdbc.queryForList(
                "SELECT word FROM banned_words WHERE disabled_at IS NULL", new MapSqlParameterSource(), String.class);
    }

    @Override
    public PageResult<BannedWord> list(String query, BannedWordCategory category, PageRequest page) {
        String where = " WHERE disabled_at IS NULL"
                + (query == null ? "" : " AND strpos(word, :query) > 0")
                + (category == null ? "" : " AND category = :category");
        MapSqlParameterSource params = new MapSqlParameterSource("query", query)
                .addValue("category", category == null ? null : category.name())
                .addValue("limit", page.size())
                .addValue("offset", (long) page.page() * page.size());
        Long total = jdbc.queryForObject("SELECT count(*) FROM banned_words" + where, params, Long.class);
        List<BannedWord> rows = jdbc.query(
                "SELECT * FROM banned_words" + where + " ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset",
                params,
                (rs, i) -> row(rs));
        return new PageResult<>(rows, page.page(), page.size(), total == null ? 0 : total);
    }

    /**
     * 한 문장으로 넣거나 되살린다 — 이미 살아 있는 줄은 {@code WHERE}가 막아 아무것도 돌아오지 않는다. 같은 낱말을 둘이 동시에 넣어도
     * 유니크 색인이 줄을 하나로 지킨다.
     */
    @Override
    public Optional<BannedWord> add(String word, BannedWordCategory category, UUID adminId, Instant at) {
        return jdbc
                .query(
                        """
                        INSERT INTO banned_words (id, word, category, created_by, created_at)
                        VALUES (:id, :word, :category, :createdBy, :at)
                        ON CONFLICT (word) DO UPDATE
                           SET category = EXCLUDED.category, created_by = EXCLUDED.created_by,
                               created_at = EXCLUDED.created_at, disabled_at = NULL
                         WHERE banned_words.disabled_at IS NOT NULL
                        RETURNING *
                        """,
                        new MapSqlParameterSource("id", UuidV7.generate())
                                .addValue("word", word)
                                .addValue("category", category.name())
                                .addValue("createdBy", adminId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC)),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public boolean disable(UUID id, Instant at) {
        return jdbc.update(
                        "UPDATE banned_words SET disabled_at = :at WHERE id = :id AND disabled_at IS NULL",
                        new MapSqlParameterSource("id", id).addValue("at", at.atOffset(ZoneOffset.UTC)))
                > 0;
    }

    private static BannedWord row(ResultSet rs) throws SQLException {
        OffsetDateTime disabled = rs.getObject("disabled_at", OffsetDateTime.class);
        return new BannedWord(
                rs.getObject("id", UUID.class),
                rs.getString("word"),
                BannedWordCategory.valueOf(rs.getString("category")),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                disabled == null ? null : disabled.toInstant());
    }
}
