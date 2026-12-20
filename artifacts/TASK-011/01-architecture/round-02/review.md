# Review: ARCHITECTURE_REVIEW, rework round-02 (TASK-011)

- Роль: architect
- Дата: 2026-12-20
- Проверяемый раунд: `02-frontend/round-02` (FRONTEND_DEVELOPMENT, rework, verdict `READY_FOR_REVIEW`)
- Входы: `00-intake/decisions.md` (DEC-007, DEC-008), `03-testing/round-01/questions-to-manager.md`
  (Q-TEST-02) и `test-report.md`, `02-frontend/round-02/{plan,changes,self-check,step.json,
  questions-to-manager}.md`, `01-architecture/design.md` (рев. 1), `adr/ADR-001..004`,
  `review.md` (round-01, контрольная база), код:
  `process-ui/frontend/src/utils/bpmnDiagram.ts`,
  `src/components/ProcessEditorModal.tsx`, `tests/bpmnDiagram.unit.mjs`,
  `package.json`; backend (только чтение): `process-engine/src/main/resources/bpmn/*.bpmn`,
  `src/test/resources/it/*.bpmn`, `src/test/java/**/it/*.java`;
  `node_modules/camunda-bpmn-moddle/resources/camunda.json`,
  `node_modules/bpmn-moddle/dist/bpmn-moddle.umd.cjs` (сериализатор moddle);
  `.git/logs/HEAD` (история коммитов)

## Вердикт

# **APPROVED**

Реализация **DEC-008** (ответ пользователя на Q-TEST-02: дефолтный
`camunda:historyTimeToLive` у новых процессов) соответствует постановке и
согласованной с серверной конвенцией. Все 5 контрольных пунктов менеджера
закрыты (таблица §1). Дефектов, требующих REWORK, не выявлено.
Одно легитимное расхождение с design.md (ADR-004/§9.3 — добавление шага в
конвейер деплоя) — **предусмотренное решением DEC-008** (решение пользователя
позднее дизайн-рев. 1, дискреция по месту/значению делегирована frontend) —
оценка и рекомендация по синхронизации артефактов дизайна — §3, наблюдение D-1.

## Метод и ограничения проверки

- Прочитаны: весь код изменённых 3 файлов, тест-файл целиком, `package.json`,
  backend-BPMN-ресурсы и IT-конструкторы (grep), moddle-дескриптор
  `camunda.json` и сериализатор `bpmn-moddle.umd.cjs`, история коммитов
  (`.git/logs/HEAD`), все артефакты `02-frontend/round-02`.
- **Независимая проверка серверной конвенции** (grep):
  `camunda:historyTimeToLive="30"` — в **всех 5** IT-ресурсах
  (`process-engine/src/test/resources/it/{test-process,task-user-process,
  global-node-events-process,manual-node-listener-process,invalid-model}.bpmn`),
  в демо `src/main/resources/bpmn/sample-process.bpmn:7` и в строковых
  конструкторах моделей `ProcessTaskAttributesIT.java:506`,
  `ProcessBpmnAndDeleteApiIT.java:410`. Значение `"30"` (числовая форма, дни,
  Camunda 7) — единственная конвенция проекта; ISO-8601 `"P30D"` не
  используется нигде.
- **Независимая проверка round-trip через moddle** (чтение `node_modules`):
  - `camunda-bpmn-moddle/resources/camunda.json:301-334` — дескриптор
    `camunda:Process` (`extends: bpmn:Process`) объявляет
    `historyTimeToLive` как **String-атрибут** → парсится/сериализуется,
    `$type` элемента остаётся `bpmn:Process` (фильтр
    `e.$type === 'bpmn:Process'` в `ensureHistoryTtl` корректен);
  - `bpmn-moddle.umd.cjs:3437-3447` (`getSerializableProperties`):
    **«do not serialize defaults»** — значения из прототипа
    (`isStartableInTasklist`, default `true`) и значения, равные `default`,
    в XML **не дописываются**; сериализуются только own-свойства →
    ре-сериализация `ensureHistoryTtl` не «подсовывает» процессу лишних
    `camunda:`-атрибутов.
