-- ISCT v4 온라인 3종(ISCT-50/S50/M50) 템플릿·문항·동의·공통코드 시드
-- SSOT: docs/project-management/attachments/isct_v4_forms.json (바이트 동일 classpath sct/isct_v4_forms.json)
-- 기존 v3 ADULT/ADOLESCENT/CHILD 시드·데이터는 변경하지 않음
-- @author MindGarden
-- @since 2026-12-02

-- 공통코드 SCT_FORM_TYPE 신규(기존 ADULT 등 유지)
INSERT INTO common_codes (
    tenant_id, code_group, code_value, code_label, korean_name, code_description,
    sort_order, is_active, is_deleted, version, created_at, updated_at
)
SELECT NULL, v.code_group, v.code_value, v.code_label, v.code_label, v.code_description,
       v.sort_order, TRUE, FALSE, 0, NOW(), NOW()
FROM (
    SELECT 'SCT_FORM_TYPE' AS code_group, 'ISCT-50' AS code_value, '아동·청소년용' AS code_label,
           'ISCT v4 아동·청소년용 온라인' AS code_description, 4 AS sort_order
    UNION ALL
    SELECT 'SCT_FORM_TYPE' AS code_group, 'ISCT-S50' AS code_value, '성인용(미혼·일반)' AS code_label,
           'ISCT v4 성인용(미혼·일반) 온라인' AS code_description, 5 AS sort_order
    UNION ALL
    SELECT 'SCT_FORM_TYPE' AS code_group, 'ISCT-M50' AS code_value, '성인 기혼자용' AS code_label,
           'ISCT v4 성인 기혼자용 온라인' AS code_description, 6 AS sort_order
) v
WHERE NOT EXISTS (
    SELECT 1 FROM common_codes c
    WHERE c.code_group = v.code_group
      AND c.code_value = v.code_value
      AND c.tenant_id IS NULL
      AND (c.is_deleted = 0 OR c.is_deleted IS NULL OR c.is_deleted = FALSE)
);

-- ===== ISCT-50 =====
INSERT INTO sct_form_templates (tenant_id, form_type, version, title, instruction_text, target_desc, header_fields_json, is_active, is_deleted, version_lock)
SELECT '', 'ISCT-50', 'v4', '문장완성검사지 (아동·청소년용)', '아래에는 앞부분만 쓰여 있고 뒷부분이 비어 있는 50개의 문장이 있습니다. 각 문장을 읽고 가장 먼저 떠오르는 생각이나 솔직한 느낌을 자유롭게 이어서 문장을 완성해 주세요. 학교 시험처럼 정해진 정답이나 틀린 답은 없습니다. 너무 오래 고민하지 말고 평소의 내 마음을 편안하게 적어주세요.', '아동·청소년용 (초등 고학년~고등학생)', '[{"label":"이름","placeholder":""},{"label":"성별 / 나이","placeholder":"남 · 여 / 만 ( )세"},{"label":"학교 / 학년","placeholder":""},{"label":"작성일","placeholder":"20 년 월 일"},{"label":"소요시간","placeholder":"약 20~30분"}]', 1, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sct_form_templates WHERE tenant_id = '' AND form_type = 'ISCT-50' AND version = 'v4');

