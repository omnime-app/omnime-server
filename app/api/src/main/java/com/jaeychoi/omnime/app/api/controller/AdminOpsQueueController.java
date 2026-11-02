package com.jaeychoi.omnime.app.api.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminOpsQueueApiSpec;
import com.jaeychoi.omnime.domain.admin.queue.InterpretationFailures;
import com.jaeychoi.omnime.domain.admin.queue.InterpretationQueueStatus;
import com.jaeychoi.omnime.domain.admin.queue.ListOpsQueues;
import com.jaeychoi.omnime.domain.admin.queue.OpsQueuePage;
import com.jaeychoi.omnime.domain.admin.queue.QueuedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.QueuedMarketingPush;
import com.jaeychoi.omnime.domain.admin.queue.QueuedRosterSolveRun;
import com.jaeychoi.omnime.domain.admin.queue.QueuedSupportCase;
import com.jaeychoi.omnime.domain.admin.queue.RosterQueueStatus;

import lombok.RequiredArgsConstructor;

/** 운영 상태판에서 줄을 누르면 보는 큐 목록. 읽기뿐이라 VIEWER 이상이다(표시 없음 — {@link AdminRoleInterceptor}). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/ops/queues")
public class AdminOpsQueueController implements AdminOpsQueueApiSpec {

    private final ListOpsQueues listOpsQueues;

    @Override
    @GetMapping("/interpretation-jobs")
    public OpsQueuePage<QueuedInterpretationJob> interpretationJobs(
            @RequestParam(required = false) InterpretationQueueStatus status) {
        return listOpsQueues.interpretationJobs(status);
    }

    @Override
    @GetMapping("/interpretation-jobs/failures")
    public InterpretationFailures interpretationFailures() {
        return listOpsQueues.interpretationFailures();
    }

    @Override
    @GetMapping("/roster-solve-runs")
    public OpsQueuePage<QueuedRosterSolveRun> rosterSolveRuns(
            @RequestParam(required = false) RosterQueueStatus status) {
        return listOpsQueues.rosterSolveRuns(status);
    }

    @Override
    @GetMapping("/support-cases")
    public OpsQueuePage<QueuedSupportCase> supportCases() {
        return listOpsQueues.supportCases();
    }

    @Override
    @GetMapping("/marketing-push")
    public OpsQueuePage<QueuedMarketingPush> marketingPush() {
        return listOpsQueues.marketingPush();
    }
}
