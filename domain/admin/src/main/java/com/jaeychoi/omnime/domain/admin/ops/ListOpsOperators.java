package com.jaeychoi.omnime.domain.admin.ops;

import java.util.List;

import lombok.RequiredArgsConstructor;

/** 운영 채널 화면의 목록(OPERATOR 이상) — 짝을 맺을 수 있는 관리자 전부와 그 짝. */
@RequiredArgsConstructor
public class ListOpsOperators {

    private final OpsOperatorLinks links;

    public List<OpsOperatorLink> list() {
        return links.list();
    }
}
