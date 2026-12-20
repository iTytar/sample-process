# Самопроверка: FRONTEND_DEVELOPMENT, round-01 (TASK-011)

## Команды и результат

Выполнено из `process-ui/frontend`, если не указано иное:

| Команда | Результат |
|---|---|
| `npm install --registry https://registry.npmjs.org bpmn-js-properties-panel@5.0.0 @bpmn-io/properties-panel@3.3.2 camunda-bpmn-js-behaviors@1.0.0 zeebe-bpmn-moddle@0.19.0` (T-01, DEC-003) | EXIT 0 — `added 43 packages, removed 7 packages, audited 317`; **без `--legacy-peer-deps`**, без ERESOLVE (все peer закрыты явными зависимостями, R3). Публичный реестр по DEC-003 (внутреннее зеркало `ppod-npm-trusted` не содержит новые bpmn-io-пакеты, DEC-010) |
| `npm install --package-lock-only` (после приведения версий в package.json к строгим, ADR-001) | EXIT 0 — lock re-sync; `npm ls --depth=0` — дерево согласовано (все 14 прямых зависимостей, peer-конфликтов нет) |
| `node tests/bpmnDiagram.unit.mjs` (T-06) | EXIT 0 — **12/12 тестов** (см. «Покрытие» ниже) |
| `npx tsc --noEmit` (T-02/T-03) | EXIT 0 — без ошибок типов (`strict`, `noUnusedLocals`) |
| `npm run build` (vite 5.4.21, T-03/T-04) | EXIT 0 — `✓ 483 modules transformed, built in 3.06s`; предупреждение chunk > 500 kB — ожидаемо (R2), не ошибка |
| `./mvnw -B verify` (T-07, из корня репозитория) | **BUILD SUCCESS** (02:16 min): process-parent ✓, process-ui ✓ (frontend-maven-plugin: install-node-and-npm v22.11.0/npm 10.9.0 → `npm ci` по закоммит-совместимому lock → `npm run build` → копирование `dist` → `target/classes/static` — новый бандл `index-DaVOq31q.js` в static подтверждён), process-gateway ✓, process-model ✓, process-engine ✓ (IT: `Tests run: 31, Failures: 0, Errors: 0, Skipped: 0`) |

## GATE T-01 (R1) — экспорты установленного `bpmn-js-properties-panel@5.0.0`

**Результат: PASS, фолбэк не потребовался.** Подробности — `plan.md` (раздел
«Результат гейта T-01»). Кратко:

- Camunda Platform 7 provider — **присутствует**: именованный экспорт
  `CamundaPlatformPropertiesProviderModule`; в бандле подтверждены
  `camunda:class/delegateExpression/type/expression/Connector` (serviceTask) и
  `camunda:assignee/candidateUsers/candidateGroups/formKey` (userTask) → FR-02/FR-03.
- `PropertiesPanelModule`/`CamundaPlatform7Module` из псевдокода design §9.2
  **не существуют** в 5.0.0; фактический API: панель — внутренний модуль
  `BpmnPropertiesPanelModule` + конфиг моделлера `propertiesPanel: { parent }`
  (уточнение, на проверку которого design §9.2/§14 R1 прямо ссылался).
- Behaviors: корневая точка входа `lib/index.js` **отсутствует в npm-тарабале**
  → импорт по README-субпути
  `camunda-bpmn-js-behaviors/lib/camunda-platform` (default export).
- CSS: `@bpmn-io/properties-panel/assets/properties-panel.css`
  (не `dist/assets/…` из псевдокода).
- Cleanup: отдельного `panel.destroy()` в API нет — панель разрушается в
  `modeler.destroy()` (`diagram.destroy` → `detach`).

## Покрытие (T-06, `tests/bpmnDiagram.unit.mjs`, 12/12 OK)

`findUnimplementedServiceTasks`:

- реализованный serviceTask каждым из 5 видов: `camunda:class` → `[]`;
  `camunda:delegateExpression` → `[]`; `camunda:type` → `[]`;
  `camunda:expression` → `[]`; `camunda:connector` (extensionElements) → `[]`;
