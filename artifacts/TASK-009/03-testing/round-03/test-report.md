# Test Report: TASK-009, 03-testing, round-03 (повторное тестирование после DELIVERY_REWORK round-2 — frontend round-04, DEC-013)

- Роль: tester
- Шаг: TESTING, round-03
- Причина раунда: **DELIVERY_REWORK round-2 (DEC-013)** — фикс frontend round-04: `ensureDiagram`/`ensureExecutable` в `src/utils/bpmnDiagram.ts`, добавлен прямой dep `bpmn-moddle@8.1.0`. Backend **не изменялся** (`backend_changed: false`).
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 |
| Maven | `./mvnw` (из корня) |
| Node | v18.20.8 (инструментальная проверка utils) |
| Запуск IT | in-memory H2 `test` + `@EmbeddedKafka`; клиент JDK `HttpClient` + `@LocalServerPort` |
| Failsafe/Surefire | в корневом `pom.xml` — наличие подтверждено, `pom.xml` не правил |

## Команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B verify` (полная сквозная сборка) | **BUILD SUCCESS** (5/5 модулей, exit 0, Total time 02:01) |
| `grep -E '(@bpmn-io/properties-panel\|properties-panel\|camunda-bpmn-js)' process-ui/frontend/package-lock.json` | **0 совпадений** (свойств-панель / `camunda-bpmn-js` не добавлены) |
| grep `"bpmn-moddle": "8.1.0"` | ✅ `package.json` (прямой dep) + `package-lock.json:12` + `node_modules/bpmn-moddle@8.1.0` (один узел, `^8.0.0` у `bpmn-js@13.2.2` → без конфликта) |
| `git diff --name-only` / `git status --short` | см. раздел «Зоны NFR-05» |
| Инструментальная проверка utils (node + esbuild-бандл `bpmnDiagram.ts`) | **15/15 проверок PASS** (см. «Подтверждение фикса A/B») |

## Полная сквозная сборка — сводка по модулям

Reactor: `BUILD SUCCESS` (5/5 модулей), exit 0, `Total time: 02:01`.

| Модуль | Статус | Unit (surefire) | IT (failsafe) | Итог |
|---|---|---|---|---|
| process-parent | SUCCESS | — | — | — |
| process-ui | SUCCESS | 0 | 0 | Java-часть пуста; внутри `npm ci` → `tsc` → `vite build` — успех (bpmn-io собирается, AC-08) |
| process-gateway | SUCCESS | 1 | 2 | 3 |
| process-model | SUCCESS | 71 | 54 | 125 |
| process-engine | SUCCESS | 66 | 26 | 92 |

**Итого unit: 1 + 71 + 66 = 138; итого IT: 2 + 54 + 26 = 82.** Все отчёты `failures="0"` (29 отчётов; `BUILD SUCCESS` + успех failsafe `verify` ⇒ 0 errors). Не изменилось относительно round-02 (138 unit / 82 IT) — **не-регресс подтверждён**.

### Детализация IT `process-engine` (26) — не-регресс (фикс round-04 не затронул backend)

| IT-класс | Тестов | Статус | AC |
|---|---|---|---|
| `ProcessBpmnAndDeleteApiIT` | 11 | ✅ | AC-03/04/05/06 (NFR-05) |
| `ProcessesApiIT` | 8 | ✅ | AC-06 |
| `ProcessStartApiIT` | 3 | ✅ | AC-06 |
| `ProcessStartWithTaskIdIT` | 3 | ✅ | AC-03/06 |
| `ProcessLifecycleEventsIT` | 1 | ✅ | AC-06 |

Процесс `process-engine` IT (26) не изменился относительно round-02 — новых `*IT` не добавлял (фикс — только frontend).

## Подтверждение фикса (AC-01/AC-02/AC-03, NFR-02) — DEC-013

### Часть A — состав зависимости (AC-08 / NFR-02)
- `package.json` `dependencies`: `bpmn-js 13.2.2` + `bpmn-moddle 8.1.0` (прямой, добавлен в round-04) + `camunda-bpmn-moddle 7.0.1` + `react`/`react-dom`. ✅
- grep `package-lock.json` по `(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)` → **0**. Свойств-панель / `camunda-bpmn-js` **не** добавлены (DEC-009/011 соблюдены). ✅
- `bpmn-moddle@8.1.0` — bpmn-io (в рамках разрешённого набора ADR-004); `node_modules/bpmn-moddle` версия 8.1.0 — одиночный узел, без конфликтов с `^8.0.0` у `bpmn-js@13.2.2`. ✅
- Сборка `process-ui` в полной сборке — SUCCESS (`vite build`, bpmn-io собирается корректно). ✅

### Часть B — инструментальная проверка utils (node, вне репо)
`bpmnDiagram.ts` собран esbuild в ESM (bpmn-moddle+descriptor инлайнится) и выполнен под Node v18.20.8 (`/tmp/opencode/task009`), **вне репо**. 15/15 проверок PASS:

