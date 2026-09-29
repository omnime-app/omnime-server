package com.jaeychoi.omnime.domain.admin.home;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 한눈에의 서버 기록 집계. 뜻은 {@link Home}에 있다. */
public interface HomeMetricsRepository {

    long countSignups(MetricWindow window, boolean excludeTestUsers);

    long countActiveUsers(MetricWindow window, boolean excludeTestUsers);

    /** 사용자가 보낸 요청의 사람 수와 요청 수. */
    Tally userRequests(MetricWindow window, boolean excludeTestUsers);

    /** 기간 안에 만들어진 AI 제안 수와 그중 캘린더에 들어간 수. */
    ProposalTally proposals(MetricWindow window, boolean excludeTestUsers);

    List<HourlyActivity> byHour(MetricWindow window, boolean excludeTestUsers);

    record Tally(long users, long count) {}

    record ProposalTally(long proposals, long registered) {

        public double registrationRate() {
            return proposals == 0 ? 0d : (double) registered / proposals;
        }
    }
}
