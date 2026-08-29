package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.policy.GetCurrentPolicy;
import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyType;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;

@SecurityRequirements // 인증 없이 호출한다
@RestController
@RequestMapping("/v1/policies")
public class PolicyController {

    private final GetCurrentPolicy getCurrentPolicy;

    public PolicyController(GetCurrentPolicy getCurrentPolicy) {
        this.getCurrentPolicy = getCurrentPolicy;
    }

    @GetMapping("/{type}")
    public PolicyResponse current(@PathVariable String type) {
        Policy policy = getCurrentPolicy.current(PolicyType.fromPath(type));
        return PolicyResponse.from(policy);
    }

    public record PolicyResponse(UUID id, String type, String version, String content, Instant effectiveAt) {

        static PolicyResponse from(Policy policy) {
            return new PolicyResponse(
                    policy.id(), policy.type().path(), policy.version(), policy.content(), policy.effectiveAt());
        }
    }
}