INSERT INTO sct_form_items (form_template_id, item_no, prompt_text, domain_code, domain_label, valence, tense, allows_not_applicable, sort_order)
SELECT v.form_template_id, v.item_no, v.prompt_text, v.domain_code, v.domain_label, v.valence, v.tense, v.allows_not_applicable, v.sort_order
FROM (
  SELECT t.id AS form_template_id, x.item_no, x.prompt_text, x.domain_code, x.domain_label, x.valence, x.tense, x.allows_not_applicable, x.sort_order
  FROM sct_form_templates t
  JOIN (

    SELECT 1 AS item_no, '내가 기억하는 우리 집의 전체적인 분위기는' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 1 AS sort_order UNION ALL
    SELECT 2 AS item_no, '우리 집에서 가족끼리 말하지 않고 넘어가야 하는 규칙은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 2 AS sort_order UNION ALL
    SELECT 3 AS item_no, '내가 속상하거나 울고 싶을 때 엄마는 주로' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 3 AS sort_order UNION ALL
    SELECT 4 AS item_no, '내가 실수하거나 성적·기대에 못 미쳤을 때 아빠는 주로' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 4 AS sort_order UNION ALL
    SELECT 5 AS item_no, '엄마와 아빠 두 분 사이를 한마디로 표현하면' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 5 AS sort_order UNION ALL
    SELECT 6 AS item_no, '가족 안에서 내가 맡고 있는 역할은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 6 AS sort_order UNION ALL
    SELECT 7 AS item_no, '가족들을 떠올리면 내 마음 한구석에 드는 생각이나 감정은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 7 AS sort_order UNION ALL
    SELECT 8 AS item_no, '집에서 칭찬받거나 사랑받기 위해 내가 해야 하는 일은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 8 AS sort_order UNION ALL
    SELECT 9 AS item_no, '부모님과 닮고 싶지 않은데 가끔 내 모습에서 발견하는 점은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 9 AS sort_order UNION ALL
    SELECT 10 AS item_no, '조금 더 어렸던 나에게 지금 꼭 해주고 싶은 말은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·가족규칙 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 10 AS sort_order UNION ALL
    SELECT 11 AS item_no, '새로운 반이나 낯선 상황을 마주하면 나는 가장 먼저' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 11 AS sort_order UNION ALL
    SELECT 12 AS item_no, '다른 친구들보다 내가 유독 예민하게 신경 쓰는 부분은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 12 AS sort_order UNION ALL
    SELECT 13 AS item_no, '내가 기분이 좋거나 신날 때 주로 하는 행동은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 13 AS sort_order UNION ALL
    SELECT 14 AS item_no, '내 생각이나 계획대로 일이 풀리지 않을 때 머릿속에 떠오르는 생각은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 14 AS sort_order UNION ALL
    SELECT 15 AS item_no, '친구나 어른들이 보는 내 모습과 실제 내 속마음이 가장 다른 점은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 15 AS sort_order UNION ALL
    SELECT 16 AS item_no, '내가 나 자신에게 가장 엄격하게 굴거나 자책하는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 16 AS sort_order UNION ALL
    SELECT 17 AS item_no, '스트레스가 너무 쌓이면 내 몸이나 행동에 가장 먼저 나타나는 신호는' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 17 AS sort_order UNION ALL
    SELECT 18 AS item_no, '친구들과 함께 있을 때 내가 편한 순간과 불편해지는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 18 AS sort_order UNION ALL
    SELECT 19 AS item_no, '내가 누군가에게 서운하거나 화가 났을 때 겉으로 보이는 행동은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 19 AS sort_order UNION ALL
    SELECT 20 AS item_no, '방에 혼자 있거나 자유 시간이 주어졌을 때 나는 주로' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 기질·정서·인지·행동적 자기 특성 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 20 AS sort_order UNION ALL
    SELECT 21 AS item_no, '부모님이나 친구와 의견이 부딪힐 때 내가 가장 먼저 하는 행동은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 21 AS sort_order UNION ALL
    SELECT 22 AS item_no, '상대방의 말이나 행동이 답답하고 이해되지 않을 때 나는 속으로' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 22 AS sort_order UNION ALL
    SELECT 23 AS item_no, '내 속마음을 솔직하게 말하지 않고 꾹 참아 넘기는 이유는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 23 AS sort_order UNION ALL
    SELECT 24 AS item_no, '내가 가장 피하고 싶거나 무서워하는 관계의 모습은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 24 AS sort_order UNION ALL
    SELECT 25 AS item_no, '누군가 내 단점이나 실수를 지적할 때 나는 순간적으로' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 25 AS sort_order UNION ALL
    SELECT 26 AS item_no, '상처받지 않기 위해 내가 마음속에 치는 벽이나 행동은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 26 AS sort_order UNION ALL
    SELECT 27 AS item_no, '내 고집이나 생각을 내려놓고 상대방 입장을 받아들였던 기억은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 27 AS sort_order UNION ALL
    SELECT 28 AS item_no, '갈등이나 문제가 생겼을 때 상황을 풀어가기 위해 쓰는 나만의 방법은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 28 AS sort_order UNION ALL
    SELECT 29 AS item_no, '먼저 사과하거나 어른·친구에게 도움을 청하는 일은 나에게' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 29 AS sort_order UNION ALL
    SELECT 30 AS item_no, '친한 친구나 가족과 사이가 멀어질 위기가 오면 나는 결국' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 갈등 대처 방식, 유연성 및 방어 패턴 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 30 AS sort_order UNION ALL
    SELECT 31 AS item_no, '지금까지 힘들었던 순간들을 버텨낼 수 있게 해준 나만의 힘은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 31 AS sort_order UNION ALL
    SELECT 32 AS item_no, '내가 진짜 나답고 살아 있는 기분이 드는 순간은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 32 AS sort_order UNION ALL
    SELECT 33 AS item_no, '내 마음속에서 오랫동안 채워지지 않고 부족하다고 느끼는 것은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 33 AS sort_order UNION ALL
    SELECT 34 AS item_no, '주변 친구나 가족이 나에게 고마워하거나 인정해 주는 나의 장점은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 34 AS sort_order UNION ALL
    SELECT 35 AS item_no, '누구의 눈치도 보지 않고 온전히 나를 위해 선택할 수 있다면 나는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 35 AS sort_order UNION ALL
    SELECT 36 AS item_no, '내가 나 스스로를 가장 대견하거나 자랑스럽게 여겼던 때는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 36 AS sort_order UNION ALL
    SELECT 37 AS item_no, '다른 사람에게는 잘 베풀면서 정작 나 자신에게는 인색한 것은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 37 AS sort_order UNION ALL
    SELECT 38 AS item_no, '지금 내 삶에서 가장 든든한 버팀목이 되어주는 사람이나 대상은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 38 AS sort_order UNION ALL
    SELECT 39 AS item_no, '어른들이나 주변의 기대를 내려놓았을 때 보이는 진짜 내 모습은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 39 AS sort_order UNION ALL
    SELECT 40 AS item_no, '나에게 진짜 편안한 쉼과 충전이 되는 시간은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 내적 자원, 결핍 및 진정한 자기 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 40 AS sort_order UNION ALL
    SELECT 41 AS item_no, '지금까지 살아오면서 내가 가장 중요하게 지켜온 마음이나 약속은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 41 AS sort_order UNION ALL
    SELECT 42 AS item_no, '지금 내 삶에서 가장 해결하고 싶거나 고민되는 숙제는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 42 AS sort_order UNION ALL
    SELECT 43 AS item_no, '만약 지금의 걱정이나 어려움이 해결된다면 내 하루는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 43 AS sort_order UNION ALL
    SELECT 44 AS item_no, '어른이 된 미래의 내가 지금의 나를 만난다면 해줄 이야기는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 44 AS sort_order UNION ALL
    SELECT 45 AS item_no, '내가 조금 더 편안하고 자유로워지기 위해 내려놓아야 할 마음은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 45 AS sort_order UNION ALL
    SELECT 46 AS item_no, '내가 생각하는 ‘행복하고 좋은 삶’이란 결국' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 46 AS sort_order UNION ALL
    SELECT 47 AS item_no, '상담 선생님과 이야기하며 내가 가장 깊이 알고 싶은 내 모습은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 47 AS sort_order UNION ALL
    SELECT 48 AS item_no, '달라지고 싶지만 선뜻 용기를 내기 어렵게 만드는 걸림돌은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 48 AS sort_order UNION ALL
    SELECT 49 AS item_no, '그럼에도 불구하고 내가 앞으로 잘 해낼 수 있다고 믿는 이유는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 49 AS sort_order UNION ALL
    SELECT 50 AS item_no, '오늘 이 문장들을 채우면서 내 마음에 가장 크게 떠오른 생각은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 미래 조망 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 50 AS sort_order
  ) x
  WHERE t.tenant_id = '' AND t.form_type = 'ISCT-50' AND t.version = 'v4'
) v
WHERE NOT EXISTS (
  SELECT 1 FROM sct_form_items i WHERE i.form_template_id = v.form_template_id AND i.item_no = v.item_no
);

