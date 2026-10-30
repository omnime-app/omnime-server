package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;

/** 근무 규칙 저장소의 인메모리 대역. */
public class InMemoryRosterTemplates implements RosterTemplates {

    private final Map<UUID, RosterTemplate> templates = new LinkedHashMap<>();
    private final Set<UUID> deleted = new HashSet<>();

    @Override
    public synchronized void insert(RosterTemplate template) {
        templates.put(template.id(), template);
    }

    @Override
    public synchronized Optional<RosterTemplate> find(UUID teamId, UUID templateId) {
        return Optional.ofNullable(templates.get(templateId))
                .filter(template -> template.teamId().equals(teamId) && !deleted.contains(templateId));
    }

    @Override
    public synchronized List<RosterTemplate> listByTeam(UUID teamId) {
        return templates.values().stream()
                .filter(template -> template.teamId().equals(teamId) && !deleted.contains(template.id()))
                .toList();
    }

    @Override
    public synchronized boolean update(RosterTemplate template) {
        if (find(template.teamId(), template.id()).isEmpty()) {
            return false;
        }
        templates.put(template.id(), template);
        return true;
    }

    @Override
    public synchronized boolean softDelete(UUID teamId, UUID templateId, Instant now) {
        if (find(teamId, templateId).isEmpty()) {
            return false;
        }
        deleted.add(templateId);
        return true;
    }
}
