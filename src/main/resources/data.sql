with seed as (
    insert into wedding_demo_seed(name) values ('vendors') on conflict do nothing returning name
)
insert into wedding_vendors(body)
select jsonb_build_object(
    'name', '샘플 웨딩홀 ' || sample.label, 'type', 'HALL', 'region', '서울',
    'description', '기능 확인용 가상 업체', 'isSample', true, 'source', '기능 검증용 가상 데이터',
    'verifiedDate', '2026-11-01', 'published', sample.published, 'address', null, 'phone', null, 'website', null,
    'referencePrice', sample.price, 'priceBasis', sample.basis
)
from seed cross join (values ('A', true, 1000000, '대관료'), ('B', true, null, null), ('C', false, null, null))
    as sample(label, published, price, basis);

insert into wedding_users(id, username, role, password_hash) values
    (1, 'user01', 'USER', decode('50bb98edaecea8309dbb73fea9d09957dbde2a6dafcafe0eeaab2d7d16869b77', 'hex')),
    (2, 'admin', 'ADMIN', decode('56098fb81d49f139b2a68c9b6e03d0c5f68b7b9592ec4f55dfe6a76e1e3b5ca8', 'hex'))
on conflict do nothing;

with seed as (
    insert into wedding_demo_seed(name) values ('graduation-demo-v1')
    on conflict do nothing returning name
), vendors as (
    insert into wedding_vendors(body)
    select jsonb_build_object(
        'name', v.name, 'type', v.type, 'region', v.region, 'address', v.address,
        'description', v.description, 'referencePrice', v.price, 'priceBasis', v.basis,
        'published', v.published, 'isSample', true, 'source', '졸업 프로젝트 시연용 가상 업체',
        'verifiedDate', '2026-12-01', 'phone', null, 'website', null
    )
    from seed cross join (values
    ('아르보 웨딩 컨벤션', 'HALL', '서울', '서울 마포구', '통창으로 채광이 들어오는 단독 홀. 토요일 오후는 예식 간격 90분, 식대 별도.', 4200000, '대관료', true),
    ('오르메르 가든홀', 'HALL', '경기', '경기 성남시 분당구', '실내 연회장과 야외 가든을 함께 사용하는 예식장. 우천 시 실내 진행 가능.', 3500000, '대관료', true),
    ('루엔느 채플', 'HALL', '서울', '서울 송파구', '높은 천장과 어두운 조명의 채플형 홀. 생화 장식과 주차 조건은 상담 시 확인.', 5600000, '대관료', true),
    ('브리안 리버홀', 'HALL', '부산', '부산 해운대구', '바다를 바라보는 피로연 공간. 150~220명 규모 예식에 적합.', 3800000, '대관료', true),
    ('포레누아 하우스', 'HALL', '인천', '인천 연수구', '한 타임에 한 팀만 진행하는 하우스 웨딩. 소규모 가족 식사 가능.', 2900000, '대관료', true),
    ('모노결 스튜디오', 'STUDIO', '서울', '서울 성동구', '자연광 인물 촬영 중심. 의상 3벌, 보정본 20장 구성.', 1250000, '촬영 기본 패키지', true),
    ('온프레임 스튜디오', 'STUDIO', '경기', '경기 고양시 일산동구', '실내 세트와 옥상 촬영을 한 번에 진행. 원본 비용은 별도.', 980000, '촬영 기본 패키지', true),
    ('이브레 포토룸', 'STUDIO', '서울', '서울 용산구', '흑백 인물과 필름 무드 촬영. 야외 이동 촬영은 별도 상담.', 1550000, '촬영 기본 패키지', true),
    ('먼빛 사진관', 'STUDIO', '부산', '부산 수영구', '광안리 인근에서 일몰 스냅 촬영. 날씨가 좋지 않으면 일정 조정 가능.', 870000, '촬영 기본 패키지', true),
    ('라운드컷 스튜디오', 'STUDIO', '대전', '대전 유성구', '두 시간 소규모 촬영 위주. 보정본은 약 4주 뒤 전달.', 790000, '촬영 기본 패키지', true),
    ('아벨린 브라이덜', 'DRESS', '서울', '서울 강남구', '실크와 미카도 소재 중심. 피팅은 평일 예약제로 운영.', 1800000, '본식 드레스 1벌 대여', true),
    ('벨루아 드레스 아틀리에', 'DRESS', '서울', '서울 강남구', '레이스와 비즈 라인 비중이 높음. 베일과 기본 액세서리 포함.', 2450000, '본식 드레스 1벌 대여', true),
    ('아틀리에 서린', 'DRESS', '경기', '경기 수원시 영통구', '미니멀한 A라인 중심. 본식 드레스와 2부 의상 패키지 상담 가능.', 1350000, '본식 드레스 1벌 대여', true),
    ('엘라빈 브라이덜', 'DRESS', '부산', '부산 부산진구', '클래식 실루엣 위주. 피팅 비용과 지정 드레스 추가금은 별도.', 1480000, '본식 드레스 1벌 대여', true),
    ('메종 오브린', 'DRESS', '대구', '대구 중구', '수입 드레스 위주로 시즌에 따라 라인업이 달라져 가격은 상담 후 안내.', null, null, true),
    ('로제온 뷰티룸', 'MAKEUP', '서울', '서울 강남구', '은은한 피부 표현과 낮은 번 스타일에 강점. 이른 아침 예약은 추가금 있음.', 680000, '신랑·신부 본식 헤어·메이크업', true),
    ('결브로우 메이크업', 'MAKEUP', '서울', '서울 마포구', '자연스러운 색조와 눈썹 디자인 중심. 혼주 메이크업 동시 예약 가능.', 540000, '신랑·신부 본식 헤어·메이크업', true),
    ('오후빛 헤어메이크업', 'MAKEUP', '경기', '경기 성남시 분당구', '촬영과 본식 스타일을 따로 상담. 헤어피스와 출장비는 별도.', 490000, '신랑·신부 본식 헤어·메이크업', true),
    ('누아브 메이크업', 'MAKEUP', '부산', '부산 해운대구', '야외 예식용 지속력 메이크업과 업스타일 제공.', 520000, '신랑·신부 본식 헤어·메이크업', true),
    ('라엔 뷰티살롱', 'MAKEUP', '인천', '인천 연수구', '가족 예식 위주. 신랑 헤어 세팅과 신부 헤어 장식 포함.', 450000, '신랑·신부 본식 헤어·메이크업', false)
    ) as v(name, type, region, address, description, price, basis, published)
    returning id, body
), favorites as (
    insert into wedding_favorites(owner_id, vendor_id)
    select u.id, v.id
    from vendors v cross join wedding_users u
    where u.username = 'user01' and v.body->>'name' in
        ('아르보 웨딩 컨벤션', '모노결 스튜디오', '아벨린 브라이덜', '로제온 뷰티룸')
    on conflict do nothing
)
insert into wedding_personal(owner_id, kind, body)
select u.id, p.kind, p.body
from seed cross join wedding_users u cross join (values
    ('tasks', '{"title":"양가 하객 예상 인원 정리","dueDate":"2026-11-28","completed":true}'::jsonb),
    ('tasks', '{"title":"예식장 계약서와 주차 조건 확인","dueDate":"2026-12-02","completed":true}'::jsonb),
    ('tasks', '{"title":"스튜디오 촬영 콘셉트 정하기","dueDate":"2026-12-13","completed":false}'::jsonb),
    ('tasks', '{"title":"본식 드레스 첫 피팅","dueDate":"2027-01-09","completed":false}'::jsonb),
    ('tasks', '{"title":"혼주 헤어·메이크업 시간 예약","dueDate":"2027-02-06","completed":false}'::jsonb),
    ('tasks', '{"title":"청첩장 문구와 약도 검토","dueDate":"2027-02-20","completed":false}'::jsonb),
    ('tasks', '{"title":"웨딩홀 시식 및 좌석 배치 확인","dueDate":"2027-03-13","completed":false}'::jsonb),
    ('tasks', '{"title":"본식 스냅 작가에게 식순 전달","dueDate":"2027-04-03","completed":false}'::jsonb),
    ('budget-items', '{"name":"웨딩홀 대관","estimatedAmount":4200000,"actualAmount":800000}'::jsonb),
    ('budget-items', '{"name":"연회 식대 180명","estimatedAmount":11700000,"actualAmount":0}'::jsonb),
    ('budget-items', '{"name":"스튜디오 촬영","estimatedAmount":1250000,"actualAmount":300000}'::jsonb),
    ('budget-items', '{"name":"본식 드레스","estimatedAmount":1800000,"actualAmount":400000}'::jsonb),
    ('budget-items', '{"name":"헤어·메이크업","estimatedAmount":680000,"actualAmount":150000}'::jsonb),
    ('budget-items', '{"name":"본식 사진·영상","estimatedAmount":1350000,"actualAmount":250000}'::jsonb),
    ('budget-items', '{"name":"청첩장 인쇄","estimatedAmount":210000,"actualAmount":0}'::jsonb),
    ('budget-items', '{"name":"혼주 한복","estimatedAmount":740000,"actualAmount":0}'::jsonb)
) as p(kind, body)
where u.username = 'user01';