INSERT INTO sct_consent_templates (tenant_id, consent_type, form_type, version, title, body_text, is_active)
SELECT '', 'SENSITIVE_INFO', 'ISCT-50', 'handoff-2026-11-23', '실시 안내 및 동의(청소년)', '**실시 안내 및 동의**

이 쪽은 응답지와 분리하여 상담 기록에 보관할 수 있습니다.

**1. 실시 목적과 쓰임**

이 질문지는 마인드가든심리상담센터가 자체 제작한 상담 면담 질문지입니다. 응답은 담당 상담사가 면담과 함께 살펴봅니다. 응답을 거부하거나 도중에 중단할 수 있으며, 답하기를 원하지 않는 문항은 비워 두셔도 됩니다.

**2. 수집 항목과 민감정보 동의**

이 질문지를 실시하면 질문지 응답, 실시 날짜, 나이, 학교·학년을 수집합니다. 응답에는 심리·건강과 관련된 정보가 포함될 수 있으며, 이는 개인정보 보호법 제23조에 따른 민감정보에 해당합니다. 민감정보 처리에 동의하지 않을 권리가 있으며, 동의하지 않더라도 질문지 없이 상담을 진행할 수 있습니다.

**민감정보(심리·건강 관련 정보) 처리에 대한 동의**

- □ 동의함
- □ 동의하지 않음

만 14세 미만인 경우에는 법정대리인(보호자)의 동의가 필요합니다. 만 14세 이상 청소년의 보호자 동의 범위는 센터 규정을 따릅니다.

**3. 비밀보장**

이 질문지의 비밀보장과 그 예외는 상담 동의서에 안내한 기준을 따릅니다.

**4. 보관과 파기**

작성한 응답은 상담 기록과 같은 수준으로 잠가 보관합니다. 응답은 실시일로부터 1년간 보관한 뒤 파기합니다.

**5. 동의의 적용과 철회**

한 번 동의하면 철회할 때까지 이후 실시에도 적용됩니다. 동의는 언제든 철회할 수 있습니다.

**6. 서명**

- 본인    서명 __________    날짜 20____년 ____월 ____일
- 법정대리인(보호자)    서명 __________    관계 __________    날짜 20____년 ____월 ____일', 1
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM sct_consent_templates t
  WHERE t.tenant_id = '' AND t.consent_type = 'SENSITIVE_INFO'
    AND t.form_type = 'ISCT-50' AND t.version = 'handoff-2026-11-23'
);

-- ===== ISCT-S50 =====
INSERT INTO sct_form_templates (tenant_id, form_type, version, title, instruction_text, target_desc, header_fields_json, is_active, is_deleted, version_lock)
SELECT '', 'ISCT-S50', 'v4', '문장완성검사지 (성인용)', '아래에는 뒷부분이 비어 있는 50개의 문장이 있습니다. 각 문장을 읽고 가장 먼저 떠오르는 생각이나 솔직한 느낌을 이어서 문장을 완성해 주십시오. 정해진 정답이나 틀린 답은 없으며, 좋거나 바람직해 보이는 답을 찾으려 하기보다 원가족, 대인 및 친밀관계, 직장·학업·일상 활동 등에서 느끼는 진솔한 마음을 편안하게 적어주시면 됩니다.', '성인용 (미혼·일반 성인)', '[{"label":"이름","placeholder":""},{"label":"성별 / 연령","placeholder":"남 · 여 / 만 ( )세"},{"label":"직업 / 소속","placeholder":""},{"label":"작성일","placeholder":"20 년 월 일"},{"label":"소요시간","placeholder":"약 20~30분"}]', 1, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sct_form_templates WHERE tenant_id = '' AND form_type = 'ISCT-S50' AND version = 'v4');

