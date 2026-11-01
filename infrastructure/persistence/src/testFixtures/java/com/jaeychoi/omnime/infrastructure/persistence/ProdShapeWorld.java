package com.jaeychoi.omnime.infrastructure.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;

import com.jaeychoi.omnime.support.common.crypto.AesGcmDataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataKey;

/**
 * 운영 모양 고정 데이터({@code prod-shape/world.sql}, 모임·근무표·일정 재설계 PR-0) 를 넣는다. 파일의 표시 셋을 풀어 한 트랜잭션으로 실행한다.
 *
 * <ul>
 *   <li>{@code D«+3»} — 기준일 + 3일의 {@code DATE}
 *   <li>{@code T«-2 09:30»} — 기준일 - 2일 09:30 서울의 {@code TIMESTAMPTZ}
 *   <li>{@code ENC«글»} — 시험 열쇠로 잠근 {@code bytea}
 * </ul>
 *
 * <p><b>기준일은 서울의 오늘이 기본이다.</b> 서버가 "지난날·이미 시작한 근무·마감 지남"을 지금 시각으로 가르므로, 날짜를 고정하면 며칠 뒤에는 다른
 * 세계가 된다. 응답 대조는 날짜를 기준일에서 센 값으로 바꿔 비교한다({@code GoldenNormalizer}).
 *
 * <p><b>이 파일이 맞는 스키마는 {@link #SCHEMA_VERSION}까지다.</b> 재설계 PR의 마이그레이션 시험(L1)은 빈 데이터베이스를 그 버전까지 올리고 이것을
 * 넣은 뒤 나머지를 올린다 — 재설계가 진행되어도 이 파일은 고치지 않는다(운영의 지금 모양이 바뀌지 않으므로). 그 순서는
 * {@link #loadAtBaselineThenMigrate} 한 곳이다 — 마이그레이션 시험(L1)과 응답 대조 뽑기(L4)가 같은 길로 세계를 만든다. 끝까지 올린 DB에
 * {@link #load}만 하면 재설계 PR이 칸을 지운 뒤 INSERT가 터진다.
 */
public final class ProdShapeWorld {

    /** 이 데이터가 들어가는 마지막 마이그레이션. 재설계 전 운영 스키마와 같다. */
    public static final String SCHEMA_VERSION = "20261101.0649";

    /** 시험 열쇠(application-test.yml·persistence 시험 application.yml과 같은 값). 운영 열쇠가 아니다. */
    public static final String TEST_KEY_BASE64 = "b21uaW1lLXRlc3QtZGF0YS1rZXktdjEtMzJieXRlcyE=";

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final String RESOURCE = "/prod-shape/world.sql";
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern MARK = Pattern.compile("(ENC|D|T)«([^»]*)»");
    private static final Pattern DAY = Pattern.compile("([+-]?\\d+)");
    private static final Pattern MOMENT = Pattern.compile("([+-]?\\d+) (\\d{2}:\\d{2}(?::\\d{2})?)");
    private static final DateTimeFormatter OFFSET = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssxxx");

    private ProdShapeWorld() {}

    /** 시험 열쇠 하나짜리 잠금. 이 데이터를 읽는 서버도 같은 열쇠로 떠야 한다. */
    public static DataCipher testCipher() {
        return new AesGcmDataCipher(List.of(DataKey.fromBase64(1, TEST_KEY_BASE64)), 1);
    }

    /** 서울의 오늘. */
    public static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    /**
     * 파일에 적힌 id 전부(글자 차례). 응답 대조가 이 id는 그대로 두고 서버가 새로 만든 id만 번호로 바꾼다. 앞 마디가 종류를 가른다 —
     * {@code 5c}는 일정, {@code 7e}는 모임 등(파일 머리말).
     */
    public static SortedSet<String> fixtureIds() {
        SortedSet<String> ids = new TreeSet<>();
        Matcher matcher = UUID_TEXT.matcher(read());
        while (matcher.find()) {
            ids.add(matcher.group());
        }
        return ids;
    }

