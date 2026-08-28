package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.interpretation.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.ScheduleInterpretationService;

@RestController
@RequestMapping("/v1/schedule-interpretations")
public class InterpretationController {

    private final ScheduleInterpretationService service;

    public InterpretationController(ScheduleInterpretationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ScheduleDraft> interpret(@Valid @RequestBody Request request) {
        return ResponseEntity.ok(
                service.interpret(request.text(), request.imageUrls() == null ? List.of() : request.imageUrls()));
    }

    public record Request(@NotBlank String text, List<URI> imageUrls) {}
}