INSERT INTO sct_form_items (form_template_id, item_no, prompt_text, domain_code, domain_label, valence, tense, allows_not_applicable, sort_order)
SELECT v.form_template_id, v.item_no, v.prompt_text, v.domain_code, v.domain_label, v.valence, v.tense, v.allows_not_applicable, v.sort_order
FROM (
  SELECT t.id AS form_template_id, x.item_no, x.prompt_text, x.domain_code, x.domain_label, x.valence, x.tense, x.allows_not_applicable, x.sort_order
  FROM sct_form_templates t
  JOIN (

    SELECT 1 AS item_no, '내가 기억하는 어린 시절 우리 집의 분위기는' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 1 AS sort_order UNION ALL
    SELECT 2 AS item_no, '우리 가족 안에서 말하지 않고 넘어가야 했던 암묵적인 규칙은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 2 AS sort_order UNION ALL
    SELECT 3 AS item_no, '내가 힘들거나 울고 싶을 때 어머니는 주로' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 3 AS sort_order UNION ALL
    SELECT 4 AS item_no, '내가 실수하거나 기대에 못 미쳤을 때 아버지는 주로' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 4 AS sort_order UNION ALL
    SELECT 5 AS item_no, '부모님 두 분 사이의 관계를 한마디로 표현하자면' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 5 AS sort_order UNION ALL
    SELECT 6 AS item_no, '가족 안에서 내가 맡아야만 했던 역할은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 6 AS sort_order UNION ALL
    SELECT 7 AS item_no, '성인이 된 지금 원가족을 떠올리면 내 마음 한구석에 남는 감정은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 7 AS sort_order UNION ALL
    SELECT 8 AS item_no, '내가 사랑받거나 인정받기 위해 우리 집에서 해야 했던 일은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 8 AS sort_order UNION ALL
    SELECT 9 AS item_no, '부모님과 닮고 싶지 않았지만 어느새 내 안에 자리 잡은 모습은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 9 AS sort_order UNION ALL
    SELECT 10 AS item_no, '원가족으로부터 정서적·경제적으로 독립해 나가는 과정에서 내가 느끼는 것은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 애착·독립 발달과제 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 10 AS sort_order UNION ALL
    SELECT 11 AS item_no, '연인 관계나 가까운 이성/친밀한 관계에서 내가 가장 중요하게 여기는 것은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 11 AS sort_order UNION ALL
    SELECT 12 AS item_no, '연인이나 좋아하는 사람과 가까워질수록 내 마음속에서 올라오는 불안이나 망설임은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 12 AS sort_order UNION ALL
    SELECT 13 AS item_no, '연애나 친밀한 관계가 깊어질 때 내가 반복해서 겪게 되는 패턴은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 13 AS sort_order UNION ALL
    SELECT 14 AS item_no, '직장이나 학교에서 상사·동료·선후배와 함께 일하거나 공부할 때 나는' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 14 AS sort_order UNION ALL
    SELECT 15 AS item_no, '동호회·취미 모임이나 사적인 대인관계에서 나는 주로 어떤 위치나 역할을 맡게 되냐면' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 15 AS sort_order UNION ALL
    SELECT 16 AS item_no, '여러 사람과 어울릴 때 내가 편안함을 느끼는 순간과 에너지를 소모하는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 16 AS sort_order UNION ALL
    SELECT 17 AS item_no, '직장·학업 성과나 주변의 기대에 못 미쳤다고 느낄 때 내 머릿속에 떠오르는 생각은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 17 AS sort_order UNION ALL
    SELECT 18 AS item_no, '사람들이 겉으로 보는 나의 모습과 실제 내 속마음이 가장 다른 점은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 18 AS sort_order UNION ALL
    SELECT 19 AS item_no, '내가 나 자신에 대해 가장 엄격한 잣대를 들이대거나 자책하는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 19 AS sort_order UNION ALL
    SELECT 20 AS item_no, '혼자만의 시간이나 독립적인 일상이 주어졌을 때 나는 주로' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 연인·대인관계 및 직장·학교·동호회 활동 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 20 AS sort_order UNION ALL
    SELECT 21 AS item_no, '새로운 일이나 낯선 상황을 마주하면 내 기질과 반응은 가장 먼저' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 21 AS sort_order UNION ALL
    SELECT 22 AS item_no, '남들보다 내가 유독 예민하게 반응하거나 에너지를 많이 쓰는 부분은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 22 AS sort_order UNION ALL
    SELECT 23 AS item_no, '기분이나 에너지가 들뜨고 빨라졌다가 갑자기 가라앉거나 공허해질 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 23 AS sort_order UNION ALL
    SELECT 24 AS item_no, '마음이 가라앉고 무기력하거나 불안·긴장이 높아질 때 내 일상에서 나타나는 변화는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 24 AS sort_order UNION ALL
    SELECT 25 AS item_no, '과거의 상처나 힘들었던 기억이 불쑥 떠오르거나 경계심이 높아질 때 나는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 25 AS sort_order UNION ALL
    SELECT 26 AS item_no, '스트레스가 한계치에 다다르면 내 몸이나 행동에 가장 먼저 나타나는 신호는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 26 AS sort_order UNION ALL
    SELECT 27 AS item_no, '술·담배·약물·게임·쇼핑·미디어 등 무언가에 기대거나 멈추기 어려워질 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 27 AS sort_order UNION ALL
    SELECT 28 AS item_no, '내 자신을 해치고 싶거나 모든 것을 놓아버리고 싶다는 생각이 스칠 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 28 AS sort_order UNION ALL
    SELECT 29 AS item_no, '규칙이나 약속을 어기거나 남에게 피해를 주면서도 개의치 않게 될 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 29 AS sort_order UNION ALL
    SELECT 30 AS item_no, '내가 누군가에게 서운함이나 화가 났을 때 겉으로 보이는 내 행동은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 30 AS sort_order UNION ALL
    SELECT 31 AS item_no, '연인·가족·직장 동료와 의견이 부딪힐 때 내가 가장 먼저 취하는 태도는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 31 AS sort_order UNION ALL
    SELECT 32 AS item_no, '내 감정을 솔직하게 말하기보다 참고 넘기거나 거리를 두게 되는 이유는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 32 AS sort_order UNION ALL
    SELECT 33 AS item_no, '갈등이나 위기가 올 때 내 생각이나 고집을 유연하게 조정했던 경험은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 33 AS sort_order UNION ALL
    SELECT 34 AS item_no, '타인에게 진심으로 도움을 요청하거나 내 약점을 드러내는 일은 나에게' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 34 AS sort_order UNION ALL
    SELECT 35 AS item_no, '살면서 겪은 크고 작은 어려움을 버텨낼 수 있게 해준 나만의 힘은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 35 AS sort_order UNION ALL
    SELECT 36 AS item_no, '내가 진심으로 나답다고 느끼며 살아 숨 쉬는 것 같은 순간은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 36 AS sort_order UNION ALL
    SELECT 37 AS item_no, '내 삶에서 오랫동안 채워지지 않고 비어 있다고 느끼는 갈증은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 37 AS sort_order UNION ALL
    SELECT 38 AS item_no, '주변 사람들이 나에게 고마워하거나 의지하는 나의 장점은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 38 AS sort_order UNION ALL
    SELECT 39 AS item_no, '누구의 눈치도 보지 않고 온전히 나를 위해 선택할 수 있다면 나는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 39 AS sort_order UNION ALL
    SELECT 40 AS item_no, '지금 내 삶에서 가장 든든한 버팀목이 되어주는 사람이나 대상은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 40 AS sort_order UNION ALL
    SELECT 41 AS item_no, '지금까지 살아오면서 내 인생에서 가장 중요하게 지켜온 가치는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 41 AS sort_order UNION ALL
    SELECT 42 AS item_no, '지금 내 삶에서 가장 해결하고 싶은 과제나 고민은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 42 AS sort_order UNION ALL
    SELECT 43 AS item_no, '앞으로의 일·진로·관계·삶의 방향을 떠올릴 때 내 마음속에 드는 생각은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 43 AS sort_order UNION ALL
    SELECT 44 AS item_no, '5년 후의 내가 지금의 나를 돌아본다면 꼭 해주고 싶은 이야기는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 44 AS sort_order UNION ALL
    SELECT 45 AS item_no, '내가 더 성숙하고 자유로워지기 위해 지금 내려놓아야 할 것은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 45 AS sort_order UNION ALL
    SELECT 46 AS item_no, '나에게 ‘좋은 삶’이란 결국' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 46 AS sort_order UNION ALL
    SELECT 47 AS item_no, '상담이나 자기 탐색을 통해 내가 가장 깊이 이해하고 싶은 나의 모습은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 47 AS sort_order UNION ALL
    SELECT 48 AS item_no, '변화하고 싶지만 선뜻 발걸음을 떼기 어렵게 만드는 마음속 걸림돌은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 48 AS sort_order UNION ALL
    SELECT 49 AS item_no, '그럼에도 불구하고 내가 앞으로 나아갈 수 있다고 믿는 이유는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 49 AS sort_order UNION ALL
    SELECT 50 AS item_no, '오늘 이 문장들을 채우면서 내 마음에 가장 크게 와닿은 생각은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 진로·생활 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 50 AS sort_order
  ) x
  WHERE t.tenant_id = '' AND t.form_type = 'ISCT-S50' AND t.version = 'v4'
) v
WHERE NOT EXISTS (
  SELECT 1 FROM sct_form_items i WHERE i.form_template_id = v.form_template_id AND i.item_no = v.item_no
);