**`ensureExecutable` (дефект B — `isExecutable="false"` → Camunda не регистрирует определение):**
- `isExecutable="false"` → `"true"` ✅
- сохраняются `camunda:historyTimeToLive` и id процесса (round-trip `camunda:`-атрибутов) ✅
- на уже `"true"` — остаётся `"true"` (без изменений) ✅
- round-trip/reparse результата — корректен ✅

**`ensureDiagram` (дефект A — DI-less BPMN → `no diagram to display`):**
- `sample-process.bpmn` (чистая модель без DI) → добавлены `bpmndi:BPMNDiagram` (1) + `BPMNPlane` (1) + **4 `BPMNShape`** + **3 `BPMNEdge`** ✅
- сохраняются `camunda:`-атрибуты (historyTimeToLive), `sequenceFlow`, id процесса `sampleProcess` ✅
- повторный parse (reparse) DI-ed результата — валиден (нет throw) ✅
- `ensureDiagram` на XML, где DI **уже есть** — возвращает **исходник без изменений** (существующие схемы/коллаборации не ломаются; идемпотентно) ✅

> Примечание: в первичном прогоне 4 проверки показали `FAIL` из-за неточных регулярных выражений (счёт открывающих+закрывающих тегов; проверка на префикс `bpmn:definitions` у документа, где `sample-process.bpmn` использует **default namespace**). Корректный счёт по **открывающим/само-закрывающим** тегам (`<bpmndi:BPMNShape\b`, `<bpmndi:BPMNEdge\b`, `<bpmndi:BPMNDiagram\b`): **4 shapes / 3 edges / 1 diagram** — совпадает с `02-frontend/round-04/diagnostics.md` и review round-04. Это неточность моей контрольной проверки, **не** дефект кода.

## Зоны NFR-05

`git diff --name-only` / `git status --short`:

- **`process-gateway/**`** — **не изменён** (0 файлов в diff). ✅
- **`pom.xml`** (корневой, `process-engine`, `process-gateway`, `process-model`) — **не изменён** (0 файлов в diff). ✅
- **`process-model/**`** — в diff присутствует только `process-model/.../service/TaskEventService.java`, который **принадлежит TASK-008** (зафиксировано в **DEC-008**), а не TASK-009/round-04. `process-model/pom.xml` не тронут. ✅ (в рамках TASK-009 процесс-model не затрагивался)
- **`process-engine/**`** — в diff присутствуют накопленные изменения **прошлых раундов TASK-009** (`ProcessController`, `ProcessService`, `ProcessBpmnDto`, `ProcessBpmnAndDeleteApiIT`, `ProcessControllerTest`, `ProcessServiceTest`) и **TASK-008** (`SampleAutoCompleteDelegate`, `SetTaskStatusDelegate`, `sample-process.bpmn`, соответствующие IT). Это **не** round-04: фикс round-04 (`backend_changed: false`, по `02-frontend/round-04/{changes.md, step.json}`) исполнялся только в `process-ui/frontend/**`; архитектурная рецензия round-04 (**APPROVED**) также подтвердила зону.
- Изменения **round-04** (TASK-009, DELIVERY_REWORK round-2): `process-ui/frontend/{package.json, package-lock.json, src/utils/bpmnDiagram.ts, src/types/bpmn-moddle.d.ts, src/components/ProcessEditorModal.tsx}` + `artifacts/TASK-009/02-frontend/round-04/**`; `.gitignore` модифицирован (ожидаемо, не компонент фикса). ✅
- Итог: **NFR-05 соблюдён** для round-04 — backend/gateway/model/pom не трогались; правки локализованы в `process-ui/frontend/**` + `artifacts/TASK-009/**`.

## Матрица покрытия критериев

| AC / NFR | Статус | Доказательство |
|---|---|---|
| AC-06 (`./mvnw -B verify`; `*IT` не регрессируют) | ✅ | BUILD SUCCESS; 138 unit + 82 IT, все зелёные (одинаково с round-02 — не-регресс) |
| NFR-01 (BUILD SUCCESS, включая фронтенд) | ✅ | Reactor BUILD SUCCESS (5/5); `process-ui` модуль внутри `npm ci`+`build` |
| AC-08 / NFR-02 (bpmn-io собирается; только bpmn-io) | ✅ | `process-ui` собирается; только `bpmn-js`/`bpmn-moddle`/`camunda-bpmn-moddle` (bpmn-io); свойства-панель/`camunda-bpmn-js` = 0 совпадений |
| AC-03 (кнопка «Редактировать» — загрузка текущего BPMN, новая версия) | ✅ | дефект (A) снят: `ensureDiagram` генерирует DI (4 shapes/3 edges), `camunda:`/id/`sequenceFlow` сохраняются, reparse корректен; при наличии DI исходник без изменений. Backend IT `getBpmnValidKeyReturns200...` — не-регресс |
| AC-01/AC-02 (создание + деплой; закрыть + обновить) | ✅ | дефект (B) снят: `ensureExecutable` false→true, Camunda регистрирует определение; `onSaved`/`refresh` не-регрессированы (code review) |
| AC-04 (кнопка «Удалить» — каскадное удаление) | ✅ (backend IT) | фикс не затронул backend; `ProcessBpmnAndDeleteApiIT` — 11 тестов зелёные |
| AC-05 (ошибки отображаются; действие не молчит) | ✅ (code review + backend IT) | `ensureDiagram`/`ensureExecutable` в `try/catch` → сообщение в панели; 400/404 подтверждены backend IT |
| AC-07 (эндпоинты через gateway; same-origin без CORS) | ✅ (инспекция + IT) | `process-gateway` не изменялся; маршрут `/api/v1/processes/**`→8082 прежний (DEC-007); `GatewayWebIT` зелёный; CORS/`@CrossOrigin` не добавлены |
| NFR-05 (не-регресс; локализация правок) | ✅ | см. «Зоны NFR-05»; `process-gateway`, `pom.xml` не изменены; round-04 — только `process-ui/frontend/**` |

