-- 테마 글자 대비를 4.5:1로 올린다(ThemeContrast). 3:1만 보던 때 밝은 테마 여럿이 4.0 안팎으로 통과했다.
-- 걸린 색만 같은 색 방향에서 검정 쪽으로 섞어 4.5:1을 넘긴 가장 가까운 값이다. 앱에 든 목록(ThemeCatalog.bundled)과 같은 값이다.
-- 칸마다 시드 값일 때만 바꾼다 — 관리자 화면에서 고친 칸은 건드리지 않는다. 그 칸이 4.5:1에 못 미치면
-- ListColorThemes가 그 테마를 목록에서 뺀다.

UPDATE color_themes SET holiday = '#BA5139', updated_at = now() WHERE id = 'latte' AND holiday = '#C2553D';
UPDATE color_themes SET text_secondary = '#846971', updated_at = now() WHERE id = 'sakura' AND text_secondary = '#8C7179';
UPDATE color_themes SET holiday = '#C83E59', updated_at = now() WHERE id = 'sakura' AND holiday = '#D64560';
UPDATE color_themes SET saturday = '#4C70B2', updated_at = now() WHERE id = 'sakura' AND saturday = '#5B7FD0';
UPDATE color_themes SET accent = '#BA4966', updated_at = now() WHERE id = 'sakura' AND accent = '#C44E6B';
UPDATE color_themes SET text_secondary = '#6E6B91', updated_at = now() WHERE id = 'lavender' AND text_secondary = '#716E94';
UPDATE color_themes SET holiday = '#BF4642', updated_at = now() WHERE id = 'lavender' AND holiday = '#D9534F';
UPDATE color_themes SET saturday = '#436EC0', updated_at = now() WHERE id = 'lavender' AND saturday = '#4F7AD8';
UPDATE color_themes SET text_secondary = '#55776D', updated_at = now() WHERE id = 'mint' AND text_secondary = '#5F8177';
UPDATE color_themes SET holiday = '#BE4A3E', updated_at = now() WHERE id = 'mint' AND holiday = '#D6564A';
UPDATE color_themes SET saturday = '#3972B4', updated_at = now() WHERE id = 'mint' AND saturday = '#3F78C0';
UPDATE color_themes SET accent = '#237E61', updated_at = now() WHERE id = 'mint' AND accent = '#23886B';
UPDATE color_themes SET text_secondary = '#7B685B', updated_at = now() WHERE id = 'clay' AND text_secondary = '#806D60';
UPDATE color_themes SET saturday = '#486D9E', updated_at = now() WHERE id = 'clay' AND saturday = '#4D72A8';
UPDATE color_themes SET accent = '#A4552F', updated_at = now() WHERE id = 'clay' AND accent = '#A8572F';
UPDATE color_themes SET holiday = '#C04741', updated_at = now() WHERE id = 'sky' AND holiday = '#D2504A';
UPDATE color_themes SET accent = '#8B6E12', updated_at = now() WHERE id = 'butter' AND accent = '#9A7A12';