INSERT INTO sct_consent_templates (tenant_id, consent_type, form_type, version, title, body_text, is_active)
SELECT '', 'SENSITIVE_INFO', 'ISCT-S50', 'handoff-2026-11-23', '실시 안내 및 동의(성인)', '**실시 안내 및 동의**

이 쪽은 응답지와 분리하여 상담 기록에 보관할 수 있습니다.

**1. 실시 목적과 쓰임**

이 질문지는 마인드가든심리상담센터가 자체 제작한 상담 면담 질문지입니다. 응답은 담당 상담사가 면담과 함께 살펴봅니다. 응답을 거부하거나 도중에 중단할 수 있으며, 답하기를 원하지 않는 문항은 비워 두셔도 됩니다.

**2. 수집 항목과 민감정보 동의**

이 질문지를 실시하면 질문지 응답, 실시 날짜, 나이를 수집합니다. 응답에는 심리·건강과 관련된 정보가 포함될 수 있으며, 이는 개인정보 보호법 제23조에 따른 민감정보에 해당합니다. 민감정보 처리에 동의하지 않을 권리가 있으며, 동의하지 않더라도 질문지 없이 상담을 진행할 수 있습니다.

**민감정보(심리·건강 관련 정보) 처리에 대한 동의**

- □ 동의함
- □ 동의하지 않음

