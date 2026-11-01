package com.jaeychoi.omnime.app.api.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminOpsWorkerApiSpec;
import com.jaeychoi.omnime.domain.admin.worker.ListWorkerRuns;
import com.jaeychoi.omnime.domain.admin.worker.WorkerBoard;

import lombok.RequiredArgsConstructor;

/** 운영 상태판의 워커 표. 읽기뿐이라 VIEWER 이상이다(표시 없음 — {@link AdminRoleInterceptor}). */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/ops/workers")
public class AdminOpsWorkerController implements AdminOpsWorkerApiSpec {

    private final ListWorkerRuns listWorkerRuns;

    @Override
    @GetMapping
    public WorkerBoard list() {
        return listWorkerRuns.list();
    }
}
