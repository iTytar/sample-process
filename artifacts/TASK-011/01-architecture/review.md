# Review: ARCHITECTURE_REVIEW, round-01 (TASK-011)

- Роль: architect
- Дата: 2026-12-20
- Проверяемый раунд: `02-frontend/round-01` (FRONTEND_DEVELOPMENT, verdict `READY_FOR_REVIEW`)
- Входы: `01-architecture/design.md` (рев. 1), `adr/ADR-001..004`, `tasks.md` (T-01..T-07),
  `00-intake/requirements.md` (FR-01..06, NFR-01..05, AC-01..06), `00-intake/decisions.md`
  (DEC-001..DEC-006), `02-frontend/round-01/{plan,changes,self-check}.md`, `step.json`,
  код: `process-ui/frontend/src/components/ProcessEditorModal.tsx`,
  `src/styles.css`, `src/types/bpmn-js-properties-panel.d.ts`,
  `src/types/camunda-bpmn-js-behaviors.d.ts`, `tests/bpmnDiagram.unit.mjs`,
  `package.json`, `package-lock.json`, `src/utils/bpmnDiagram.ts` (контроль «без изменений»)

## Вердикт

# **APPROVED**

Реализация соответствует `design.md` (рев. 1), ADR-001..004, `tasks.md` и DEC-001..DEC-006.
Все отклонения от псевдокода design §9.2 — **предусмотренные дизайнм уточнения фактического
API 5.0.0** (design §9.2: «псевдокод (точные имена экспортов подтверждает T-01)», §14 R1),
не меняющие ни одно ADR-решение. Дефектов, требующих REWORK, не выявлено.
Наблюдения для менеджера — раздел «Наблюдения» (не блокируют).

## Метод и ограничения проверки

- Прочитаны: design/ADR/tasks, артефакты round-01, весь код зоны `process-ui/frontend`
  (компонент, стили, декларации, тест, package.json/lock), `utils/bpmnDiagram.ts`
  (подтверждено: без изменений TASK-011 — ADR-004).
- **Независимая проверка гейта T-01 по установленным пакетам** (`node_modules`):
  - `bpmn-js-properties-panel/dist/index.esm.js:17118` — экспорты ровно
    `BpmnPropertiesPanelModule`, `BpmnPropertiesProviderModule`,
    `CamundaPlatformPropertiesProviderModule`, `ZeebePropertiesProviderModule`,
    `ZeebeTooltipProvider`, `useService` (совпадает с plan.md;
    `PropertiesPanelModule`/`CamundaPlatform7Module` из псевдокода действительно отсутствуют);
  - `bpmn-js-properties-panel/dist/index.esm.js:1670-1801` — сервис панели читает
    `config.propertiesPanel` (`$inject = ['config.propertiesPanel', …]`), на
    `diagram.init` → `attachTo(parent)`, на `diagram.destroy` → `detach()`,
    `_destroy()` снимает preact-рендер → **cleanup через `modeler.destroy()` корректен**;
  - camunda-поля (formKey, delegateExpression, …) присутствуют в бандле провайдера;
  - `@bpmn-io/properties-panel/assets/properties-panel.css` — файл существует
    (путь `dist/assets/…` из псевдокода — неверен, заявленное в plan.md `assets/…` — верно);
  - `camunda-bpmn-js-behaviors/lib/camunda-platform/index.js` — существует,
    `export default {…}` (default-модуль, как в импорте); корневой `lib/index.js`
    в тарабале отсутствует (заявление plan.md подтверждено).
- `package-lock.json`: 4 новых пакета, `resolved` → `registry.npmjs.org`
  (строки 398, 1501, 1581, 3841 lock-файла) — DEC-003 соблюдён.
- Ограничение: git-команды в сессии недоступны (shell запрещён) — проверка зон
  NFR-03/05 выполнена по заявленным `files_touched`/`files_untouched` (step.json),
  разделу self-check.md «Git-статус зоны» и прямому чтению файлов зоны; независимое
  `git diff` — на усмотрение менеджера при приёмке.

## 1. Покрытие требований (трассировка design §12)