**3. 비밀보장**

이 질문지의 비밀보장과 그 예외는 상담 동의서에 안내한 기준을 따릅니다.

**4. 보관과 파기**

작성한 응답은 상담 기록과 같은 수준으로 잠가 보관합니다. 응답은 실시일로부터 1년간 보관한 뒤 파기합니다.

**5. 동의의 적용과 철회**

한 번 동의하면 철회할 때까지 이후 실시에도 적용됩니다. 동의는 언제든 철회할 수 있습니다.

**6. 서명**

- 내담자    서명 __________    날짜 20____년 ____월 ____일', 1
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM sct_consent_templates t
  WHERE t.tenant_id = '' AND t.consent_type = 'SENSITIVE_INFO'
    AND t.form_type = 'ISCT-S50' AND t.version = 'handoff-2026-11-23'
);

-- ===== ISCT-M50 =====
INSERT INTO sct_form_templates (tenant_id, form_type, version, title, instruction_text, target_desc, header_fields_json, is_active, is_deleted, version_lock)
SELECT '', 'ISCT-M50', 'v4', '문장완성검사지 (성인 기혼자용)', '아래에는 앞부분만 적혀 있고 뒷부분이 비어 있는 50개의 문장이 있습니다. 각 문장을 읽고 가장 먼저 떠오르는 생각이나 솔직한 느낌을 편하게 이어서 완성해 주세요. 정답이나 틀린 답은 없으며, 평소의 내 마음을 있는 그대로 적어주시면 됩니다.', '성인 기혼자용', '[{"label":"이름","placeholder":""},{"label":"성별 / 연령","placeholder":"남 · 여 / 만 ( )세"},{"label":"결혼기간 / 자녀","placeholder":"( )년 / 무 · 유( 명)"},{"label":"작성일","placeholder":"20 년 월 일"},{"label":"직업","placeholder":""},{"label":"소요시간","placeholder":"약 20~30분"}]', 1, 0, 0
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sct_form_templates WHERE tenant_id = '' AND form_type = 'ISCT-M50' AND version = 'v4');

