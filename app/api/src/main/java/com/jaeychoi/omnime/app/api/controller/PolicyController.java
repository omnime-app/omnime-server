package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.policy.GetCurrentPolicy;
import com.jaeychoi.omnime.domain.policy.ListPolicyVersions;
import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicySummary;
import com.jaeychoi.omnime.domain.policy.PolicyType;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;

@SecurityRequirements // 인증 없이 호출한다
@RestController
@RequestMapping("/v1/policies")
public class PolicyController {

    private final GetCurrentPolicy getCurrentPolicy;
    private final ListPolicyVersions listPolicyVersions;

    public PolicyController(GetCurrentPolicy getCurrentPolicy, ListPolicyVersions listPolicyVersions) {
        this.getCurrentPolicy = getCurrentPolicy;
        this.listPolicyVersions = listPolicyVersions;
    }

    @GetMapping("/{type}")
    public PolicyResponse current(@PathVariable String type) {
        Policy policy = getCurrentPolicy.current(PolicyType.fromPath(type));
        return PolicyResponse.from(policy);
    }

    @GetMapping("/{type}/versions")
    public List<PolicyVersionResponse> versions(@PathVariable String type) {
        return listPolicyVersions.versions(PolicyType.fromPath(type)).stream()
                .map(PolicyVersionResponse::from)
                .toList();
    }

    public record PolicyResponse(UUID id, String type, String version, String content, Instant effectiveAt) {

        static PolicyResponse from(Policy policy) {
            return new PolicyResponse(
                    policy.id(), policy.type().path(), policy.version(), policy.content(), policy.effectiveAt());
        }
    }

    public record PolicyVersionResponse(UUID id, String version, Instant effectiveAt) {

        static PolicyVersionResponse from(PolicySummary summary) {
            return new PolicyVersionResponse(summary.id(), summary.version(), summary.effectiveAt());
        }
    }
}
