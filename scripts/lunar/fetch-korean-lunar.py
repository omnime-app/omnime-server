#!/usr/bin/env python3
"""한국 음력 달 자료를 한국천문연구원 음양력 정보(LrsrCldInfoService)에서 받아 파일로 만든다.

음력 계산은 우리가 하지 않는다(한국 음력은 한국 시각 기준이라 중국 농력과 하루·윤달 자리가 어긋난다). 이 스크립트가
`getSpcifyLunCalInfo`로 "음력 M월 1일"(평달 12 + 윤달 12)이 해마다 양력 며칠인지 받아(날 수는 다음 달 1일과의 차이), 음력 달
하나가 한 줄인 자료를 만든다. 서버와 앱은 이 파일을 똑같이 쓴다.

키는 명령에 넣지 않는다 — `--env-file`이 가리키는 파일에서 KASI_SERVICE_KEY 한 줄만 읽고, 출력·오류에 싣지 않는다.

    python3 scripts/lunar/fetch-korean-lunar.py --env-file secret/.env --out build/lunar/korean.json

표준 라이브러리만 쓴다.
"""

import argparse
import datetime as dt
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

BASE = "https://apis.data.go.kr/B090041/openapi/service/LrsrCldInfoService"
FIRST_LUNAR_YEAR = 1900
LAST_LUNAR_YEAR = 2100
ROWS = 500


def read_key(env_file):
    with open(env_file, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line.startswith("export "):
                line = line[len("export ") :]
            if line.startswith("KASI_SERVICE_KEY="):
                value = line.split("=", 1)[1].strip().strip('"').strip("'")
                if value:
                    return value
    sys.exit(f"{env_file}에 KASI_SERVICE_KEY 값이 없어요.")


def call(key, operation, params):
    # data.go.kr은 인코딩된 키와 디코딩된 키를 함께 준다. 이미 %가 들어 있으면 인코딩된 키라 다시 인코딩하지 않는다.
    encoded_key = key if "%" in key else urllib.parse.quote(key, safe="")
    query = urllib.parse.urlencode(params)
    url = f"{BASE}/{operation}?serviceKey={encoded_key}&{query}"
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url, timeout=30) as response:
                body = response.read()
            break
        except urllib.error.HTTPError as error:
            # 주소(키 포함)를 싣지 않는다.
            if attempt == 3:
                sys.exit(f"{operation} {params}: HTTP {error.code}")
        except urllib.error.URLError as error:
            if attempt == 3:
                sys.exit(f"{operation} {params}: {error.reason}")
        time.sleep(1 + attempt)
    root = ET.fromstring(body)
    code = root.findtext(".//resultCode") or root.findtext(".//returnReasonCode")
    if code not in ("00", "0"):
        message = root.findtext(".//resultMsg") or root.findtext(".//returnAuthMsg") or ""
        sys.exit(f"{operation} {params}: 결과 코드 {code} {message}")
    items = [{child.tag: (child.text or "").strip() for child in item} for item in root.iter("item")]
    total = int(root.findtext(".//totalCount") or 0)
    return items, total


def month_starts(key, month, leap, from_year, to_year):
    rows = []
    page = 1
    while True:
        items, total = call(
            key,
            "getSpcifyLunCalInfo",
            {
                "fromSolYear": from_year,
                "toSolYear": to_year,
                "lunMonth": f"{month:02d}",
                "lunDay": "01",
                "leapMonth": "윤" if leap else "평",
                "numOfRows": ROWS,
                "pageNo": page,
            },
        )
        rows.extend(items)
        if len(rows) >= total or not items:
            return rows
        page += 1
        time.sleep(0.1)