INSERT INTO sct_form_items (form_template_id, item_no, prompt_text, domain_code, domain_label, valence, tense, allows_not_applicable, sort_order)
SELECT v.form_template_id, v.item_no, v.prompt_text, v.domain_code, v.domain_label, v.valence, v.tense, v.allows_not_applicable, v.sort_order
FROM (
  SELECT t.id AS form_template_id, x.item_no, x.prompt_text, x.domain_code, x.domain_label, x.valence, x.tense, x.allows_not_applicable, x.sort_order
  FROM sct_form_templates t
  JOIN (

    SELECT 1 AS item_no, '내가 기억하는 어린 시절 우리 집의 분위기와 가족규칙은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 1 AS sort_order UNION ALL
    SELECT 2 AS item_no, '나의 원가족(부모·형제)과 지금 관계를 맺을 때 내 마음속에 드는 생각은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 2 AS sort_order UNION ALL
    SELECT 3 AS item_no, '부모님과 닮고 싶지 않았지만 결혼 후 내 모습이나 가정에서 발견하게 되는 점은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 3 AS sort_order UNION ALL
    SELECT 4 AS item_no, '시가(또는 처가) 식구들과 함께하거나 명절·가족행사를 마주할 때 내 마음은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 4 AS sort_order UNION ALL
    SELECT 5 AS item_no, '시가(또는 처가)와의 관계에서 가장 신경 쓰이거나 조율이 필요한 부분은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 5 AS sort_order UNION ALL
    SELECT 6 AS item_no, '원가족과 시가(처가) 사이에서 내가 서 있는 자리나 균형 잡기 어려운 점은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 6 AS sort_order UNION ALL
    SELECT 7 AS item_no, '내가 사랑받거나 인정받기 위해 가족 안에서 해야만 했던 역할은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 7 AS sort_order UNION ALL
    SELECT 8 AS item_no, '우리 가족 안에서 말하지 않고 넘어가야 했던 암묵적인 규칙은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 8 AS sort_order UNION ALL
    SELECT 9 AS item_no, '어린 시절·가정 내에서 겪었던 상처나 두려움이 지금도 영향을 미친다고 느껴질 때는' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 9 AS sort_order UNION ALL
    SELECT 10 AS item_no, '어린 시절이나 힘들었던 때의 나에게 지금 해주고 싶은 말은' AS prompt_text, 'PART_1' AS domain_code, '영역 Ⅰ. 원가족 역동과 시가(처가)·확대가족 관계 탐색 (1~10번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 10 AS sort_order UNION ALL
    SELECT 11 AS item_no, '배우자와의 관계를 한마디로 표현하거나 지금 가장 크게 느끼는 감정은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 11 AS sort_order UNION ALL
    SELECT 12 AS item_no, '배우자와 마음이 통하거나 가까워진다고 느낄 때는' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 12 AS sort_order UNION ALL
    SELECT 13 AS item_no, '배우자와의 관계에서 가장 서운하거나 답답하거나 두려워지는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 13 AS sort_order UNION ALL
    SELECT 14 AS item_no, '자녀(또는 양육·돌봄)를 대할 때 내 마음속에서 가장 많이 드는 생각이나 바람은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 14 AS sort_order UNION ALL
    SELECT 15 AS item_no, '자녀 양육이나 가족 돌봄을 하면서 힘겹거나 죄책감·부담감이 밀려올 때는' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 15 AS sort_order UNION ALL
    SELECT 16 AS item_no, '직장과 가정(가사·양육·관계)의 역할을 병행할 때 내가 가장 지치거나 흔들리는 점은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 16 AS sort_order UNION ALL
    SELECT 17 AS item_no, '직장에서 동료·상사·업무를 대할 때의 나와 가정에서의 나는 어떻게 다른가 하면' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 17 AS sort_order UNION ALL
    SELECT 18 AS item_no, '사람들이 겉으로 보는 나의 모습과 실제 내 속마음이 가장 다른 점은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 18 AS sort_order UNION ALL
    SELECT 19 AS item_no, '내가 나 자신에 대해 가장 엄격한 잣대를 들이대거나 자책하는 순간은' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 19 AS sort_order UNION ALL
    SELECT 20 AS item_no, '나만의 시간이나 개인적인 여유가 주어졌을 때 나는 주로' AS prompt_text, 'PART_2' AS domain_code, '영역 Ⅱ. 부부 관계, 자녀·양육 및 직장·일상 역할 환경 (11~20번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 20 AS sort_order UNION ALL
    SELECT 21 AS item_no, '새로운 일이나 환경 변화를 마주하면 내 기질과 반응은 가장 먼저' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 21 AS sort_order UNION ALL
    SELECT 22 AS item_no, '남들보다 내가 유독 예민하게 반응하거나 에너지를 많이 쓰는 부분은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 22 AS sort_order UNION ALL
    SELECT 23 AS item_no, '기분이나 에너지가 과도하게 높아졌다가 급격히 가라앉거나 짜증·무기력이 올 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 23 AS sort_order UNION ALL
    SELECT 24 AS item_no, '마음이 가라앉고 우울하거나 불안·긴장이 높아질 때 내 일상에서 나타나는 변화는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 24 AS sort_order UNION ALL
    SELECT 25 AS item_no, '과거의 충격이나 상처·폭력·갈등 기억이 떠오르거나 경계심이 높아질 때 나는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 25 AS sort_order UNION ALL
    SELECT 26 AS item_no, '스트레스나 부담이 한계치에 다다르면 내 몸이나 행동에 가장 먼저 나타나는 신호는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 26 AS sort_order UNION ALL
    SELECT 27 AS item_no, '술·약물·미디어·쇼핑·일중독 등 무언가에 기대거나 멈추기 어려워질 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 27 AS sort_order UNION ALL
    SELECT 28 AS item_no, '내 자신을 해치고 싶거나 모든 책임과 삶에서 사라지고 싶다는 생각이 들 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 28 AS sort_order UNION ALL
    SELECT 29 AS item_no, '규칙이나 약속을 무시하거나 타인에게 거칠게 대하게 될 때는' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 29 AS sort_order UNION ALL
    SELECT 30 AS item_no, '내가 누군가에게 서운함이나 분노가 쌓였을 때 겉으로 보이는 내 행동은' AS prompt_text, 'PART_3' AS domain_code, '영역 Ⅲ. 기질·정서(우울·불안·조울·PTSD) 및 위기·중독·반사회성 단서 (21~30번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 30 AS sort_order UNION ALL
    SELECT 31 AS item_no, '배우자·가족·시가/처가와 의견이 부딪힐 때 내가 가장 먼저 취하는 태도는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 31 AS sort_order UNION ALL
    SELECT 32 AS item_no, '내 감정을 솔직하게 말하기보다 참고 넘기거나 거리를 두게 되는 이유는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 32 AS sort_order UNION ALL
    SELECT 33 AS item_no, '갈등 상황에서 내 고집이나 입장을 내려놓고 조율하거나 수용했던 경험은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 33 AS sort_order UNION ALL
    SELECT 34 AS item_no, '배우자나 주변 사람에게 진심으로 도움을 요청하거나 내 약점을 보이는 일은 나에게' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 34 AS sort_order UNION ALL
    SELECT 35 AS item_no, '살면서 겪은 크고 작은 어려움을 버텨낼 수 있게 해준 나만의 힘은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 35 AS sort_order UNION ALL
    SELECT 36 AS item_no, '내가 진심으로 나답다고 느끼며 살아 숨 쉬는 것 같은 순간은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 36 AS sort_order UNION ALL
    SELECT 37 AS item_no, '내 삶에서 오랫동안 채워지지 않고 비어 있다고 느끼는 갈증은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 37 AS sort_order UNION ALL
    SELECT 38 AS item_no, '가족이나 주변 사람들이 나에게 고마워하거나 의지하는 나의 장점은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 38 AS sort_order UNION ALL
    SELECT 39 AS item_no, '누구의 눈치나 책임감도 내려놓고 온전히 나를 위해 선택할 수 있다면 나는' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 39 AS sort_order UNION ALL
    SELECT 40 AS item_no, '지금 내 삶에서 가장 든든한 버팀목이 되어주는 사람이나 대상은' AS prompt_text, 'PART_4' AS domain_code, '영역 Ⅳ. 갈등 대처, 유연성 및 내적 자원·결핍 탐색 (31~40번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 40 AS sort_order UNION ALL
    SELECT 41 AS item_no, '지금까지 살아오면서 내 인생에서 가장 중요하게 지켜온 가치는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 41 AS sort_order UNION ALL
    SELECT 42 AS item_no, '지금 내 삶에서 가장 해결하고 싶은 과제나 고민은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 42 AS sort_order UNION ALL
    SELECT 43 AS item_no, '앞으로의 부부·가족·자녀·일·노후 등 생애 방향을 떠올릴 때 내 마음속에 드는 생각은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 43 AS sort_order UNION ALL
    SELECT 44 AS item_no, '5년 후의 내가 지금의 나를 돌아본다면 꼭 해주고 싶은 이야기는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 44 AS sort_order UNION ALL
    SELECT 45 AS item_no, '내가 더 성숙하고 자유로워지기 위해 지금 내려놓아야 할 것은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 45 AS sort_order UNION ALL
    SELECT 46 AS item_no, '나에게 ‘좋은 삶’이란 결국' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 46 AS sort_order UNION ALL
    SELECT 47 AS item_no, '상담이나 자기 탐색을 통해 내가 가장 깊이 이해하고 싶은 나의 모습은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 47 AS sort_order UNION ALL
    SELECT 48 AS item_no, '변화하고 싶지만 선뜻 발걸음을 떼기 어렵게 만드는 마음속 걸림돌은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 48 AS sort_order UNION ALL
    SELECT 49 AS item_no, '그럼에도 불구하고 내가 앞으로 나아갈 수 있다고 믿는 이유는' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 49 AS sort_order UNION ALL
    SELECT 50 AS item_no, '오늘 이 문장들을 채우면서 내 마음에 가장 크게 와닿은 생각은' AS prompt_text, 'PART_5' AS domain_code, '영역 Ⅴ. 삶의 의미, 성인기 가족·생애 설계 및 상담 변화 동기 (41~50번)' AS domain_label, 'NEUTRAL' AS valence, 'PRESENT' AS tense, 0 AS allows_not_applicable, 50 AS sort_order
  ) x
  WHERE t.tenant_id = '' AND t.form_type = 'ISCT-M50' AND t.version = 'v4'
) v
WHERE NOT EXISTS (
  SELECT 1 FROM sct_form_items i WHERE i.form_template_id = v.form_template_id AND i.item_no = v.item_no
);