- **История коммитов** (`.git/logs/HEAD`): последний коммит —
  `TASK-011: 02-frontend round-02 (DEC-008 TTL-дефолт) + manifest/history`
  (HEAD `ce2c21be`), предшественник — `TASK-011: FRONTEND_DEVELOPMENT
  round-02 (DEC-008: дефолтный camunda:historyTimeToLive) + артефакты`
  (`2e2cf4c6`); ранее — коммит решений DEC-007/008. Последовательность
  соответствует регламенту.
- **Ограничение**: git-команды в сессии недоступны (shell запрещён — как в
  review round-01) — независимый `git diff --stat` не выполнялся; проверка зон
  (NFR-03/05) — по истории коммитов, прямому чтению файлов зоны,
  `files_touched`/`files_untouched` (step.json), self-check.md «Git-статус
  зоны» и grep-отсутствию кросс-зонных ссылок. Итоговый `git show --stat`
  двух коммитов — на усмотрение менеджера (см. D-1).
- Unit-тесты не пере-запускались (нет shell) — доказательство выполнения:
  self-check.md (EXIT 0, 16/16); логика сценариев проверена чтением
  `tests/bpmnDiagram.unit.mjs` (тест бандлит реальный `src/utils/bpmnDiagram.ts`
  через esbuild — копируемого кода в тесте нет).

## 1. Таблица по DEC-008

DEC-008: *гарантировать дефолтный `camunda:historyTimeToLive` у новых
процессов (create-поток; edit-поток с существующим TTL — без изменений);
конкретное место и значение дефолта — по реализации frontend, согласованно с
серверной конвенцией enforceTTL*.

| # | Пункт проверки (постановка) | Требование | Реализация | Доказательство (файл:строки) | Статус |
|---|---|---|---|---|---|
| 1.1 | Дефолт ставится **только если отсутствует** (идемпотентность) | Не затирает/не дублирует TTL | `ensureHistoryTtl`: условие `el.historyTimeToLive === undefined \|\| === ''` → дефолт; при `changed === false` — возврат **исходного `xml` без повторной сериализации** | `src/utils/bpmnDiagram.ts:224-248` (условие `:236-239`, byte-return `:241-245`); unit idempotency: `tests/bpmnDiagram.unit.mjs:252-258` (вторыичное применение == первичному, атрибут ровно 1) | ✅ |
| 1.2 | **Edit-поток** с существующим TTL — без изменений (byte-в-byte) | Существующее значение не переписывается | Если TTL задан у **всех** процессов — функция возвращает вход как есть | unit edit: `tests/bpmnDiagram.unit.mjs:220-233` — `assert.equal(out, withTtl)` (byte-в-byte, TTL="45" сохранён); смешанный документ `:235-250` (45 не затёрт, дефолт — только у второго процесса, атрибут ровно 2) | ✅ |
| 1.3 | **Значение согласовано с серверной конвенцией** (IT — `"30"`) | Дефолт принимает движок/IT | `DEFAULT_HISTORY_TIME_TO_LIVE = '30'` (экспорт, не «магическая» строка) | константа `src/utils/bpmnDiagram.ts:206`; конвенция подтверждена grep: 5× `it/*.bpmn`, `sample-process.bpmn:7`, `ProcessTaskAttributesIT.java:506`, `ProcessBpmnAndDeleteApiIT.java:410` — все `"30"`; unit закрывает константу `assert.equal(DEFAULT_HISTORY_TIME_TO_LIVE, '30')` (`tests:213`) | ✅ |
| 1.4 | **Единая точка конвейера** (после `ensureExecutable`) покрывает create / edit / импорт `.bpmn` | Один нормализатор deploy-XML перед POST | `handleDeploy`: `saveXML` → `ensureExecutable` → **`ensureHistoryTtl`** → `findUnimplementedServiceTasks` → `File` → `uploadProcess`. Все потоки (create `createDiagram()`, edit `importXML(initialBpmn)`, «доп. загрузка .bpmn» `handleFileChange` — деплой той же кнопкой) сходятся в `handleDeploy` | `src/components/ProcessEditorModal.tsx:173` (`ensureExecutable`), `:179` (`ensureHistoryTtl`), `:187` (защита), `:195-198` (`File`/`uploadProcess`); импорт `:16`; импорты в моделлер `:118-130, :211-234` | ✅ |
| 1.5 | **Unit-тесты покрывают create/edit/idempotency** | ТЗ rework: 3 класса сценариев | 4 новых сценария (e): create (без TTL → `camunda:historyTimeToLive="30"`, `camunda:*` не потеряны), edit (byte-в-byte), смешанный документ (45/30), idempotency (двойное применение) | `tests/bpmnDiagram.unit.mjs:203-258`; итог 16/16 (12 существующих + 4 новых), EXIT 0 — self-check.md | ✅ |

