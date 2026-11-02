package com.jaeychoi.omnime.domain.schedule.lunar;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

/**
 * 한 나라 음력의 달 자료 — 음력 달마다 그 달 1일의 양력 날과 날 수(29·30). <b>음력은 우리가 셈하지 않는다</b>(한국 음력은 한국 시각
 * 기준이라 중국 농력과 하루·윤달 자리가 어긋난다, 공휴일 마이그레이션 {@code V20260903_1716}). 한국천문연구원 음양력 정보에서 받은 자료
 * 파일({@code lunar/korean.json}, 판 번호가 붙음, {@code scripts/lunar/fetch-korean-lunar.py})을 읽어 찾아보기만 한다. 앱은 같은 파일을
 * 앱 묶음에 넣고, 두 쪽 시험이 같은 해시를 확인한다.
 *
 * <p>바뀌지 않는 참조 자료라 시간대 자료(tzdb)처럼 처음 쓸 때 한 번 읽어 프로세스가 끝날 때까지 둔다 — 회차 엔진({@code ScheduleOccurrences})은
 * 서른 곳 넘게서 값으로 만들어지므로 주입하지 않고 여기서 찾는다.
 *
 * <p>자료 범위는 파일이 덮는 음력 해({@link #firstYear()}~{@link #lastYear()})다. 그 밖의 양력 날에는 음력 날이 없다.
 */
@Slf4j
public final class LunarCalendar {

    private static final Map<LunarCalendarKind, LunarCalendar> LOADED =
            Collections.synchronizedMap(new EnumMap<>(LunarCalendarKind.class));

    private final LunarCalendarKind kind;
    private final String version;
    private final int firstYear;
    private final int lastYear;
    /** 양력 1일 차례. */
    private final List<LunarMonth> months;

    private final Map<Key, LunarMonth> byKey;
    private final AtomicBoolean warnedOutOfRange = new AtomicBoolean();

    private record Key(int year, int month, boolean leap) {}

    LunarCalendar(LunarCalendarKind kind, String version, int firstYear, int lastYear, List<LunarMonth> months) {
        this.kind = kind;
        this.version = version;
        this.firstYear = firstYear;
        this.lastYear = lastYear;
        this.months = List.copyOf(months);
        Map<Key, LunarMonth> keys = new HashMap<>();
        for (LunarMonth month : this.months) {
            keys.put(new Key(month.year(), month.month(), month.leap()), month);
        }
        this.byKey = Map.copyOf(keys);
        requireContinuous();
    }

    /** 그 달력의 자료. 처음 부를 때 클래스패스의 파일을 읽는다. */
    static LunarCalendar of(LunarCalendarKind kind) {
        return LOADED.computeIfAbsent(kind, LunarCalendar::load);
    }

    public LunarCalendarKind kind() {
        return kind;
    }

    /** 자료 파일의 판 번호(예: {@code 2026-11-02.1}). */
    public String version() {
        return version;
    }

    /** 자료가 덮는 첫 음력 해. */
    public int firstYear() {
        return firstYear;
    }

    /** 자료가 덮는 끝 음력 해. */
    public int lastYear() {
        return lastYear;
    }

    public List<LunarMonth> months() {
        return months;
    }

    /** 그 양력 날을 품은 음력 달. 자료 범위 밖이면 비어 있다. */
    public Optional<LunarMonth> monthContaining(LocalDate solar) {
        int low = 0;
        int high = months.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            LunarMonth month = months.get(middle);
            if (solar.isBefore(month.solarStart())) {
                high = middle - 1;
            } else if (!solar.isBefore(month.solarEnd())) {
                low = middle + 1;
            } else {
                return Optional.of(month);
            }
        }
        return Optional.empty();
    }

    /** 그 양력 날의 음력 날. 자료 범위 밖이면 비어 있다. */
    public Optional<LunarDate> lunarOf(LocalDate solar) {
        return monthContaining(solar)
                .map(month -> new LunarDate(
                        month.year(),
                        month.month(),
                        (int) (solar.toEpochDay() - month.solarStart().toEpochDay()) + 1,
                        month.leap()));
    }

    /** 그 음력 해의 그 달. 그해에 그 윤달이 없거나 자료 범위 밖이면 비어 있다. */
    public Optional<LunarMonth> month(int year, int month, boolean leap) {
        return Optional.ofNullable(byKey.get(new Key(year, month, leap)));
    }

    /**
     * 자료 범위 밖의 날을 회차로 짚었다 — 그 해 회차는 만들지 않는다. 같은 말이 회차마다 쌓이지 않게 프로세스에서 한 번만 남긴다.
     */
    void warnOutOfRangeOnce(LocalDate solar) {
        if (warnedOutOfRange.compareAndSet(false, true)) {
            log.warn(
                    "Lunar occurrence asked for {} outside the {} lunar data (lunar years {}..{}, version {}); no occurrence",
                    solar,
                    kind,
                    firstYear,
                    lastYear,
                    version);
        }
    }

    /** 달이 빈틈 없이 이어지는가 — 받은 자료에서 달이 빠졌으면 회차가 조용히 사라진다. 읽을 때 한 번 본다. */
    private void requireContinuous() {
        if (months.isEmpty()) {
            throw new IllegalStateException("lunar data " + kind + " has no months");
        }
        for (int i = 1; i < months.size(); i++) {
            if (!months.get(i - 1).solarEnd().equals(months.get(i).solarStart())) {
                throw new IllegalStateException("lunar data " + kind + " has a gap before " + months.get(i));
            }
        }
        if (months.getFirst().year() != firstYear || months.getLast().year() != lastYear) {
            throw new IllegalStateException("lunar data " + kind + " range does not match its months");
        }
    }

    static LunarCalendar parse(LunarCalendarKind kind, InputStream in) throws IOException {
        JsonNode root = new ObjectMapper().readTree(in);
        if (!kind.name().equals(root.path("calendar").asText())) {
            throw new IllegalStateException("lunar data " + kind.resource() + " is not " + kind);
        }
        List<LunarMonth> months = new ArrayList<>();
        for (JsonNode row : root.path("months")) {
            months.add(new LunarMonth(
                    row.get(0).asInt(),
                    row.get(1).asInt(),
                    row.get(2).asInt() == 1,
                    LocalDate.parse(row.get(3).asText()),
                    row.get(4).asInt()));
        }
        return new LunarCalendar(
                kind,
                root.path("version").asText(),
                root.path("from").asInt(),
                root.path("to").asInt(),
                months);
    }

    private static LunarCalendar load(LunarCalendarKind kind) {
        try (InputStream in = LunarCalendar.class.getClassLoader().getResourceAsStream(kind.resource())) {
            if (in == null) {
                throw new IllegalStateException("lunar data " + kind.resource() + " is missing");
            }
            return parse(kind, in);
        } catch (IOException e) {
            throw new IllegalStateException("lunar data " + kind.resource() + " could not be read", e);
        }
    }
}