INSERT INTO sct_consent_templates (tenant_id, consent_type, form_type, version, title, body_text, is_active)
SELECT '', 'SENSITIVE_INFO', 'ISCT-M50', 'handoff-2026-11-23', '실시 안내 및 동의(성인)', '**실시 안내 및 동의**

이 쪽은 응답지와 분리하여 상담 기록에 보관할 수 있습니다.

**1. 실시 목적과 쓰임**

이 질문지는 마인드가든심리상담센터가 자체 제작한 상담 면담 질문지입니다. 응답은 담당 상담사가 면담과 함께 살펴봅니다. 응답을 거부하거나 도중에 중단할 수 있으며, 답하기를 원하지 않는 문항은 비워 두셔도 됩니다.

**2. 수집 항목과 민감정보 동의**

이 질문지를 실시하면 질문지 응답, 실시 날짜, 나이를 수집합니다. 응답에는 심리·건강과 관련된 정보가 포함될 수 있으며, 이는 개인정보 보호법 제23조에 따른 민감정보에 해당합니다. 민감정보 처리에 동의하지 않을 권리가 있으며, 동의하지 않더라도 질문지 없이 상담을 진행할 수 있습니다.

**민감정보(심리·건강 관련 정보) 처리에 대한 동의**

- □ 동의함
- □ 동의하지 않음

**3. 비밀보장**

이 질문지의 비밀보장과 그 예외는 상담 동의서에 안내한 기준을 따릅니다.

**4. 보관과 파기**

작성한 응답은 상담 기록과 같은 수준으로 잠가 보관합니다. 응답은 실시일로부터 1년간 보관한 뒤 파기합니다.

**5. 동의의 적용과 철회**

한 번 동의하면 철회할 때까지 이후 실시에도 적용됩니다. 동의는 언제든 철회할 수 있습니다.

**6. 서명**

- 내담자    서명 __________    날짜 20____년 ____월 ____일', 1
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM sct_consent_templates t
  WHERE t.tenant_id = '' AND t.consent_type = 'SENSITIVE_INFO'
    AND t.form_type = 'ISCT-M50' AND t.version = 'handoff-2026-11-23'
);

