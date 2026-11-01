package com.jaeychoi.omnime.infrastructure.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 점검 조회문 틀(설계 14절 L2). {@code prod-shape/invariants.sql}의 덩어리를 읽어 이름·까닭·조회문으로 돌려준다 — 하나하나가 "규칙을 어긴 줄"을
 * 고르고, 0줄이어야 통과다. 같은 파일을 운영 사본 연습(scripts/prod-rehearsal)이 psql로 그대로 돌린다.
 *
 * <p>점검을 더하거나 새 표 판으로 바꿔 끼우는 일은 SQL 파일만 고친다. 이 클래스는 모양("-- check:"·"-- why:"·SELECT 한 문장)만 안다.
 */
public final class ProdShapeChecks {

    private static final String RESOURCE = "/prod-shape/invariants.sql";
    /** 옮기기 전 스키마판(운영 사본 연습 ④ before가 돈다). 고정 데이터를 기준 버전에 넣은 직후 0줄이어야 한다. */
    private static final String BASELINE = "/prod-shape/invariants-baseline.sql";

    private static final String CHECK = "-- check:";
    private static final String WHY = "-- why:";

    /** 점검 하나. {@code sql}은 끝의 쌍반점을 뺀 SELECT 한 문장이다(줄 전체 주석은 빠져 있다). */
    public record Check(String name, String why, String sql) {

        /** 어긴 줄 수를 세는 조회문. 닫는 괄호를 새 줄에 둔다 — 마지막 줄 끝 주석이 괄호를 먹지 않게(04-check.sh와 같은 모양). */
        public String countSql() {
            return "SELECT COUNT(*) FROM (\n" + sql + "\n) broken";
        }
    }

    private ProdShapeChecks() {}

    public static List<Check> all() {
        return parse(read(RESOURCE));
    }

    /** 옮기기 전 스키마({@link ProdShapeWorld#SCHEMA_VERSION})판 점검. */
    public static List<Check> baseline() {
        return parse(read(BASELINE));
    }

    static List<Check> parse(String text) {
        List<Check> checks = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        String name = null;
        StringBuilder why = new StringBuilder();
        StringBuilder sql = new StringBuilder();
        for (String line : (text + "\n" + CHECK + " <end>").split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.startsWith(CHECK)) {
                if (name != null) {
                    checks.add(finish(name, why, sql));
                }
                name = trimmed.substring(CHECK.length()).strip();
                if (!name.equals("<end>") && !names.add(name)) {
                    throw new IllegalStateException("duplicate check name: " + name);
                }
                why.setLength(0);
                sql.setLength(0);
            } else if (name == null) {
                continue;
            } else if (trimmed.startsWith(WHY)) {
                why.append(trimmed.substring(WHY.length()).strip());
            } else if (trimmed.startsWith("--")) {
                // 줄 전체 주석: SELECT 앞이면 까닭에 잇고, 조회문 안이면 버린다 — 04-check.sh(awk)도 줄 전체 주석을 모두 버린다.
                if (sql.isEmpty()) {
                    why.append(' ').append(trimmed.substring(2).strip());
                }
            } else if (!trimmed.isEmpty()) {
                sql.append(line).append('\n');
            }
        }
        return List.copyOf(checks);
    }

    private static Check finish(String name, StringBuilder why, StringBuilder sql) {
        String statement = sql.toString().strip();
        if (statement.endsWith(";")) {
            statement = statement.substring(0, statement.length() - 1).strip();
        }
        if (statement.isEmpty() || statement.contains(";")) {
            throw new IllegalStateException("check " + name + " must be exactly one statement");
        }
        if (why.isEmpty()) {
            throw new IllegalStateException("check " + name + " has no why");
        }
        return new Check(name, why.toString().strip(), statement);
    }

    private static String read(String resource) {
        try (InputStream in = ProdShapeChecks.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not read " + resource, e);
        }
    }
}