- нереализованный → `['st1']`; смешанная схема (2 нереализованных + 1
  реализованный) → `['st1','st3']` (поведение DEC-014 не изменилось);
- схема без serviceTask → `[]`.

Round-trip `camunda:*` (AC-04):

- `ensureExecutable`: `isExecutable="false"` → `"true"`,
  `camunda:delegateExpression` в выходном XML цел; уже `true` — без лишнего;
- `ensureDiagram`: модельная схема без DI → генерируется
  `bpmndi:BPMNDiagram`/`BPMNPlane`, `camunda:assignee`, `camunda:candidateUsers`,
  `camunda:class` целы; схема с существующим DI возвращается **без изменений**.

Запуск: `node tests/bpmnDiagram.unit.mjs` (тест-раннера в проекте нет; состав
зависимостей ограничен NFR-02 — только bpmn.io-семейство, поэтому проверки
нативным `node:assert`, TS-утилита бандлится `esbuild` — уже в `node_modules`
как зависимость vite, **новых пакетов не добавлено**).

## Ручной сценарий (T-06, пункты 1–6)

Среда суб-агента — headless, браузер недоступен: браузерные пункты выполнены
столько, насколько возможно без UI (сборка, типы, unit-логика), полный прогон
1–6 закреплён чек-листом для тестировщика (IT) и DELIVERY:

1. **create: serviceTask → `camunda:delegateExpression` → деплой → 201 (AC-02)** —
   UI-часть: панель+провайдер подключены (T-01/T-03), логика деплоя не менялась
   (ADR-004); unit: `findUnimplementedServiceTasks` с `delegateExpression` → `[]`
   (деплой не блокируется). Браузерный прогон — в IT/DELIVERY.
2. **create: userTask → assignee/candidateUsers/candidateGroups → деплой (AC-03)** —
   camunda-поля userTask в провайдере подтверждены в бандле (гейт T-01);
   round-trip `camunda:assignee/candidateUsers` — unit OK. Браузерный прогон — в
   IT/DELIVERY.
3. **edit `sampleProcess` → `camunda:delegateExpression` виден в панели;
   изменение → деплой → версия +1 (AC-01/AC-04)** — механизм предзагрузки
   (`GET .../bpmn` → `importXML`, moddle-дескриптор camunda) и round-trip не
   менялись (DEC-012); unit round-trip OK. Версионирование — поведение Camunda,
   не менялось (DEC-003 TASK-009). Браузерный прогон — в IT/DELIVERY.
4. **serviceTask без реализации → деплой блокируется сообщением (AC-05)** —
   логика без изменений; текст уточнён (T-05): «Укажите реализацию для
   узл(а/ов): … (задайте реализацию в свойства-панели: camunda:delegateExpression /
   camunda:class / camunda:type / camunda:expression / camunda:connector)».
   Unit: нереализованный → id в списке.
5. **открыть/закрыть редактор N раз (R9)** — порядок destroy зафиксирован:
   панель разрушается в `modeler.destroy()` (`diagram.destroy` → `detach`,
   подтверждено по бандлу 5.0.0); визуальный/консольный прогон — в DELIVERY.
6. **регрессия (FR-06)** — `./mvnw -B verify` BUILD SUCCESS (все модули, IT 31/0),
   `npm run build`/`npx tsc --noEmit` зелёные; файлы `utils/bpmnDiagram.ts`,
   `api/processesApi.ts`, `types/process.ts`, `App.tsx`, `ProcessListView.tsx`
   не изменялись (кроме текста ошибки в `handleDeploy` — T-05).

## Сборка (T-07, NFR-01/02/03, R2)

- `./mvnw -B verify` — **BUILD SUCCESS** (см. таблицу выше).
- **Размер `dist/` до/после (R2):** до — **1020K** (JS 726 691 B + CSS 114 991 B
  + шрифты); после — **2 0M** (JS 1 700 285 B + CSS 148 406 B + шрифты 180 880 B)
  → **+≈0,97 MB** (JS +973 KB, gzip 475 KB) — в пределах оценки design §14 R2
  (+300..800 KB после минификации, фактически чуть больше из-за codemirror/feelers
  — предупреждение chunk-size, не ошибка).
