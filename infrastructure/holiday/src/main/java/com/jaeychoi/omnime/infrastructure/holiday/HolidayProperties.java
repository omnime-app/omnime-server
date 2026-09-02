package com.jaeychoi.omnime.infrastructure.holiday;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 자격 증명이 없어도 기동은 돼야 한다 — {@code PushProperties}와 같은 정책이다. KASI 서비스 키는 아직
 * 어느 환경에도 없고, 없는 상태가 사고가 아니라 기본이다.
 *
 * <p><b>빈 문자열을 여기서 걸러야 한다.</b> {@code ${VAR:기본값}}은 변수가 <i>없을 때만</i> 기본값을
 * 쓴다. {@code .env}에 {@code KASI_SERVICE_KEY=}처럼 값 없이 적으면 빈 문자열이 그대로 들어와 기본값이
 * 무시된다. 비어 있는 것과 없는 것은 다르다.
 */
@ConfigurationProperties(prefix = "holiday")
public record HolidayProperties(Kasi kasi, Sync sync) {

    public HolidayProperties {
        kasi = kasi == null ? Kasi.unconfigured() : kasi;
        sync = sync == null ? Sync.defaults() : sync;
    }

    public record Kasi(String serviceKey, String baseUrl, Integer maxRows) {

        private static final String DEFAULT_BASE_URL =
                "https://apis.data.go.kr/B090041/openapi/service/SpcdeInfoService";

        /**
         * 한 해의 공휴일은 대체공휴일과 임시공휴일을 다 합쳐도 서른 건을 넘은 적이 없다. 100은 그
         * 여유이고, 넘칠 일이 없으므로 페이지를 넘기지 않는다 — 넘겨야 할 만큼 늘었다면 그건 우리가
         * 응답을 잘못 읽고 있다는 뜻이라 조용히 이어 붙일 일이 아니다.
         */
        private static final int DEFAULT_MAX_ROWS = 100;

        public Kasi {
            serviceKey = blankToNull(serviceKey);
            baseUrl = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.strip();
            maxRows = maxRows == null || maxRows <= 0 ? DEFAULT_MAX_ROWS : maxRows;
        }

        static Kasi unconfigured() {
            return new Kasi(null, null, null);
        }

        /** 서비스 키가 있어야 부를 수 있다. 없으면 어댑터를 만들지 않는다. */
        public boolean configured() {
            return serviceKey != null;
        }

        private static String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.strip();
        }

        /** 비밀값이 로그로 새지 않게 한다. record의 기본 {@code toString}은 모든 필드를 찍는다. */
        @Override
        public String toString() {
            return "Kasi[baseUrl=" + baseUrl + ", maxRows=" + maxRows + ", configured=" + configured() + "]";
        }
    }

    /** 주기 자체는 {@code @Scheduled}가 프로퍼티에서 직접 읽는다. 여기 다시 두면 값이 두 곳이 된다. */
    public record Sync(Integer yearsAhead) {

        /**
         * 올해와 내년. 12월에 다음 해 달력을 넘겨 보는 것이 정상 사용이라 올해만 받으면 1월이 빈다.
         * KASI는 다음 해 특일 정보를 대개 전년도 하반기에 올린다.
         */
        private static final int DEFAULT_YEARS_AHEAD = 1;

        public Sync {
            yearsAhead = yearsAhead == null || yearsAhead < 0 ? DEFAULT_YEARS_AHEAD : yearsAhead;
        }

        static Sync defaults() {
            return new Sync(null);
        }
    }
}
