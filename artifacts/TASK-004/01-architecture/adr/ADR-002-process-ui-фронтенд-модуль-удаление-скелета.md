# ADR-002: process-ui — фронтенд-модуль; удаление Java-скелета, стек Vite + React + TS

- Статус: принято
- Дата: 2026-12-03
- Связь: DEC-002, DEC-003, DEC-005, FR-01/FR-02, design.md §7, ADR-004 (TASK-001)

## Контекст

`process-ui` создан как **Java-библиотека-скелет** (TASK-001): `ModuleInfo.java`
(+ `ModuleInfoTest`), `src/main/resources/static/index.html` (плейсхолдер
«process-ui»), зависимость `spring-boot-starter-test` (test). По DEC-002/DEC-005
модуль становится **фронтенд-модулем** (TypeScript + React, сборка Vite), а его
собранный бандл отдаётся gateway'ем на `GET /` (ADR-004 TASK-001). Нужно решить:
что делать с Java-скелетом (переиспользовать/удалить) и как организовать
фронтенд в модуле.

## Варианты

- A) **Удалить** `ModuleInfo`/`ModuleInfoTest`, плейсхолдер `index.html` и
  `spring-boot-starter-test`; `process-ui` — «чистый» фронтенд-модуль:
  `pom.xml` + `frontend/` (Vite/React/TS). Java-исходников в модуле нет.
- B) **Оставить** `ModuleInfo`/`ModuleInfoTest`/placeholder — как «историю» и
  метку модуля, параллельно с фронтендом.
- C) Перенести скелет в другой модуль (например, `process-engine`) — не по теме
  задачи.

## Решение

A.

## Обоснование

- `ModuleInfo` — **скелет-плейсхолдер TASK-001**, нигде не используется
  (в `src/**` ссылок нет; проверено `grep`). Аналогия: в TASK-002 `ModuleInfo`
  удалён по DEC-019.2 именно как «лишний скелет». Здесь применение то же.
- `ModuleInfoTest` проверяла только `NAME == "process-ui"` и наличие
  `static/index.html` — после превращения модуля во фронтенд эти проверки теряют
  смысл (контракт обеспечивается frontend-сборкой, §8.2/ADR-003).
- Плейсхолдер `src/main/resources/static/index.html` **перекрывается** собранным
  бандлом Vite (`target/classes/static/index.html`), т.е. в любом случае будет
  перезаписан; держать его в `src` бессмысленно и создаёт риск конфликта
  (весь §8.2 строится на отсутствии `src/main/resources/static`).
- `spring-boot-starter-test` нужен был для `ModuleInfoTest`; Java-тестов в
  модуле после удаления скелета нет — зависимость становится неиспользуемой.
- Пакет `net.tyt.process.ui` становится пустым — это нормально для
  фронтенд-модуля (Java-кода нет).

## Последствия

- Удаляются: `process-ui/src/main/java/**` (`ModuleInfo.java`),
  `process-ui/src/test/java/**` (`ModuleInfoTest.java`),
  `process-ui/src/main/resources/static/index.html`; в `process-ui/pom.xml`
  удаляется `spring-boot-starter-test`.
- `process-ui/pom.xml`: `packaging` остаётся `jar`; добавляется
  `frontend-maven-plugin` и копирование бандла (§8); `spring-boot-maven-plugin`
  **не** добавляется (модуль не приложение, роспаке не нужен).
- `process-gateway` (зависимость `compile` на ui) продолжает получать jar ui,
  в который теперь попадает **собранный фронтенд** (в контейнере
  `target/classes/static`): механизм отдачи (ADR-004 TASK-001, classpath static)
  **не меняется** — меняется только источник статики.
- Схема зависимостей (gateway → ui) сохраняется (DEC-005, NFR-05).
- Контракт `GET /` со строкой `process-ui` сохраняется за счёт Vite-шаблона
  `frontend/index.html` с `<title>process-ui</title>` (ADR-003).
- Новых Java-единиц в `process-ui` не создаётся (frontend — JavaScript/TS,
  зоны ролей см. Q-ARCH-01).