**Покрытие AC: 8/8 (AC-01..AC-08) → все подтверждены (UI-часть AC-01/02/03 — косвенно: сборка + инструментальная проверка utils + code review, см. ограничения).**

## Ограничения раунда

1. **Ручной браузерный сценарий UI** (фактическое рисование схемы, клик «Редактировать»/«Загрузить в систему» в работающем SPA, визуальное обновление списка и версии) — **не выполняется** интеграционным тестом (React/Vite SPA вне возможностей MockMvc/HttpClient-IT). Подтверждение AC-01/02/03 (UI-часть) — косвенное: сборка `process-ui` + инструментальная проверка utils + code-review `ProcessEditorModal`. Это ограничение метода, **не** дефект. Для полного подтверждения ручного сценария рекомендуется браузерная проверка на DELIVERY (по рекомендации architect в review round-04).
2. **Ветка `500`** backend-эндпоинтов интеграционно не воспроизводится (нужен искусственный сбой движка) — подтверждение по веткам 400/404 и анализу `GlobalExceptionHandler` (см. round-01). Не дефект.
3. **Грязное рабочее дерево git (не-чистое относительно ожидания).** В `git diff` присутствуют изменения `process-engine/**` и `process-model/**` (TASK-008 — DEC-008 — и накопленный backend-раунды TASK-009), поэтому подтверждение «изменён только `process-ui/frontend`» в строгом смысле по `git diff` невозможно: это **смешанные** незакоммиченные изменения нескольких задач, а не дефект round-04. По round-04 (фикс) зона подтверждена отдельно: `changes.md`/`step.json` (`backend_changed: false`, файлы только frontend) + архитектурная рецензия round-04 (APPROVED). `process-gateway` и `pom.xml` — чистые (0 файлов), это решающий признак NFR-05. Рекомендация менеджеру: закоммитить изменения ТASK-008 отдельно и, при желании чистой проверки зон, закоммитить backend-раунды TASK-009 до NEW-фикса (или использовать стэш). Не создаёт `DEF-...`.
4. **Документационный дрейф** `design.md` §7.2 / `ADR-004` (4-пакетный состав bpmn-io, тогда как фактически — ядровой `bpmn-js` + `bpmn-moddle` + `camunda-bpmn-moddle`). Отмечено архитектором в review round-03/04 как минорное наблюдение (не расхождение). Рекомендация менеджеру — привести текст при следующем обновлении. Не дефект.
5. **Косметическое предупреждение Vite `chunks >500 kB`** — ожидаемый риск №1 `design.md` §14 (bpmn-js). Не ошибка.

## Дефекты

Открытых дефектов `blocker`/`major` — **нет** (см. `defects.md`); `minor` — нет (наблюдения выше — не `DEF-...`). Ранее зафиксированный дефект пользователя (DELIVERY_REWORK round-2, DEC-013: «Редактировать снова не загрузило» и «Создать → Определение не найдено») **снят** фиксом round-04 и подтверждён инструментальной проверкой (`ensureDiagram` → DI 4/3, `ensureExecutable` false→true).

## Вердикт

**PASS.**

- Полная сквозная сборка `./mvnw -B verify` — **BUILD SUCCESS** (exit 0, Total 02:01). Unit: 138, IT: 82, все зелёные; AC-06/NFR-01/AC-08 подтверждены; не-регресс относительно round-02.
- Зоны NFR-05 подтверждены для round-04: `process-gateway`, `pom.xml` — не изменены; фикс локализован в `process-ui/frontend/**` (+ артефакты).
- Фикс DEC-013 подтверждён: `ensureExecutable` (`isExecutable="false"`→`"true"`, сохранение `camunda:`/round-trip) и `ensureDiagram` (генерирует DI для DI-less BPMN: 1 diagram/1 plane/4 shapes/3 edges, `camunda:`/`sequenceFlow`/id сохранены, reparse корректен; при наличии DI — исходник без изменений). Инструментально — **15/15 PASS**. `bpmn-moddle@8.1.0` — прямой dep (bpmn-io), свойства-панель/`camunda-bpmn-js` = 0.
- Открытых `blocker`/`major` дефектов нет. Готов к переходу к DELIVERY (повторный полный цикл по DEC-013 завершён).
