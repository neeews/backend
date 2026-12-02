-- 오늘의 사건에 "왜 중요한가"와 "배경 상식"을 붙이는 컬럼을 추가한다.
--
-- articles에는 FULLTEXT 인덱스가 있어 ALGORITHM=INSTANT로 컬럼을 추가할 수 없고 테이블이 다시 만들어진다.
-- ddl-auto=update에 맡기면 배포 직후 기동 중에 컬럼마다 따로 ALTER를 실행해 테이블 재구성이 세 번 일어나고,
-- 그동안 앱 기동과 쓰기(RSS 수집·조회수)가 멈춘다. 그래서 push 전에 한 문장으로 한 번만 실행한다.
--
-- 실행 시점: 테이블을 다시 만드는 동안(23만 건 기준 수 분) 쓰기가 막힌다. 트래픽이 적은 시간에 실행한다.
-- SSH로 실행하면 출력이 없는 동안 연결이 끊길 수 있지만 DB 안에서는 끝까지 진행된다. PROCESSLIST로 끝났는지 확인한다.
-- 확인: SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_NAME = 'articles' AND COLUMN_NAME LIKE 'ai_%';

ALTER TABLE articles
    ADD COLUMN ai_why_important TEXT,
    ADD COLUMN ai_background TEXT,
    ADD COLUMN ai_explained_at DATETIME(6);
