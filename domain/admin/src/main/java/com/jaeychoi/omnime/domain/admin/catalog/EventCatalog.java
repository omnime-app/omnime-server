package com.jaeychoi.omnime.domain.admin.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * 앱 이벤트 카탈로그 — 이벤트 이름·한국어 이름·뜻·속성·묶음·처음 보낸 앱 버전의 원천 하나({@code analytics/catalog.yml}).
 *
 * <p>콘솔의 이름표와 이벤트 탐색이 여기서 읽는다. <b>보기 위한 목록이지 막기 위한 목록이 아니다</b> — 수집(POST /v1/events)은 여기 없는
 * 이벤트도 받는다. 옛 앱이 보낸 이벤트를 잃지 않게 하려는 것이고, 그런 이벤트는 "분류 안 된 이벤트"로 보인다.
 *
 * <p>목록이 틀리면 서버가 뜰 때 깨진다: 같은 이름 두 번, 같은 속성 두 번, 없는 묶음, 모르는 형.
 */
public final class EventCatalog {

    static final String RESOURCE = "analytics/catalog.yml";

    private final List<CatalogGroup> groups;
    private final Map<String, CatalogEvent> events;

    private EventCatalog(List<CatalogGroup> groups, Map<String, CatalogEvent> events) {
        this.groups = List.copyOf(groups);
        this.events = events;
    }

    /** 이 서버에 함께 실린 목록. */
    public static EventCatalog bundled() {
        return Bundled.CATALOG;
    }

    static EventCatalog parse(InputStream yaml) {
        JsonNode root;
        try {
            root = new ObjectMapper(new YAMLFactory()).readTree(yaml);
        } catch (IOException e) {
            throw new IllegalStateException("event catalog is not valid YAML", e);
        }
        if (root == null) {
            throw new IllegalStateException("event catalog is empty");
        }
        List<CatalogGroup> groups = new ArrayList<>();
        Set<String> groupKeys = new HashSet<>();
        for (JsonNode node : root.path("groups")) {
            String key = required(node, "key", "group");
            if (!groupKeys.add(key)) {
                throw new IllegalStateException("event catalog group " + key + " appears twice");
            }
            groups.add(new CatalogGroup(key, node.path("name").asText("")));
        }
        Map<String, CatalogEvent> events = new LinkedHashMap<>();
        for (JsonNode node : root.path("events")) {
            CatalogEvent event = event(node, groupKeys);
            if (events.putIfAbsent(event.name(), event) != null) {
                throw new IllegalStateException("event catalog event " + event.name() + " appears twice");
            }
        }
        if (events.isEmpty()) {
            throw new IllegalStateException("event catalog has no events");
        }
        return new EventCatalog(groups, Collections.unmodifiableMap(events));
    }

    public List<CatalogGroup> groups() {
        return groups;
    }

    /** 모든 이벤트, 목록 차례로. */
    public List<CatalogEvent> events() {
        return List.copyOf(events.values());
    }

    public Set<String> names() {
        return events.keySet();
    }

    public Optional<CatalogEvent> find(String name) {
        return Optional.ofNullable(events.get(name));
    }

    private static CatalogEvent event(JsonNode node, Set<String> groupKeys) {
        String name = required(node, "name", "event");
        String group = node.path("group").asText("");
        if (!group.isEmpty() && !groupKeys.contains(group)) {
            throw new IllegalStateException("event catalog event " + name + " has unknown group " + group);
        }
        List<CatalogProperty> properties = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode property : node.path("properties")) {
            String propertyName = required(property, "name", "property of " + name);
            String type = property.path("type").asText("");
            if (!CatalogProperty.TYPES.contains(type)) {
                throw new IllegalStateException(
                        "event catalog property " + name + "." + propertyName + " has unknown type " + type);
            }
            if (!seen.add(propertyName)) {
                throw new IllegalStateException(
                        "event catalog property " + name + "." + propertyName + " appears twice");
            }
            properties.add(new CatalogProperty(
                    propertyName, type, property.path("koreanName").asText("")));
        }
        return new CatalogEvent(
                name,
                node.path("koreanName").asText(""),
                node.path("meaning").asText(""),
                group,
                node.path("since").asText(""),
                properties);
    }

    private static String required(JsonNode node, String field, String what) {
        String value = node.path(field).asText("");
        if (value.isBlank()) {
            throw new IllegalStateException("event catalog " + what + " has no " + field);
        }
        return value;
    }

    /** 처음 부를 때 한 번 읽는다. */
    private static final class Bundled {

        private static final EventCatalog CATALOG = load();

        private static EventCatalog load() {
            try (InputStream in = EventCatalog.class.getClassLoader().getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("event catalog " + RESOURCE + " is missing");
                }
                return parse(in);
            } catch (IOException e) {
                throw new IllegalStateException("event catalog " + RESOURCE + " could not be read", e);
            }
        }
    }
}