    /** 표시를 다 푼 SQL. */
    public static String sql(LocalDate anchor, DataCipher cipher) {
        String template = read();
        Matcher matcher = MARK.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value =
                    switch (matcher.group(1)) {
                        case "ENC" -> sealed(cipher, matcher.group(2));
                        case "D" -> "DATE '" + anchor.plusDays(days(matcher.group(2))) + "'";
                        default -> "TIMESTAMPTZ '" + moment(anchor, matcher.group(2)) + "'";
                    };
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /**
     * 빈 데이터베이스({@code BlankPostgres})를 {@link #SCHEMA_VERSION}까지 올리고 → 고정 데이터를 넣고 → 나머지 마이그레이션을 끝까지 올린다.
     * L1(ProdShapeWorldTest)과 L4(GoldenCapture)가 함께 쓴다. 서버(스프링)는 이 뒤에 띄운다 — 먼저 띄우면 Flyway가 끝까지 올려 버린다.
     */
    public static void loadAtBaselineThenMigrate(String url, String user, String password, LocalDate anchor) {
        try (Connection connection = DriverManager.getConnection(url, user, password);
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        } catch (SQLException e) {
            throw new IllegalStateException("could not prepare the blank database", e);
        }
        migrate(url, user, password, SCHEMA_VERSION);
        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            load(connection, anchor);
        } catch (SQLException e) {
            throw new IllegalStateException("prod-shape world did not load", e);
        }
        migrate(url, user, password, "latest");
    }

    /**
     * 마이그레이션을 {@code target}(버전 글 또는 {@code "latest"})까지 올린다. 위치는 서버와 같다({@link MigrationLocations}). 올리는 방식도
     * 서버와 같다({@link PendingMigrations}) — 기준 버전 뒤의 나머지는 한 트랜잭션이다.
     */
    public static void migrate(String url, String user, String password, String target) {
        PendingMigrations.migrate(Flyway.configure()
                .dataSource(url, user, password)
                .locations(MigrationLocations.all())
                // 서버 설정(spring.flyway.out-of-order: true)과 같게 — 늦게 머지된 앞 버전 마이그레이션도 받는다.
                .outOfOrder(true)
                .target(MigrationVersion.fromVersion(target))
                .load());
    }

    /** 기준일로 넣는다. 한 트랜잭션 — 하나라도 어긋나면 아무것도 남지 않는다. */
    public static void load(DataSource dataSource, LocalDate anchor) {
        try (Connection connection = dataSource.getConnection()) {
            load(connection, anchor);
        } catch (SQLException e) {
            throw new IllegalStateException("prod-shape world did not load", e);
        }
    }

    /** 이 연결로 넣는다. 연결의 자동 커밋 설정은 돌려놓는다. */
    public static void load(Connection connection, LocalDate anchor) {
        String script = sql(anchor, testCipher());
        try {
            boolean auto = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute(script);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw new IllegalStateException("prod-shape world did not load", e);
            } finally {
                connection.setAutoCommit(auto);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("prod-shape world did not load", e);
        }
    }

    private static String sealed(DataCipher cipher, String plain) {
        return "'\\x" + HexFormat.of().formatHex(cipher.seal(plain)) + "'::bytea";
    }

    private static long days(String text) {
        Matcher matcher = DAY.matcher(text.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("bad day mark: " + text);
        }
        return Long.parseLong(matcher.group(1));
    }

    private static String moment(LocalDate anchor, String text) {
        Matcher matcher = MOMENT.matcher(text.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("bad moment mark: " + text);
        }
        LocalDate day = anchor.plusDays(Long.parseLong(matcher.group(1)));
        return ZonedDateTime.of(day, LocalTime.parse(matcher.group(2)), SEOUL).format(OFFSET);
    }

    private static String read() {
        try (InputStream in = ProdShapeWorld.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing " + RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not read " + RESOURCE, e);
        }
    }
}
