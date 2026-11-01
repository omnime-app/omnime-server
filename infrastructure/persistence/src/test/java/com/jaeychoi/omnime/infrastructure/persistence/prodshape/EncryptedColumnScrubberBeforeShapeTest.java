package com.jaeychoi.omnime.infrastructure.persistence.prodshape;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.EncryptedColumnScrubber;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 운영 사본 연습 ③은 <b>옮기기 전</b> 사본(운영 = {@link ProdShapeWorld#SCHEMA_VERSION})에서 돈다. 그 모양의 글 칸도 전부 분류돼 있어야 한다 —
 * 재설계 PR이 칸을 지우며 분류표에서 빼면 연습이 멈춘다(2026-11-01 운영 사본에서 세 칸으로 멈췄다). 옮긴 뒤 모양은
 * {@link EncryptedColumnScrubberTest}가 본다.
 */
@Testcontainers
class EncryptedColumnScrubberBeforeShapeTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    @Test
    void everyTextualColumnOfTheProdSchemaBeforeTheRedesignIsClassified() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
        ProdShapeWorld.migrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), ProdShapeWorld.SCHEMA_VERSION);

        try (Connection connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            assertThat(EncryptedColumnScrubber.unclassified(connection))
                    .as("옮기기 전 모양의 분류 안 된 칸")
                    .isEmpty();
        }
    }
}
