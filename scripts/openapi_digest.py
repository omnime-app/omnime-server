"""OpenAPI 스펙에서 에이전트용 엔드포인트 요약을 만든다.

전체 스펙은 $ref 체인 때문에 통째로 읽기엔 비싸다. 여기서는 한 엔드포인트를 한 블록으로
펼쳐서, 요청/응답 스키마를 참조 없이 바로 읽을 수 있게 한다.
"""

import json
import sys

MAX_DEPTH = 4


def resolve(schema, spec, depth=0):
    """$ref 를 따라가 실제 형태로 펼친다. 순환 참조는 깊이로 끊는다."""
    if not isinstance(schema, dict) or depth > MAX_DEPTH:
        return "..."
    if "$ref" in schema:
        name = schema["$ref"].rsplit("/", 1)[-1]
        target = spec.get("components", {}).get("schemas", {}).get(name)
        return resolve(target, spec, depth + 1) if target else name
    if schema.get("type") == "array":
        return [resolve(schema.get("items", {}), spec, depth + 1)]
    if schema.get("type") == "object" or "properties" in schema:
        return {k: resolve(v, spec, depth + 1) for k, v in schema.get("properties", {}).items()}
    if "enum" in schema:
        return " | ".join(str(v) for v in schema["enum"])
    fmt = schema.get("format")
    return f"{schema.get('type', 'any')}({fmt})" if fmt else schema.get("type", "any")


def json_content(content):
    """springdoc은 반환 타입이 명시되지 않으면 미디어 타입을 `*/*` 로 낸다. 둘 다 받는다."""
    if not content:
        return {}
    return content.get("application/json") or next(iter(content.values()), {})


def response_meaning(response):
    """@ApiResponse의 description. springdoc이 설명 없이 채우는 기본값(OK 등)은 정보가 없어 뺀다."""
    description = " ".join((response.get("description") or "").split())
    return "" if description in ("OK", "Created", "No Content", "default response") else description


def main(spec_path, out_path):
    spec = json.loads(open(spec_path, encoding="utf-8").read())
    info = spec.get("info", {})

    lines = [
        f"# {info.get('title', 'API')} — 엔드포인트 요약",
        "",
        f"OpenAPI {spec.get('openapi', '')} · 버전 {info.get('version', '')}",
        "",
        "**이 파일은 `scripts/export-openapi.sh`가 생성한다. 직접 고치지 말 것.**",
        "전체 스펙은 `api/openapi.json`에 있다. 여기서 엔드포인트를 찾고, 세부는 그쪽에서 본다.",
        "",
        "인증이 필요한 엔드포인트는 `Authorization: Bearer <accessToken>` 를 요구한다.",
        "",
    ]

    for path in sorted(spec.get("paths", {})):
        for method in ("get", "post", "put", "patch", "delete"):
            op = spec["paths"][path].get(method)
            if not op:
                continue
            lines.append(f"## {method.upper()} {path}")
            if op.get("summary"):
                lines.append(op["summary"])
            # security 가 빈 배열이면 공개, 없으면 전역 요구(=인증 필요)를 따른다.
            public = op.get("security") == []
            lines.append("인증: " + ("불필요 (공개)" if public else "필요 (Bearer)"))
            lines.append("")
            # 설명은 스펙 주석(@Operation description)에만 쓴다. 여기서 빠뜨리면 사람이 API.md를 손으로
            # 고치게 되고, 그 글은 다음 재생성에서 조용히 지워진다.
            description = (op.get("description") or "").strip()
            if description:
                lines.extend(line.rstrip() for line in description.splitlines())
                lines.append("")

            params = op.get("parameters") or []
            if params:
                lines.append("파라미터:")
                for p in params:
                    required = "필수" if p.get("required") else "선택"
                    kind = resolve(p.get("schema", {}), spec)
                    lines.append(f"- `{p['name']}` ({p.get('in')}, {required}): {kind}")
                lines.append("")

            body = json_content(op.get("requestBody", {}).get("content", {}))
            if body:
                lines.append("요청 본문:")
                lines.append("```json")
                lines.append(json.dumps(resolve(body.get("schema", {}), spec), ensure_ascii=False, indent=2))
                lines.append("```")
                lines.append("")

            for code in sorted(op.get("responses", {})):
                response = op["responses"][code]
                meaning = response_meaning(response)
                content = json_content(response.get("content", {}))
                if not content:
                    lines.append(f"응답 {code}: {meaning or '(본문 없음)'}")
                    continue
                lines.append(f"응답 {code}" + (f" ({meaning})" if meaning else "") + ":")
                lines.append("```json")
                lines.append(json.dumps(resolve(content.get("schema", {}), spec), ensure_ascii=False, indent=2))
                lines.append("```")
            lines.append("")

    open(out_path, "w", encoding="utf-8").write("\n".join(lines))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