- **Состав `package.json` (NFR-02):** `git diff` по `package.json` — ровно
  **+4 прямые зависимости**, все bpmn.io/Camunda: `bpmn-js-properties-panel@5.0.0`,
  `@bpmn-io/properties-panel@3.3.2`, `camunda-bpmn-js-behaviors@1.0.0`,
  `zeebe-bpmn-moddle@0.19.0` (строгие версии). Скрипты/прочие зависимости —
  без изменений. Транзитные (codemirror/feelers/preact/…) — внутренние
  зависимости панели, в `package.json` не вносятся.
- **Backend не изменён (NFR-03):** коммит шага не содержит `process-engine/**`,
  `process-gateway/**`, `process-model/**`, `pom.xml` (корневой). `git diff`
  по зонам `process-ui/frontend/**` + `artifacts/TASK-011/**`.
- **Lock:** `package-lock.json` закоммичен; `resolved` 43 новых пакетов —
  `registry.npmjs.org` (DEC-003), остальные 276 — без изменений
  (`nexus.dev.ppod.cbr.ru`). Maven-модуль `process-ui` (`npm ci`, Node 22.11/
  npm 10.9) прошёл — воспроизводимость подтверждена (T-07).

## Известные ограничения

- Полный браузерный smoke (ручные пункты 1–6) не выполнен в среде суб-агента
  (нет браузера) — закреплён чек-листом для IT/DELIVERY (см. выше).
- CSS панели — глобальные классы `.bio-properties-panel*`; конфликтов со
  `styles.css` нет (R5): внутренние классы панели не переопределялись, контейнер
  изолирован рамкой/скроллом `.process-editor-props`. Визуальная проверка — в
  DELIVERY.
- `camunda-bpmn-js-behaviors@1.0.0` поставляется без корневой `lib/index.js` —
  импортируется README-субпуть `lib/camunda-platform` (зафиксировано в
  декларациях и `plan.md`).
- `target/classes/static` накапливает старые бандлы при повторных сборках
  (copy-resources не чистит каталог) — поведение `process-ui/pom.xml`,
  существовавшее с TASK-004; вне скоупа TASK-011 (фронтенд-зона).

## Git-статус зоны (T-07)

- Коммит шага: `TASK-011: FRONTEND_DEVELOPMENT round-01` — только `process-ui/frontend/**`
  (изменённые/новые по TASK-011) и `artifacts/TASK-011/**` (NFR-03/05).
- **Важно для менеджера:** в рабочем дереве **до начала раунда** уже были
  незакоммиченные изменения **других задач** (в т.ч. в зоне `process-ui/frontend`:
  `App.tsx`, `api/processesApi.ts`, `ProcessListView.tsx`, `types/process.ts`,
  удаление `ProcessCreateModal.tsx`, `bpmn-moddle.d.ts`, `utils/bpmnDiagram.ts` —
  фронтенд TASK-009, и backend-правки process-engine/process-model/…). Коммит
  шага включает **всю текущую зону `process-ui/frontend/**`** (иначе коммит
  содержал бы файл `ProcessEditorModal.tsx`, зависящий от незакоммиченных
  `utils/`/`bpmn-moddle.d.ts` — неработоспособное дерево). Backend-правки других
  задач в коммит **не** включались (чужие зоны).

## Запущено/остановлено

- Запущено: `./mvnw -B verify` (фоновый процесс Maven) — **завершён** (BUILD
  SUCCESS, 02:16 min), осадков нет; npm/npx-команды — завершены.
- **Не запускал:** dev-сервер, Docker-контейнеры, MCP-стенды, временные файлы
  вне `/tmp/opencode` не создавал (проверки экспортов — инлайн-скрипты node,
  esbuild-бандл — в памяти, `write: false`).
- **Допустивший** Docker-стенд (process-gateway :8080, process-engine :8082,
  process-model :8081, kafka :9092) **уже работал до начала раунда**
  (запущен ~33 мин до моих команд; не мной запущен) — не останавливал (не
  мои ресурсы). Финальную проверку очистки выполняет менеджер в DELIVERY.
