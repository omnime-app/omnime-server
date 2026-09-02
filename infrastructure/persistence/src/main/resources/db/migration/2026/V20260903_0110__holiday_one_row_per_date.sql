-- 한 날짜에 한 행이다. 유니크 키에서 이름을 뺀다.
--
-- 이름을 키에 넣었던 이유는 하루에 공휴일이 둘일 수 있어서였다(2025-05-05는 어린이날이면서
-- 부처님오신날이었다). 그런데 그 키는 **같은 공휴일을 다르게 부르는 것**까지 다른 행으로 만든다.
-- 시드가 '3·1절'로 넣은 날에 KASI가 '삼일절'을 주면서 2026-03-01에 행이 두 벌 남았고, 달력에는
-- 빨간 점이 두 개 찍혔다.
--
-- 하루에 둘인 진짜 공휴일은 **저장하기 전에 하나로 합친다**(SyncHolidays). 표에서 풀 문제가 아니라
-- 들어오는 값에서 풀 문제였다 — 출처는 한 날짜를 여러 줄로 주지만 달력이 그리는 것은 하루 한 칸이다.
--
-- 이미 쌓인 중복은 **가장 늦게 갱신된 것만 남긴다.** 시드는 마이그레이션 시각에 멈춰 있고 동기화가
-- 건드린 행은 그보다 늦으므로, 이 규칙이 곧 "출처가 시드를 이긴다"가 된다. 남은 이름이 어느 쪽이든
-- 다음 동기화가 다시 덮으므로 여기서는 행 수만 맞추면 된다.
DELETE FROM holidays a
USING holidays b
WHERE a.country = b.country
  AND a.date = b.date
  AND (a.updated_at, a.id) < (b.updated_at, b.id);

ALTER TABLE holidays DROP CONSTRAINT holidays_country_date_name_key;
ALTER TABLE holidays ADD CONSTRAINT holidays_country_date_key UNIQUE (country, date);