**Итог по DEC-008: 5/5 — соответствует.**

## 2. Остальные контрольные пункты

### 2.1. Round-trip `camunda:*` (ensureExecutable/ensureDiagram) — не сломан

- `ensureHistoryTtl` использует тот же `createModdle()` (bpmn-moddle +
  camunda-дескриптор), что и остальные утилиты; `ensureDiagram`/
  `ensureExecutable`/`findUnimplementedServiceTasks` в файле **не
  изменялись** (прямое чтение; соответствие описанию review round-01).
- Дескриптор `camunda:Process` подтверждён (§Метод) → `historyTimeToLive`
  читается/пишется как String-атрибут; ре-сериализация не добавляет
  default-атрибутов (`isStartableInTasklist` и пр. — см.
  `bpmn-moddle.umd.cjs:3437-3447`).
- Unit: create-сценарий утверждает сохранность `camunda:delegateExpression`
  после добавления TTL (`tests:216`); существующие сценарии round-trip
  `camunda:*` для `ensureExecutable`/`ensureDiagram` (assignee,
  candidateUsers, class, delegateExpression) без изменений и в составе
  16/16 (`tests:146-201`).

### 2.2. Зоны (NFR-03/NFR-05)

- Изменены ровно 3 файла зоны frontend: `src/utils/bpmnDiagram.ts`,
  `src/components/ProcessEditorModal.tsx`, `tests/bpmnDiagram.unit.mjs`
  (self-check: +133/−2; содержимое соответствует `changes.md`).
- `package.json` — без изменений в раунде: тех же 9 зависимостей, что после
  round-01 (+4 bpmn-io, строгие версии); новых пакетов нет (NFR-02).
- Backend: `ensureHistoryTtl`/`DEFAULT_HISTORY_TIME_TO_LIVE` в
  `process-engine` **не упоминаются** (grep, 0 совпадений); BPMN-ресурсы IT
  и демо не изменены; `pom.xml`/`*IT.java` — не в `files_touched`.