| Требование | Статус | Доказательство (файл:строки) |
|---|---|---|
| FR-01 (панель свойств при выборе узла, create+edit) | ✅ | `ProcessEditorModal.tsx:237-240` (`.process-editor-body` с canvas+`.process-editor-props`, оба режима); `:85-139` (единый `useEffect`, панель в обоих режимах — DEC-004); `styles.css:328-358` |
| FR-02 (camunda-атрибуты serviceTask/userTask) | ✅ | `ProcessEditorModal.tsx:100` (`CamundaPlatformPropertiesProviderModule` в `additionalModules`); провайдер в бандле 5.0.0 (см. «Метод»); гейт T-01 PASS (plan.md) |
| FR-03 (id/name/documentation и стандартные атрибуты) | ✅ | `ProcessEditorModal.tsx:99` (`BpmnPropertiesProviderModule`) |
| FR-04 (атрибуты в XML деплоя; новая версия; round-trip) | ✅ | `handleDeploy` `:157-200` — конвейер без изменений; `moddleExtensions: { camunda }` `:103` (DEC-012); `utils/bpmnDiagram.ts` не изменён (прямое чтение); round-trip-тесты `tests/bpmnDiagram.unit.mjs:138-192` |
| FR-05 (защиты сохраняются; ошибки видны; панель не закрывается) | ✅ | `findUnimplementedServiceTasks` вызывается до отправки `:180-187`; `catch` → `setError` `:193-196` (модал остаётся открыт); ошибка инициализации → `setError` `:88-91, 105-113` (не проглатывается) |
| FR-06 (нет регрессий) | ✅ | Файлы без изменений (step.json `files_untouched`, прямое чтение `utils/bpmnDiagram.ts`); `./mvnw -B verify` BUILD SUCCESS, IT 31/0 (self-check.md — заявлено; git-проверка зон см. «Метод»); браузерная регрессия — в IT/DELIVERY (headless-среда) |
| NFR-01 (`./mvnw -B verify`; `npm run build`; `tsc --noEmit`) | ✅ | self-check.md «Команды и результат»: EXIT 0 по всем командам, BUILD SUCCESS; новый бандл `index-DaVOq31q.js` реально присутствует в `process-ui/target/classes/static/assets/` (проверено) |
| NFR-02 (новые зависимости — только bpmn.io) | ✅ | `package.json:9-19` — ровно +4 прямые зависимости, все семейство bpmn.io/Camunda, строгие версии; devDependencies без изменений; тест-раннер не добавлялся (тесты на `node:assert` + esbuild из node_modules) |
| NFR-03 (backend не изменяется) | ✅ (с оговоркой метода) | step.json `files_untouched`: `process-engine/process-gateway/process-model, pom.xml`; коммит шага не содержит backend-зон (self-check.md); `api/processesApi.ts` без изменений (контракт §4 design) |
| NFR-04 (конвенции фронтенда) | ✅ | Нативный UI, стили локализованы `.process-editor*` (`styles.css:312-368`), относительные API-пути (`processesApi.ts` без изменений) |
| NFR-05 (зоны записи) | ✅ (с наблюдением D-1) | `files_touched` ⊆ `process-ui/frontend/**` + `artifacts/TASK-011/02-frontend/**`; backend в коммите не участвовал (self-check.md) |
| AC-01 (атрибут в XML новой версии) | ✅ | Механизм: панель → moddle-модель → `saveXML` (FR-04); unit round-trip `tests/bpmnDiagram.unit.mjs:138-192`; финальное подтверждение (XML по `GET …/bpmn`, версия +1) — IT/DELIVERY |
| AC-02 (реализация serviceTask в панели; деплой успешен) | ✅ | Провайдер Camunda Platform 7 зарегистрирован (`:100`); unit: 5 видов реализации → `[]` (`tests:80-109`) → `findUnimplementedServiceTasks` не блокирует; браузерный прогон — IT/DELIVERY |
| AC-03 (userTask-атрибуты; применяемость Camunda) | ✅ | Поля userTask в провайдере подтверждены в бандле; round-trip `camunda:assignee/candidateUsers` unit OK; применение движком — IT (design §11) |
| AC-04 (предзагрузка; round-trip; версионирование) | ✅ | `importXML(initialBpmn)` через `ensureDiagram` `:117-124` (без изменений, DEC-012); unit: `camunda:delegateExpression/assignee/candidateUsers/class` целы в выходном XML (`tests:138-173`); версионирование — поведение Camunda (не меняется) |
| AC-05 (защита serviceTask + понятное сообщение) | ✅ | Логика без изменений (`:180`); текст с указанием панели и 5 атрибутов (`:182-186`); unit: нереализованный → id в списке, смешанная схема → только нереализованные (`tests:112-127`) |
| AC-06 (сборки зелёные; без регрессий) | ✅ (с оговоркой метода) | `npm run build`/`tsc --noEmit`/`./mvnw -B verify` — EXIT 0/BUILD SUCCESS (self-check.md, заявлено); бандл в static подтверждён |

## 2. Соответствие ADR