def probe(key):
    """양 끝 해를 한 번씩 불러 범위를 확인한다 — 활용가이드에 지원 연도가 적혀 있지 않다."""
    report = {}
    for year in (FIRST_LUNAR_YEAR, 2030, 2040, 2045, 2050, 2051, 2060, LAST_LUNAR_YEAR):
        items, _ = call(key, "getSpcifyLunCalInfo", {
            "fromSolYear": year, "toSolYear": year, "lunMonth": "01", "lunDay": "01", "leapMonth": "평",
            "numOfRows": 10, "pageNo": 1,
        })
        report[year] = len(items)
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--version", default=dt.date.today().isoformat() + ".1")
    args = parser.parse_args()
    key = read_key(args.env_file)

    ends = probe(key)
    print("범위 확인: " + ", ".join(f"{year}년 {count}건" for year, count in ends.items()))

    months = {}
    for month in range(1, 13):
        for leap in (False, True):
            # 음력 해의 달은 양력으로 다음 해에 걸칠 수 있어 양력 범위를 한 해 넓힌다.
            for row in month_starts(key, month, leap, FIRST_LUNAR_YEAR, LAST_LUNAR_YEAR + 1):
                lunar_year = int(row["lunYear"])
                if not FIRST_LUNAR_YEAR <= lunar_year <= LAST_LUNAR_YEAR:
                    continue
                is_leap = row.get("lunLeapmonth") == "윤"
                if is_leap != leap or int(row["lunMonth"]) != month or int(row["lunDay"]) != 1:
                    sys.exit(f"요청과 다른 줄이 왔어요: {month}월 {'윤' if leap else '평'} → {row}")
                start = dt.date(int(row["solYear"]), int(row["solMonth"]), int(row["solDay"]))
                # 이 오퍼레이션의 lunNday는 그 달의 날 수가 아니다(실측 11-02: 늘 1). 날 수는 다음 달 1일과의 차이로 센다.
                months[(lunar_year, month, is_leap)] = start
            print(f"{month:2d}월 {'윤' if leap else '평'} 받음")
            time.sleep(0.1)

    starts = sorted(months.items(), key=lambda entry: entry[1])
    # 다음 달 1일이 있어야 날 수를 안다. 자료의 마지막 달은 다음 달이 없어 뺀다.
    ordered = [
        (key_, (start, (starts[i + 1][1] - start).days)) for i, (key_, start) in enumerate(starts[:-1])
    ]
    # 끝 해는 그 해의 달이 모두 남은 마지막 음력 해다.
    complete_until = max(year for (year, month, leap), _ in ordered if month == 12 and not leap)
    ordered = [entry for entry in ordered if entry[0][0] <= complete_until]
    months = dict(ordered)
    # 검사 전에 받은 그대로를 남긴다(키 없음) — 맞지 않을 때 원인을 볼 수 있게.
    with open(args.out + ".raw.json", "w", encoding="utf-8") as f:
        json.dump([[y, m, 1 if leap else 0, start.isoformat(), days] for (y, m, leap), (start, days) in ordered], f)
    problems = []
    per_year = {}
    for (year, month, leap) in months:
        per_year.setdefault(year, []).append((month, leap))
    for year in range(FIRST_LUNAR_YEAR, complete_until + 1):
        count = len(per_year.get(year, []))
        if count not in (12, 13):
            problems.append(f"{year}년 음력 달이 {count}개예요")
        for month, leap in per_year.get(year, []):
            if leap and (month, False) not in per_year[year]:
                problems.append(f"{year}년 윤{month}월 앞에 평달이 없어요")
    odd = [(k, d) for k, (_, d) in months.items() if d not in (29, 30)]
    if odd:
        problems.append(f"29·30일이 아닌 달이 있어요(빠진 달일 수 있어요): {odd[:10]}")
    if problems:
        sys.exit("자료가 맞지 않아요:\n" + "\n".join(problems[:30]))

    data = {
        "calendar": "KOREAN",
        "version": args.version,
        "source": "한국천문연구원 음양력 정보 LrsrCldInfoService getSpcifyLunCalInfo",
        "fields": ["lunarYear", "lunarMonth", "leap", "solarStart", "days"],
        "from": FIRST_LUNAR_YEAR,
        "to": complete_until,
        "months": [[y, m, 1 if leap else 0, start.isoformat(), days] for (y, m, leap), (start, days) in ordered],
    }
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")
    leaps = sum(1 for (_, _, leap) in months if leap)
    print(f"끝: 음력 달 {len(months)}개(윤달 {leaps}개), {ordered[0][1][0]} ~ {ordered[-1][1][0]} → {args.out}")


if __name__ == "__main__":
    main()