- Коммиты шага — только `2e2cf4c6` + `ce2c21be` (`.git/logs/HEAD`, HEAD);
  self-check фиксирует, что незакоммиченные изменения других задач
  (process-engine/**, .opencode/**, docker-compose.yml) в коммит шага **не
  включены**.
- Оговорка метода: независимый `git diff` в сессии не выполнялся (нет shell)
  — см. §Метод и D-1.

### 2.3. Регрессия edit-потока для уже задеплоенных процессов

- Любой задеплоенный процесс **несёт TTL** (движок с enforceTTL отклоняет
  деплой без него — ENGINE-12018, Q-TEST-02; пре-екзистинг TASK-009
  `sampleProcess` — `camunda:historyTimeToLive="30"` в `sample-process.bpmn`)
  → edit-поток всегда попадает в ветку byte-в-byte возврата
  (`bpmnDiagram.ts:241-245`) → новый код edit-поток **не затрагивает**.
- Импорт в edit/`handleFileChange` идёт через `ensureDiagram` (без
  изменений); TTL живёт в moddle-модели (`moddleExtensions: { camunda }`,
  `ProcessEditorModal.tsx:104`) → `saveXML` возвращает его в XML (механизм
  DEC-012, design §9.4).
- Краевые случаи: TTL у части процессов (смешанный документ) — покрыт unit;
  пустое значение `camunda:historyTimeToLive=""` — трактуется как
  отсутствие → ставится дефолт (соответствует намерению DEC-008: «деплой
  без TTL невозможен»); документ без процессов — возврат как есть
  (`bpmnDiagram.ts:231-233`), падений нет.
- Нюанс (не дефект): полный edit-конвейер по-прежнему включает
  ре-сериализацию `ensureExecutable` (пре-екзистинг дефекта B, TASK-009
  round-04, одобрен review round-01 и PASS TESTING) — гарантия
  «byte-в-byte» в DEC-008 относится к **новой** функции и соблюдена.

### 2.4. DEC-007 (DEF-001) — вне данного review

DEF-001 — зона тестировщика (`*IT.java`), фикс и полный `./mvnw -B verify` —
в TESTING round-02 (постановка rework). Frontend-раунд его корректно не
затрагивает; `./mvnw -B verify` в round-02 не выполнялся по ТЗ (self-check) —
ожидается в TESTING round-02.

## 3. Согласованность с design.md / ADR

| Аспект | Оценка |
|---|---|
| ADR-004 («конвейер деплоя и защиты не меняется») / design §9.3 | **Предусмотренное расхождение**: DEC-008 (решение пользователя, 2026-12-20, после дизайн-рев. 1) прямо предписывает добавить нормализацию TTL в create-поток и делегирует место/значение frontend. Реализация сделала это минимально инвазивно: +1 шаг в `handleDeploy` по устоявшемуся паттерну `ensureExecutable` (+утилита в том же файле), все остальные шаги конвейера, API и защиты — без изменений. Намерение ADR-004 («защиты и порядок не ломаются; валидация — защита, а не барьер») сохранено |
| НFR-03 (backend) | Соблюдён (§2.2) |
| ADR-001..003 | Не затронуты: состав/версии панелей и ядро `bpmn-js@13.2.2` без изменений, раскладка и `useEffect`/cleanup без изменений |
| design §10 (NFR-02) | Соблюдён: новых зависимостей нет |

**Рекомендация по синхронизации артефактов (D-1, не блокирует):** формально
ADR-004/§9.3 зафиксировали конвейер **без** `ensureHistoryTtl`; чтобы
исключить «магическое» расхождение в истории дизайна, рекомендовано
зафиксировать ревизией (design.md рев. 2 + ADR-005 «Дефолтный
`camunda:historyTimeToLive` в конвейере деплоя», основание — DEC-008)
либо как наблюдение в `history.md`. Это вопрос книжности артефактов:
решение пользователя (DEC-008) уже принято, цикл DESIGN_REVISION →
повторное согласование с пользователем не нужен и не предлагался.

## 4. Наблюдения (не блокируют; для менеджера)

- **D-1 (книжность, рекомендация).** (а) Формализовать изменение конвейера
  ревизией дизайна (ADR-005, основание DEC-008) или зафиксировать в
  `history.md` как решение пользователя, перекрывающее ADR-004 в этой
  одной точке (§3). (б) При приёмке коммитов раунда менеджеру рекомендуется
  контрольный `git show --stat 2e2cf4c6 ce2c21be` — в сессии архитектора
  shell недоступен, независимый diff не выполнялся (см. §Метод); по всем
  имеющимся свидетельствам зоны соблюдены.
- **D-2 (принято).** В create-потоке XML проходит 3 полных
  parse/serialize-прохода (`ensureExecutable` → `ensureHistoryTtl` →
  `findUnimplementedServiceTasks`). Для размеров BPMN-документов продукта
  незначительно; паттерн «каждая утилита standalone» сохранён (тестируемость
  по ТЗ), объединение проходов — вопрос производительности, а не
  корректности, вне скоупа.
- **D-3 (принято, подтверждение — TESTING round-02).** Браузерный сценарий
  «создать процесс с палитры → «Загрузить в систему» → 201» не выполняется в
  headless-среде суб-агентов (как и в round-01, D-3); unit-покрытие
  create/edit/idempotency + IT/живой стенд TESTING round-02 закрывают
  подтверждение. Self-check дополнительно зафиксировал согласованное
  поведение: сознательное удаление TTL после импорта в create-режиме →
  дефолт подставится повторно (намерение DEC-008).

## 5. Открытые вопросы менеджеру

Новых вопросов нет (Q-ARCH-01 round-01 закрыт — DEC-005). Наблюдения D-1..D-3
переданы в отчёте менеджеру; ответы/реакции для перехода к TESTING round-02
не требуются.

## 6. Итог

- Вердикт: **APPROVED**.
- DEC-008: 5/5 пунктов постановки закрыты (§1).
- Дефекты, требующие REWORK: **нет**.
- Расхождение с design: 1, легитимное, основано на DEC-008 (§3, D-1).
- Следующий шаг (по конечному автомату): **TESTING round-02** — фикс DEF-001
  (DEC-007, зона тестировщика), IT-подтверждение «create → деплой → 201»
  (DEC-008) и полный `./mvnw -B verify` (AC-06) — на усмотрение менеджера.