| ADR | Статус | Доказательство |
|---|---|---|
| ADR-001 (+4 bpmn-io, строгие версии, публичный npm) | ✅ | `package.json` — ровно 4 новых прямых зависимости строгой версии (5.0.0 / 3.3.2 / 1.0.0 / 0.19.0); lock: `resolved` → `registry.npmjs.org`; `--legacy-peer-deps` не использовался (self-check.md) |
| ADR-002 (bpmn-js@13.2.2 без апгрейда) | ✅ | `package.json:11-15`: `bpmn-js@13.2.2`, `bpmn-moddle@8.1.0`, `camunda-bpmn-moddle@7.0.1` — без изменений |
| ADR-003 (раскладка canvas+панель; DOM-библиотека без React-состояния; оба режима) | ✅ | `styles.css:312-358`: `.modal-panel:has(.process-editor)` 88rem/95vw, `.process-editor-body` (row, gap), canvas `flex:1 1 auto; 60vh`, панель `flex:0 0 22rem; min-width:18rem; 60vh; overflow:auto; border`; `ProcessEditorModal.tsx:237-240` — контейнер `ref`, панель — внутренний сервис моделлера, React-состояния контента нет; оба режима (`:117-128`) |
| ADR-004 (конвейер деплоя/защит без изменений) | ✅ | `handleDeploy` `:157-200`: `saveXML({format:true})` → `ensureExecutable` → `findUnimplementedServiceTasks` → `File` → `uploadProcess` — порядок и логика без изменений; `utils/bpmnDiagram.ts`, `api/processesApi.ts`, `types/process.ts`, `App.tsx`, `ProcessListView.tsx` — без изменений (прямое чтение + `files_untouched`) |

## 3. Отклонение от псевдокода design §9.2 — **допустимо, ревизия design не требуется**

Фактический API `bpmn-js-properties-panel@5.0.0` отличается от псевдокода §9.2
(сводная таблица — в `plan.md` «Отклонения»):

| Псевдокод §9.2 | Фактическая реализация |
|---|---|
| `import { PropertiesPanel, PropertiesPanelModule }` | `import { BpmnPropertiesPanelModule, BpmnPropertiesProviderModule, CamundaPlatformPropertiesProviderModule }` |
| `import { CamundaPlatform7Module } from 'camunda-bpmn-js-behaviors'` | `import camundaPlatformBehaviors from 'camunda-bpmn-js-behaviors/lib/camunda-platform'` (default; корневой `lib/index.js` в тарабале отсутствует) |
| `new PropertiesPanel({ root })` + `panel` в конфиге | `propertiesPanel: { parent: panelRef.current }` в конфиге моделлера |
| `panel.destroy()` → `modeler.destroy()` | `modeler.destroy()` (панель разрушается в `diagram.destroy` → `detach`) |
| CSS `@bpmn-io/properties-panel/dist/assets/…` | `@bpmn-io/properties-panel/assets/properties-panel.css` |

Оценка: **отклонение легитимно, ревизия design.md не требуется.** Основания:

1. Design §9.2 прямо помечал код как «псевдокод (точные имена экспортов
   подтверждает T-01 по документации пакета)» и §14 R1 передавал T-01 проверку
   точного экспорта/provider с фолбэк-цепочкой. Гейт T-01 выполнен (plan.md,
   self-check.md, step.json `gate_t01: PASS`), фолбэк (более новая 5.x) **не
   потребовался** — Camunda Platform 7 provider в 5.0.0 присутствует
   (`CamundaPlatformPropertiesProviderModule`, подтверждено в бандле).
2. Намерения всех ADR сохранены: официальный стек bpmn.io (ADR-001 — тот же состав
   и те же версии), без апгрейда ядра (ADR-002), canvas+панель справа, DOM-библиотека
   в React-контейнере, оба режима (ADR-003), конвейер деплоя без изменений (ADR-004).
3. Единственное смысловое отличие — порядок cleanup: design фиксировал
   `panel.destroy()` → `modeler.destroy()`, а в API 5.0.0 отдельного экземпляра
   панели с `destroy()` нет (панель — сервис моделлера). Фиксированный design'ом
   интент — «модель разрушается вместе с панелью, утечек нет» — соблюдён:
   подтверждено в бандле, что `BpmnPropertiesPanelRenderer` подписан на
   `diagram.destroy` → `detach()` + `_destroy()` (снимает preact-рендер).
   Риск R9 (поведение destroy) закрыт фиксацией порядка в cleanup
   (`ProcessEditorModal.tsx:131-137`) с ручным прогоном в DELIVERY (self-check.md).
4. Новое ADR не требуется: решения ADR-001..004 (состав, версии, раскладка,
   конвейер) не изменились — изменилось только «как вызывается то же решение»
   (API-уровень), что и было зарезервировано design'ом.

