package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;

/**
 * WebDAV {@code 207 Multi-Status} 응답. CalDAV의 PROPFIND와 REPORT가 모두 이 모양으로 답한다.
 *
 * <p>이름공간으로 읽는다. 접두사({@code d:}·{@code D:}·{@code cal:})는 서버마다 달라 그것으로 찾으면 다른
 * 서버에서 아무것도 못 읽는다.
 *
 * <p><b>외부 DTD와 엔티티를 끈다.</b> 응답은 남의 서버가 준 XML이다. 켜 두면 응답 하나로 우리 서버의
 * 파일을 읽게 하거나(XXE) 엔티티를 부풀려 메모리를 채울 수 있다.
 */
final class MultiStatus {

    static final String DAV = "DAV:";
    static final String CALDAV = "urn:ietf:params:xml:ns:caldav";

    private final List<Response> responses;

    private MultiStatus(List<Response> responses) {
        this.responses = responses;
    }

    /**
     * 바이트로 받는다. 문자열로 받으면 {@code Content-Type}에 문자셋이 없을 때 HTTP 기본값(ISO-8859-1)으로
     * 읽혀 한글 캘린더 이름이 깨진다. XML 파서는 선언({@code encoding="utf-8"})을 보고, 없으면 UTF-8로 읽는다.
     */
    static MultiStatus parse(byte[] xml) {
        Document document = document(xml);
        List<Response> responses = new ArrayList<>();
        NodeList nodes = document.getElementsByTagNameNS(DAV, "response");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element response = (Element) nodes.item(i);
            responses.add(new Response(text(child(response, DAV, "href")).orElse(""), okProps(response)));
        }
        return new MultiStatus(List.copyOf(responses));
    }

    List<Response> responses() {
        return responses;
    }

    /**
     * 응답 하나. {@code props}는 상태가 200인 {@code propstat}의 {@code prop}들이다 — 서버는 없는 속성을
     * 404 {@code propstat}으로 따로 알려 주고, 그것까지 읽으면 빈 값이 있는 값처럼 보인다.
     */
    record Response(String href, List<Element> props) {

        Optional<Element> prop(String namespace, String name) {
            for (Element prop : props) {
                Optional<Element> found = child(prop, namespace, name);
                if (found.isPresent()) {
                    return found;
                }
            }
            return Optional.empty();
        }

        Optional<String> propText(String namespace, String name) {
            return prop(namespace, name).flatMap(MultiStatus::text);
        }

        /** 속성 안의 {@code href} 하나(예: {@code current-user-principal}, {@code calendar-home-set}). */
        Optional<String> propHref(String namespace, String name) {
            return prop(namespace, name)
                    .flatMap(element -> child(element, DAV, "href"))
                    .flatMap(MultiStatus::text);
        }

        boolean isCalendar() {
            return prop(DAV, "resourcetype")
                    .flatMap(type -> child(type, CALDAV, "calendar"))
                    .isPresent();
        }
    }

    private static List<Element> okProps(Element response) {
        List<Element> props = new ArrayList<>();
        for (Element propstat : children(response, DAV, "propstat")) {
            String status = text(child(propstat, DAV, "status")).orElse("");
            if (status.contains(" 200 ")) {
                child(propstat, DAV, "prop").ifPresent(props::add);
            }
        }
        return props;
    }

    private static Optional<Element> child(Element parent, String namespace, String name) {
        List<Element> found = children(parent, namespace, name);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.getFirst());
    }

    private static List<Element> children(Element parent, String namespace, String name) {
        List<Element> found = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element element
                    && namespace.equals(element.getNamespaceURI())
                    && name.equals(element.getLocalName())) {
                found.add(element);
            }
        }
        return found;
    }

    private static Optional<String> text(Optional<Element> element) {
        return element.flatMap(MultiStatus::text);
    }

    private static Optional<String> text(Element element) {
        String value = element.getTextContent();
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }

    private static Document document(byte[] xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new InputSource(new ByteArrayInputStream(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new ExternalCalendarUnavailableException("Unreadable CalDAV multistatus response", e);
        }
    }
}