## 4. Качество (пункт 5 ТЗ)

| Критерий | Статус | Доказательство |
|---|---|---|
| Cleanup `destroy` | ✅ | `ProcessEditorModal.tsx:131-137` — `modeler.destroy()` → `modelerRef.current = null` при размонтировании; detach панели подтверждён в бандле 5.0.0 |
| Обработка ошибок инициализации | ✅ | `:86-114` — guard на отсутствие контейнеров → `setError`; `try/catch` вокруг `new BpmnModeler` → `setError` с сообщением (не проглатывается, design §8/§9.5, FR-05) |
| Текст ошибки T-05 | ✅ | `:182-186` — «Укажите реализацию для узл(а/ов): … (задайте реализацию в свойства-панели: camunda:delegateExpression / camunda:class / camunda:type / camunda:expression / camunda:connector)» — соответствует tasks.md T-05 |
| Unit-тесты | ✅ | `tests/bpmnDiagram.unit.mjs` — 12 сценариев: 5 видов реализации serviceTask → `[]`; нереализованный/смешанная схема → id; `ensureExecutable` (isExecutable + camunda-целость); `ensureDiagram` (DI-генерация + round-trip `camunda:*`, схема с DI без изменений); без новых зависимостей (`node:assert` + esbuild из node_modules) |
| TS strict | ✅ | `npx tsc --noEmit` EXIT 0 (self-check.md); декларации `src/types/*.d.ts` — упрощённая типизация в стиле `bpmn-moddle.d.ts`, `any` только на DI-модулях без типов; CSS-модуль декларируется (`bpmn-js-properties-panel.d.ts:28`) |

## 5. Наблюдения (не блокируют; для менеджера)

- **D-1 (процесс, для учёта при приёмке).** Коммит шага `TASK-011: FRONTEND_DEVELOPMENT
  round-01` включает **всю текущую зону `process-ui/frontend/**`, в т.ч. незакоммиченные
  до раунда изменения других задач** (TASK-009/010: `App.tsx`, `api/processesApi.ts`,
  `ProcessListView.tsx`, `types/process.ts`, `bpmn-moddle.d.ts`, `utils/bpmnDiagram.ts`,
  удаление `ProcessCreateModal.tsx`). Обоснование frontend — иначе дерево
  неработоспособно (`ProcessEditorModal.tsx` зависит от этих файлов). Нарушения зон
  NFR-05 **нет** (коммит не выходит за `process-ui/frontend/**` + `artifacts/TASK-011/**`,
  backend не включён), но в коммита TASK-011 попала чужая работа — менеджеру учесть при
  приёмке/истории TASK-009/010. Вторично: формулировки в
  `02-frontend/round-01/questions-to-manager.md` («изменения по TASK-011») и
  `self-check.md` («всю текущую зону») расходятся; факт — вся зона.
- **D-2 (принято).** Размер `dist/` +≈0,97 MB (JS +973 KB) — выше оценки R2
  (+300..800 KB): вклад codemirror/feelers. Бюджет размера в NFR нет (design §14 R2:
  «бюджет размера в NFR нет»); зафиксировано в self-check.md. Принято.
- **D-3 (принято, в IT/DELIVERY).** Браузерные пункты ручного сценария 1–6 не
  выполнялись (headless-среда суб-агента, нет браузера) — зафиксирован чек-лист для
  тестировщика/DELIVERY (self-check.md). Фронтенд-гейт (сборка+типы+контракт) закрыт;
  подтверждение AC-01..05 в UI — зона TESTING/DELIVERY по design §11.
- **D-4 (вне скоупа).** `target/classes/static` накапливает старые бандлы
  (copy-resources не чистит) — поведение `process-ui/pom.xml` с TASK-004;
  подтверждено наблюдением (в static наряду с новым `index-DaVOq31q.js` лежат старые
  бандлы). Не дефект TASK-011; при необходимости — отдельная задача.

## 6. Открытые вопросы менеджеру

Новых вопросов нет (Q-ARCH-01 закрыт — DEC-005). Наблюдение D-1 передано в отчёте
менеджеру для учёта при приёмке (ответ не требуется, REWORK не вызывает).

## 7. Итог

- Вердикт: **APPROVED**.
- Дефекты, требующие REWORK: **нет**.
- Отклонения: 1 легитимное (фактический API 5.0.0, §3) — предусмотрено design §9.2/§14 R1,
  ревизия design не требуется.
- Следующий шаг (по конечному автомату): **TESTING** (IT-подтверждение AC-01..05,
  в т.ч. применение camunda-атрибутов движком, AC-03; `./mvnw -B verify`, AC-06) —
  на усмотрение менеджера.
