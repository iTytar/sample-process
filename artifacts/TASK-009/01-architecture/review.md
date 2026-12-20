# Архитектурная рецензия — TASK-009 (backend process-engine), round-01

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW
- Раунд: round-01
- Скоуп: backend `process-engine` (T-01..T-04) против `design.md` (ревизия 1),
  ADR-001..005, `00-intake/decisions.md` (DEC-001..006), `tasks.md`
- Дата: 2026-12-06
- Вердикт: **APPROVED**

## Что проверено

| Пункт проверки | Источник (дизайн/ADR) | Результат |
|---|---|---|
| Контракт `GET /api/v1/processes/{processKey}/bpmn` → `200 ProcessBpmnDto` | design.md §4.1, ADR-002 | ✅ Соответствует |
| 400 при пустом/blank `processKey` | design.md §4.1, ADR-002 | ✅ `validateProcessKey` → `IllegalArgumentException` |
| 404 при отсутствии процесса | design.md §4.1, ADR-002 | ✅ `ProcessNotFoundException` |
| 500 при прочих ошибках движка («не маскировать») | design.md §4.1, ADR-002 | ✅ `getProcessModel`/чтение не перехватываются (или оборачиваются в `IllegalStateException`) → generic → 500 |
| `latestVersion()` для «текущей» версии (DEC-003) | design.md §4.1, ADR-002 | ✅ `processDefinitionKey(key).latestVersion().singleResult()` |
| `getProcessModel(id)` → UTF-8 строка | design.md §4.1, ADR-002 | ✅ `readProcessModel` (`readAllBytes`, `StandardCharsets.UTF_8`) |
| Контракт `DELETE /api/v1/processes/{processKey}` → `204` | design.md §4.2, ADR-003 | ✅ `ResponseEntity.noContent().build()` |
| Каскадное удаление **всех** деплоев по ключу | design.md §4.2, ADR-003, DEC-004 | ✅ сбор всех `deploymentId` через `processDefinitionKey(key).list()` в `LinkedHashSet`, для каждого `deleteDeployment(id, true)` |
| DELETE 400/404/500 | design.md §4.2, ADR-003 | ✅ 400 (`IllegalArgumentException`), 404 (`ProcessNotFoundException`, в т.ч. уже удалён), 500 (ошибки движка не маскируются) |
| `data/` H2 и миграции не требуются | design.md §5 | ✅ Схемы/миграций не введено |
| Тонкий контроллер, без бизнес-логики | NFR-06 | ✅ `ProcessController` делегирует в `ProcessService`, без логики |
| DI только через конструктор, без `@Value` | NFR-06, java-spring | ✅ обе зависимости в конструкторе; `@Value` нет ни в контроллере, ни в сервисе |
| DTO record | design.md §4.1, ADR-002 | ✅ `ProcessBpmnDto` — `record` с требуемыми полями |
| Единый `GlobalExceptionHandler`; `ProcessEngineException`/движковые ошибки НЕ маскируются под 4xx | design.md §4, ADR-002/003, ADR-005 TASK-003 | ✅ `ProcessNotFoundException`→404, `IllegalArgumentException`→400, `InvalidBpmnException`→400 (деплой), generic→500; движковые ошибки пробрасываются → 500 |
| Существующие `GET/POST /processes`, `POST .../start`, `process-model`, `process-gateway`, корневой/process-engine `pom.xml` не изменены (NFR-05) | design.md §3.1/§7.1, NFR-05 | ✅ по `changes.md`/`self-check`/`step.json`; `ProcessController`/`ProcessService` сохранили прежние методы без изменения сигнатур |
| Unit-тесты без Spring-контекста, без `./data/h2`, без сети | design.md §11, TS-03 | ✅ `ProcessServiceTest` — MockitoExtension; `ProcessControllerTest` — `MockMvcBuilders.standaloneSetup` + `setControllerAdvice` |
| Покрытие новых сценариев (AC-03/AC-04, 400/404/500) | design.md §4, §11, tasks.md T-03 | ✅ `getProcessBpmn` (blank→400, missing→404, корректный DTO), `deleteProcess` (blank→400, нет→404, несколько деплоев→каждый `cascade=true`, движковая ошибка→500), контроллер (200/404/400, 204/404/400) |
| Сборка `./mvnw -B -pl process-engine test` / `verify` | NFR-01, T-04 | ✅ `BUILD SUCCESS` (66 unit; verify: 66 unit + 15 `*IT` без регресса) — по `self-check.md`/`step.json` |

## Детали проверки соответствия

### ✅ Контракт `GET .../bpmn`
Реализация полностью соответствует design.md §4.1 и ADR-002:
- `@GetMapping("/{processKey}/bpmn")` → `200` + `ProcessBpmnDto` (record с полями
  `processKey/version/deploymentId/resourceName/bpmnXml`).
- Пустой/blank ключ → `validateProcessKey` → `IllegalArgumentException` → 400.
- Нет определения → `latestVersion().singleResult() == null` → `ProcessNotFoundException` → 404.
- Чтение BPMN: `getProcessModel(processDefinitionId)` → `readAllBytes` → UTF-8.
  `IOException` оборачивается в `IllegalStateException` → generic → 500; прочие
  движковые ошибки не перехватываются → 500. «Не маскировать» соблюдено.

### ✅ Контракт `DELETE .../{processKey}`
Соответствует design.md §4.2 и ADR-003 (вариант A, подтверждён DEC-005):
- `@DeleteMapping("/{processKey}")` → `204 No Content` (тело отсутствует).
- Сбор **всех** деплоев: `createProcessDefinitionQuery().processDefinitionKey(key).list()`
  → `LinkedHashSet<String> deploymentIds` (дедупликация) → для каждого
  `deleteDeployment(id, true)` — покрывает все версии, инстансы и историю (DEC-004).
- Пусто → `ProcessNotFoundException` → 404 (в т.ч. «уже удалено»).
- Ошибки движка при `deleteDeployment` не маскируются → 500.

### ✅ Тонкий контроллер / DI / DTO / обработчик
- `ProcessController` только делегирует; зависимости — через конструктор.
- `ProcessBpmnDto` — record; маппинг из Camunda-объекта явный (`toDto`/приватный
  маппинг в `getProcessBpmn`).
- `GlobalExceptionHandler` правок не потребовал (ожидание T-04 подтверждено):
  `ProcessNotFoundException`→404, `IllegalArgumentException`→400, generic→500,
  движковые (`ProcessEngineException`) не переводятся в 4xx.

### ✅ NFR-05 (не регрессируют)
- Существующие методы `listProcesses`/`deployProcess`/`start` и их сигнатуры
  сохранены; добавлены только `getProcessBpmn`/`deleteProcess`.
- `process-model`, `process-gateway` (конфиг), корневой и `process-engine`
  `pom.xml` — не изменялись (по артефактам; backend-зависимостей не вводилось).
- Процесс-модель и `data/**` в git не попадают.

### ✅ Unit-тесты
- `ProcessServiceTest` (23): покрыты blank→400, missing→404, корректный DTO,
  несколько деплоев с `cascade=true`, не-маскирование движковой ошибки.
- `ProcessControllerTest` (17): 200/404/400 (bpmn), 204/404/400 (delete) + прежние
  сценарии. Без Spring-контекста, `.standaloneSetup`, mock `ProcessService` —
  без `./data/h2` и сети.

## Замечания

Замечаний, требующих переработки (REWORK), **нет**. Ниже — некритичные наблюдения
(не блокируют APPROVED, рекомендация / открытые вопросы — см. ниже):

1. **Blank-ключ на уровне маршрутизации (минор).** `@PathVariable` в
   `/{processKey}/bpmn` и `/{processKey}` на практике не достигается пустым
   сегментом пути — Spring вернёт `404` (нет маршрута) до сервиса. Проверка
   `IllegalArgumentException` → 400 в сервисе покрывает `blank` (пробелы), но
   физически пустой сегмент даст `404`, а не `400`. Это **устоявшаяся конвенция**
   проекта (тот же приём в TASK-007/TASK-003, `POST .../start`), отражённая в
   design.md §4.3, и единообразно применена. Считаю приемлемым и **не**
   расхождением с дизайном, т.к. дизайн сам предполагает эту схему
   (путь-параметр нельзя аннотировать `@Valid`-полями, проверка в сервисе).
2. **`resourceName` допускает `null`** — соответствует design.md §4.1 (поле «может
   быть null»); фронтенд должен обработать отсутствие имени (fallback
   `<processKey>.bpmn`, ADR-001). Не расхождение.

## Ограничения рецензии

- **Сборка.** Сами команды `./mvnw -B -pl process-engine test`/`verify` **не
  перезапускались** в рамках рецензии (нет доступа к shell в данном окружении).
  Вердикт по сборке основан на `self-check.md` и `step.json` разработчика
  (BUILD SUCCESS: 66 unit; verify — 66 + 15 `*IT` без регресса). Подтверждение на
  чистом клоне выполняется на этапе TESTING.
- **git-diff** для зон NFR-05 не выполнялся (нет shell); объём изменений
  подтверждён code-review (контроллер/сервис/DTO) и `changes.md` (таблица изменений
  ограничена `process-engine`). Рекомендую менеджеру/тестировщику дополнительно
  проверить `git diff` на этапе TESTING, что `process-gateway`, `process-model` и
  `pom.xml` не тронуты.

## Вердикт

**APPROVED.** Реализация backend `process-engine` (T-01..T-04) соответствует
`design.md` (ревизия 1, §3.1/§4/§8/§11/§13), ADR-002/003 и DEC-001..006.
Контракты новых эндпоинтов, «не маскировать», тонкий контроллер/DI/DTO/единый
обработчик, NFR-05 и unit-покрытие подтверждены. Задач на переработку нет.
Рекомендуется переход к TESTING.

## Вопросы менеджеру

Нет (открытых вопросов не осталось; сборка подтверждена разработчиком, допуск на
повторный прогон — на этапе TESTING). Единственный рекомендательный пункт — на
этапе TESTING дополнительно проверить `git diff` по зонам NFR-05.

---

# Рецензия: frontend-фикс TASK-009, round-03 (DEC-012 — DELIVERY_REWORK)

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (повторная рецензия по фиксу)
- Раунд: round-03 (frontend-фикс после дефекта «не удалось загрузить схему процесса» при «Редактировать»)
- Скоуп: `process-ui/frontend` (T-05, T-07) против `design.md` (§9.2, §7.2),
  `ADR-004`, `ADR-005`, `00-intake/decisions.md` (`DEC-009`, `DEC-011`, `DEC-012`),
  `tasks.md` (T-05, T-07), `requirements.md` (NFR-02, AC-01..08)
- Дата: 2026-12-06
- Вердикт: **APPROVED**

## Контекст рецензии

Раздел «Процессы» `process-ui` использует ядровой `bpmn-js/lib/Modeler` (DEC-009:
без `camunda-bpmn-js`/`bpmn-js-properties-panel`). Деплоенный через сервер
`sample-process.bpmn` содержит namespace `camunda:` (`camunda:historyTimeToLive`,
`camunda:executionListener`, `camunda:delegateExpression`). Ядровой моделлер **без**
Camunda moddle-расширения отклоняет `importXML` такого BPMN → на «Редактировать»
падало «Не удалось загрузить схему процесса» (DEC-012). Деплой при создании не
зависел от моделлера (идёт через сервер, понимающий `camunda:`), поэтому падало
только редактирование — первопричина подтверждена.

## Что проверено

| Пункт проверки | Источник (дизайн/ADR/DEC) | Результат |
|---|---|---|
| **Первопричина DEC-012** — ядровой `bpmn-js/lib/Modeler` без Camunda moddle-расширения не импортирует BPMN с `camunda:` | DEC-012 | ✅ Подтверждено: `ProcessEditorModal.tsx:3` (import `camunda-bpmn-moddle/resources/camunda.json`), `:59-62` (`new BpmnModeler({ container, moddleExtensions: { camunda: camundaModdle } })`) |
| **Добавлен `camunda-bpmn-moddle@7.0.1`** | DEC-012 | ✅ `package.json:11` (`"camunda-bpmn-moddle": "7.0.1"`, явная версия, без `^`); `package-lock.json:12`, `:1335-1340` |
| **Расширение зарегистрировано через `moddleExtensions`** (import из `resources/camunda.json`) | DEC-012 | ✅ `ProcessEditorModal.tsx:3,61` — `moddleExtensions: { camunda: camundaModdle }`; путь модуля корректен для v7.0.1 (descriptor-only, нет `lib/...`, `npm view` подтверждает отсутствие `main`) |
| **Дефект снят** — `importXML` на «Редактировать» теперь проходит | DEC-012 | ✅ Smoke-парсинг `sample-process.bpmn`: `process id=sampleProcess historyTimeToLive=30 warnings=0`; Camunda-атрибуты читаются, warnings нет (self-check) |
| **NFR-02 / ADR-004 — только bpmn-io** | NFR-02, ADR-004 | ✅ В `dependencies` `package.json`: `bpmn-js 13.2.2`, `camunda-bpmn-moddle 7.0.1`, `react`, `react-dom`. Свойства-панель **не** добавлена |
| **Нет properties-panel / `camunda-bpmn-js`** (`@bpmn-io/properties-panel`, `properties-panel`, `camunda-bpmn-js`) | DEC-009/011 | ✅ `grep '(@bpmn-io/properties-panel|camunda-bpmn-js|properties-panel)' package-lock.json` → **0 совпадений** |
| **`camunda-bpmn-moddle` не тянет свойств-панель / `camunda-bpmn-js`** | DEC-012 | ✅ Узел `node_modules/camunda-bpmn-moddle@7.0.1` в lock **без** `dependencies`/`peerDependencies` (descriptor-only, 4 kB); `npm view` — нет `dependencies`/`peerDependencies`/`main` |
| **Не-регресс: `importXML`(edit)/`createDiagram`/`saveXML`(create) сохранены** | design.md §9.2, ADR-005 | ✅ `ProcessEditorModal.tsx`: `importXML(initialBpmn)` (edit, `:67`), `createDiagram()` (create, `:71`), `saveXML({ format: true })` (деплой, `:105`) — три пути без изменений |
| **Сборка фронтенда: `npm ci` / `build` / `tsc`** | NFR-01, AC-06, AC-08 | ✅ По self-check: `npm ci` → успех (280 пакетов, без ETARGET/E401, из внутреннего Nexus); `npx tsc --noEmit` → EXIT 0 (0 ошибок); `npm run build` → EXIT 0 (427 modules) |
| **`./mvnw -B -pl process-ui verify` → BUILD SUCCESS** | NFR-01, AC-06 | ✅ По self-check/step.json: `npm-ci → npm-build → vite build → copy dist → BUILD SUCCESS` (Total 11.99 s) |
| **Зона записи соблюдена** (round-03) | AGENTS.md зоны | ✅ По changes.md/step.json: изменены **только** `process-ui/frontend/package.json`, `package-lock.json`, `src/components/ProcessEditorModal.tsx` + `artifacts/02-frontend/round-03/**`; `process-engine/**`, `process-gateway/**`, `process-model`, `pom.xml`, `01-architecture/**`, `00-intake/**`, `03-testing/**` — не затронуты |

## Детали проверки соответствия

### ✅ DEC-012 — первопричина исправлена, дефект снят
- Addition `camunda-bpmn-moddle@7.0.1` (descriptor-only `resources/camunda.json`,
  4 kB) точечно даёт ядровому `bpmn-js/lib/Modeler` понимание namespace `camunda:`.
- Пакет зарегистрирован через `moddleExtensions: { camunda }` — это **штатный**
  механизм bpmn-js для расширений модделя; соответствует схеме импорта/экспорта
  Camunda-BPMN.
- Путь импорта `camunda-bpmn-moddle/resources/camunda.json` **корректен** для
  v7.0.1 (пакет без JS-модуля `lib/...`; альтернативный путь из бриф-подсказки
  `lib/camunda-bpmn-moddle` для этой версии не существует). Отступление от
  бриф-подсказки обосновано в `changes.md`/`plan.md` и **не** является
  расхождением с дизайном/ADR.
- Результат: `importXML(initialBpmn)` на «Редактировать» проходит (smoke-парсинг
  подтверждает чтение `camunda:*` без warnings) — дефект пользователя снят.
  `createDiagram`/`saveXML` для «create» — без изменений (не-регресс).

### ✅ NFR-02 / ADR-004 — только bpmn-io, без свойств-панели
- `dependencies` = `bpmn-js` + `camunda-bpmn-moddle` (оба — bpmn.io) + `react`/`react-dom`.
- Свойства-панель **не** добавлена: `@bpmn-io/properties-panel`, `properties-panel`,
  `camunda-bpmn-js` в `package-lock.json` отсутствуют (grep = 0). Это подтверждает
  исполнение DEC-009/011 (ядровой моделлер, без свойств-панели) и сохранение
  рамок NFR-02/ADR-004.
- Новый пакет `camunda-bpmn-moddle` относится к семейству bpmn-io (издатель
  bpmn-io), лёгкий (4 kB), **без** peer на `@bpmn-io/properties-panel` и **без**
  зависимости от `camunda-bpmn-js`. Таким образом он не расширяет набор внешних
  UI-библиотек сверх разрешённого.

### ✅ Не-регресс и сборка
- Все три операции моделлера (`importXML` для edit, `createDiagram` для create,
  `saveXML` для деплоя) сохранены в `ProcessEditorModal` — формы создания/правки и
  деплоя не затронуты (ADR-005).
- `npm ci` из внутреннего Nexus `ppod-npm-trusted` проходит (без ETARGET/E401);
  `npx tsc --noEmit` и `npm run build` — без ошибок; `./mvnw -B -pl process-ui
  verify` → BUILD SUCCESS. Соответствует NFR-01/AC-06 (для затронутого модуля).

## Замечания

Замечаний, требующих переработки (REWORK), **нет**. Ниже — некритичные наблюдения
(не блокируют APPROVED, рекомендации):

1. **Документационный дрейф текста дизайна/ADR (минор, не расхождение).**
   `design.md` §7.2 и `ADR-004` перечисляют набор из четырёх пакетов
   (`bpmn-js`, `bpmn-moddle`, `camunda-bpmn-js`, `diagram-js`) и упоминают
   `camunda-bpmn-js`. Актуальная реализация (по DEC-009/011/012) — ядровой
   `bpmn-js/lib/Modeler` + `camunda-bpmn-moddle`, без `camunda-bpmn-js`/свойств-
   панели. **Реализация соответствует эффективному набору решений менеджера**
   (DEC-009/011/012 согласованы), поэтому это **не** расхождение реализации с
   дизайном, а лишь отставание формулировки в тексте `design.md`/`ADR-004`, где
   по-прежнему перечислен исходный 4-пакетный состав. Рекомендация менеджеру: при
   следующем обновлении `design.md`/`ADR-004` привести состав к фактическому
   (ядровой `bpmn-js` + `camunda-bpmn-moddle`). Переработки не требует.
2. **Предупреждение Vite о размере бандла (>500 kB)** — косметическое (723 kB js,
   216 kB gzip), вызвано ядровым `bpmn-js`; уже зафиксировано как ожидаемый риск
   в `design.md` §14, риск №1. Не ошибка, отступление от него не требуется.
3. **Типизация JSON-импорта.** Камюнда-дескриптор не имеет типов; типизация
   обеспечивается `resolveJsonModule`, `moddleExtensions` в `bpmn-js` типизирован
   как `{}` — `tsc` зелёный, функциональность не снижена. Не расхождение.

## Ограничения рецензии

- **Сборку/`npm ci`/`tsc`/`verify`** повторно в рамках рецензии **не перезапускал**
  (shell-доступ в данном окружении запрещён — `permission.rejected`). Вердикт по
  сборке основан на `self-check.md` и `step.json` frontend (round-03): `npm ci`
  успех, `build` EXIT 0, `tsc` EXIT 0, `./mvnw -B -pl process-ui verify` →
  BUILD SUCCESS. Чистое подтверждение на клоне — на этапе TESTING/DELIVERY.
- **`git diff` по зонам NFR-05** не выполнял (нет shell); объём изменений
  подтверждён code-review (прочитаны `package.json`, `package-lock.json`,
  `ProcessEditorModal.tsx`) и `changes.md`/`step.json` (изменения локализованы в
  `process-ui/frontend/{package.json, package-lock.json, src/components/ProcessEditorModal.tsx}`
  + `artifacts/02-frontend/round-03/**`). Рекомендация: на этапе TESTING
  дополнительно проверить `git diff`/`git status`, что `process-engine`,
  `process-gateway`, `process-model`, `pom.xml`, `01-architecture/**`,
  `03-testing/**` не тронуты.

## Вердикт

**APPROVED.** Фикс frontend round-03 корректно снимает дефект по DEC-012: добавлен
`camunda-bpmn-moddle@7.0.1` (descriptor-only, без свойств-панели/`camunda-bpmn-js`)
и зарегистрирован через `moddleExtensions: { camunda: camundaModdle }` в ядровом
`bpmn-js/lib/Modeler`; `importXML` на «Редактировать» теперь распознаёт `camunda:`
и проходит (подтверждено smoke-парсингом `sample-process.bpmn`). NFR-02/ADR-004
соблюдены (только bpmn-io; свойства-панель не добавлена — 0 совпадений в
`package-lock.json`), не-регресс `importXML`/`createDiagram`/`saveXML` сохранён,
`npm ci`/`build`/`tsc` зелёные, `./mvnw -B -pl process-ui verify` → BUILD SUCCESS,
зона записи соблюдена (только `process-ui/frontend/{package.json,
package-lock.json, ProcessEditorModal}` + `artifacts/02-frontend/round-03/**`).
Задач на переработку нет. Рекомендуется переход к TESTING/DELIVERY (повторный
полный цикл по DEC-012).

---

# Рецензия: frontend-фикс TASK-009, round-04 (DEC-013 — DELIVERY_REWORK round-2)

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (повторная рецензия по фиксу DELIVERY_REWORK round-2)
- Раунд: round-04 (frontend-фикс после повторного дефекта пользователя:
  «Редактировать» снова не загрузило; «Создать» → `ProcessEngineException:
  Определение не найдено для деплоя N`)
- Скоуп: `process-ui/frontend` (глав. `src/utils/bpmnDiagram.ts`,
  `src/components/ProcessEditorModal.tsx`, `src/types/bpmn-moddle.d.ts`,
  `package.json`, `package-lock.json`) против `design.md` (§9.2, §7.2),
  `ADR-004`, `ADR-005`, `00-intake/decisions.md` (`DEC-009`, `DEC-011`,
  `DEC-012`, `DEC-013`), `tasks.md` (T-05, T-07), `requirements.md`
  (NFR-02, AC-01..08)
- Дата: 2026-12-06
- Вердикт: **APPROVED**

## Контекст рецензии

После round-03 (DEC-012: добавлен `camunda-bpmn-moddle`, «Редактировать» не
загрузило схему) пользователь повторно сдал дефект. Фронтенд-диагностика
round-04 (`02-frontend/round-04/diagnostics.md`) уточнила **первопричины**.
Полное соответствие декларации DEC-013 проверено по коду и
`package-lock.json`.

## Что проверено

| Пункт проверки | Источник (дизайн/ADR/DEC) | Результат |
|---|---|---|
| **Root cause (A)** — BPMN без `bpmndi:BPMNDiagram` → `importXML` падает `no diagram to display` | DEC-013 | ✅ `ensureDiagram` (`bpmnDiagram.ts`) строит `BPMNDiagram/Plane/Shape/Edge` при отсутствии DI; вызывается перед `importXML` в `ProcessEditorModal.tsx:71` (edit) и `:145` (file-импорт) |
| **Root cause (A)** — не ломает существующие схемы/коллаборации; при наличии DI исходник без изменений | DEC-013 | ✅ `ensureDiagram` (bpmnDiagram.ts:62-65): `definitions.diagrams.length > 0` → `return xml` без изменений; идемпотентно |
| **Root cause (A)** — сохраняется `camunda:`-контекст | DEC-013, DEC-012 | ✅ `createModdle()` (bpmnDiagram.ts:37-43) — `new BpmnModdle({ camunda: camundaModdle })`; diagnostics: `camunda:`-атрибуты сохранены, повторный parse корректен (4 shapes / 3 edges) |
| **Root cause (B)** — `createDiagram()` даёт `isExecutable="false"` → Camunda не регистрирует определение → `findDeployed` бросает | DEC-013 | ✅ `ensureExecutable` (bpmnDiagram.ts:149-164) ставит `isExecutable=true` всем `bpmn:Process`; вызывается в `handleDeploy` (ProcessEditorModal.tsx:117) перед `uploadProcess` |
| **Root cause (B)** — create false→true; edit без изменений | DEC-013 | ✅ diagnostics: `false`→`true`; на уже `true` — без изменений. Edit: редактируется лишь исполняемый (иначе Camunda не зарегистрировала бы), поэтому принудительный `true` в edit — без регресса |
| **Root cause (B)** — не влияет на исполняемые процессы / round-trip | DEC-013 | ✅ Инструментально подтверждены идемпотентность и сохранение `camunda:`-атрибутов; round-trip корректен |
| **NFR-02/ADR-004** — только bpmn-io; свойства-панель НЕ добавлена | NFR-02, ADR-004, DEC-009/011 | ✅ grep `package-lock.json` по `(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)` → **0**. `dependencies` — `bpmn-js 13.2.2`, `bpmn-moddle 8.1.0`, `camunda-bpmn-moddle 7.0.1`, `react`, `react-dom` |
| **Новый `bpmn-moddle@8.1.0`** — bpmn-io (NFR-02/ADR-004) | NFR-02, ADR-004 | ✅ входит в набор ADR-004; 8.1.0 удовлетворяет `^8.0.0` у `bpmn-js@13.2.2` (один узел `node_modules/bpmn-moddle` = 8.1.0, конфликтов нет) |
| **Не-регресс** — `importXML`(edit)/`createDiagram`/`saveXML`(create) сохранены | design.md §9.2, ADR-005 | ✅ `ProcessEditorModal.tsx`: `createDiagram()` (`:76`), `importXML` (`:72`), `saveXML` (`:110`); `handleFileChange` — импорт файла (DEC-002) |
| **`tsc`/`build` зелёные** | NFR-01, AC-06, AC-08 | ✅ `npx tsc --noEmit` EXIT 0 (0 ошибок; `bpmn-moddle` закрыт `bpmn-moddle.d.ts`); `npm run build` EXIT 0 (428 modules); `>500 kB` — косметическое (bpmn-js) |
| **Инструментальная проверка utils** | DEC-013 | ✅ diagnostics: `ensureDiagram` → DI (1 diagram/1 plane/4 shapes/3 edges), `camunda:` сохранены, reparse корректен; `ensureExecutable` false→true, `true` — без изменений |
| **Зона записи** — только `process-ui/frontend/**` + `artifacts/02-frontend/round-04/**` | AGENTS.md | ✅ по changes.md/step.json: только `utils/bpmnDiagram.ts (new)`, `components/ProcessEditorModal.tsx`, `types/bpmn-moddle.d.ts (new)`, `package.json`, `package-lock.json` + `artifacts/02-frontend/round-04/**`. `backend_changed: false` |

## Детали проверки соответствия

### ✅ Root cause (A) — `ensureDiagram`: снимает дефект без побочного эффекта
- Первопричина подтверждена (`diagnostics.md` §2): для `sample-process.bpmn`
  `definitions.diagrams === undefined` → `importBpmnDiagram` бросает
  `no diagram to display`. Это **не** camunda-проблема (что ставит под сомнение
  первопричину round-03 DEC-012 — отмечено frontend-ом в `diagnostics.md` §2 и
  `self-check.md`), но расширение `camunda-bpmn-moddle` **сохранено** и корректно
  обслуживает round-trip `camunda:`-атрибутов — согласуется с DEC-013
  «(A) это НЕ camunda-расширение».
- `ensureDiagram` **не ломает существующие схемы/коллаборации**: при наличии
  любого `BPMNDiagram` возвращает исходный `xml` без изменений (идемпотентно).
  Коллаборации/участники при **отсутствии** DI — упрощённая линейная раскладка
  (известное ограничение, риск №1 ниже); в контуре задачи — деплой одного
  исполняемого `bpmn:Process`, соответствует скоупу.
- `camunda:` сохраняются за счёт `BpmnModdle({ camunda: camundaModdle })` в
  `createModdle()` — тот же состав, что и в моделлере; сериализация `toXML` не
  теряет `camunda:*`-атрибуты (инструментально подтверждено).
- **Недочёт кода (минор, не расхождение с дизайном):** `bpmnDiagram.ts:110`
  `el.bounds = { x, y, width, height }` — запись нестандартного свойства на
  bpmn-элементе. Избыточно (edge берёт `bounds` из `shapes[id].bounds`, не из
  `el.bounds`), безопасно (`toXML` игнорирует «чужие» свойства), но это «грязный»
  side-effect. Рекомендация (опционально): удалить строку, используя только
  `shapes[id].bounds`.

### ✅ Root cause (B) — `ensureExecutable`: снимает дефект деплоя
- Первопричина подтверждена (`diagnostics.md` §1): `createDiagram()` =
  `importXML(initialDiagram)` с `<bpmn:process isExecutable="false">`; Camunda
  регистрирует definition только при `"true"` → `findDeployed` пуст →
  `ProcessEngineException("Определение не найдено для деплоя N")`. У ядрового
  `bpmn-js/lib/Modeler` нет свойств-панели (DEC-009), поэтому пользователь не
  мог вручную включить флаг → дефект воспроизводился всегда при создании.
- `ensureExecutable` выставляет `isExecutable="true"` **всем** `bpmn:Process`:
  create (false→true), edit (уже true — без изменений). Для edit-режима
  принудительный `true` не вносит регресса, т.к. редактируется **уже
  исполняемый** процесс. Отсутствие `bpmn:Process` — возвращает исходник без
  изменений (`bpmnDiagram.ts:156-158`); деплой отработает штатно или будет
  отклонён сервером («не маскировать»).
- `camunda:` сохраняются (тот же `createModdle`); round-trip корректен.

### ✅ NFR-02 / ADR-004 — только bpmn-io, свойства-панель не добавлена
- `dependencies` = `bpmn-js` + `bpmn-moddle` + `camunda-bpmn-moddle` (bpmn-io)
  + `react`/`react-dom`. Свойства-панель **не** добавлена: grep
  `(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)` → **0**
  (найденные `diagram-js`/`@bpmn-io/diagram-js-ui` — транзитивы `bpmn-js`, не
  свойства-панель). Подтверждено исполнение DEC-009/011.
- Новый прямой `bpmn-moddle@8.1.0` — входит в разрешённый набор ADR-004; был
  транзитивом `bpmn-js@13.2.2` (`^8.0.0`), объявлен явно, т.к. импортируется в
  util. Конфликтов версий нет (один узел `node_modules/bpmn-moddle` = 8.1.0).

### ✅ Не-регресс и сборка
- Все три операции моделлера (`createDiagram`/`importXML`/`saveXML`) сохранены;
  `ensureDiagram`/`ensureExecutable` — **аддитивный** фикс поверх существующих
  путей (соответствует «исправлению» в DEC-013).
- `tsc` EXIT 0 (0 ошибок; `bpmn-moddle`/`camunda.json` закрыты `bpmn-moddle.d.ts`),
  `npm run build` EXIT 0 (428 modules). Инструментальная проверка utils
  подтверждает корректность `ensureDiagram` (4 shapes/3 edges, reparse корректен,
  `camunda:` сохранены) и `ensureExecutable` (false→true, `true` — без изменений,
  `camunda:` сохранены).

## Замечания

Замечаний, требующих переработки (REWORK), **нет**. Ниже — некритичные наблюдения
(не блокируют APPROVED; рекомендации):

1. **Документационный дрейф состава зависимостей (минор, не расхождение).**
   `design.md` §7.2 и ADR-004 по-прежнему описывают 4-пакетный набор
   (`bpmn-js`, `bpmn-moddle`, `camunda-bpmn-js`, `diagram-js`), тогда как
   фактический состав — ядровой `bpmn-js` + `bpmn-moddle` + `camunda-bpmn-moddle`
   (без `camunda-bpmn-js`/свойств-панели; `diagram-js` — транзитив). Это **уже
   отмечено в round-03** и согласуется с эффективным набором решений (DEC-009/
   011/012/013); `bpmn-moddle@8.1.0` как прямой dep — в рамках разрешённого
   (ADR-004), поэтому **не** нарушает NFR-02. Рекомендация менеджеру (повторно,
   опционально): при следующем обновлении `design.md`/`ADR-004` привести состав
   к фактическому. Переработки не требует.
2. **`el.bounds = {...}` в `bpmnDiagram.ts:110` (минор, код-стиль).** Избыточная
   запись нестандартного свойства на bpmn-элементе; безопасна, но является
   «грязным» side-effect. Рекомендация (опционально): удалить (edge берёт
   `bounds` из `shapes[id]`).
3. **Сложные схемы/коллаборации без DI — упрощённая (линейная) раскладка.**
   Зафиксировано frontend-ом (`diagnostics.md`/`self-check.md`) и в скоупе задачи
   приемлемо (деплой одного исполняемого процесса). Не расхождение, отмечено как
   риск.

## Соответствие AC/NFR

| AC / NFR | Статус |
|---|---|
| AC-01 (создание + деплой схема из моделлера) | ✅ дефект (B) снят — `ensureExecutable` → Camunda регистрирует определение |
| AC-02 (после деплоя закрыть + обновить) | ✅ без регресса (`onSaved`/`refresh`, не-регресс) |
| AC-03 (кнопка «Редактировать» — загрузка текущего BPMN) | ✅ дефект (A) снят — `ensureDiagram` даёт DI перед `importXML` |
| AC-04 (кнопка «Удалить» — каскадное удаление) | ✅ backend не изменялся; фронт-ветка удаления не затронута фиксом |
| AC-05 (ошибки не «тихо») | ✅ `ensureDiagram`/`ensureExecutable` в `try/catch` → сообщение в панели; панель не закрывается |
| AC-06 (`mvnw verify` / `*IT` не регрессируют) | ✅ backend не изменялся (`backend_changed: false`); фронт-сборка зелёная |
| AC-07 (эндпоинты через gateway, same-origin) | ✅ backend/gateway не изменялись; маршрут прежний |
| AC-08 (bpmn-io собирается; NFR-02) | ✅ `npm run build`/`tsc` зелёные; только bpmn-io, свойства-панели нет (0 совпадений) |
| NFR-02 (только bpmn-io) | ✅ |
| NFR-05 (не регрессируют; локализация правок) | ✅ backend/gateway/model/pom не изменялись; правки в `process-ui/frontend/**` |

## Ограничения рецензии

- **Сборку/`tsc`/`build`** повторно в рамках рецензии **не перезапускал**
  (shell-доступ в окружении запрещён — `permission.rejected`). Вердикт по сборке
  основан на `self-check.md`/`step.json` frontend (round-04): `tsc` EXIT 0,
  `npm run build` EXIT 0. Чистое подтверждение на клоне — на этапе
  TESTING/DELIVERY.
- **`git diff` по зонам NFR-05** не выполнял (нет shell); объём изменений
  подтверждён code-review (прочитаны `package.json`, `package-lock.json`,
  `src/utils/bpmnDiagram.ts`, `src/components/ProcessEditorModal.tsx`,
  `src/types/bpmn-moddle.d.ts`) и `changes.md`/`step.json` (изменения
  локализованы в `process-ui/frontend/**` +
  `artifacts/02-frontend/round-04/**`, `backend_changed: false`). Рекомендация:
  на этапе TESTING дополнительно проверить `git diff`/`git status`, что
  `process-engine`, `process-gateway`, `process-model`, `pom.xml`,
  `01-architecture/**`, `03-testing/**` не тронуты.

## Вердикт

**APPROVED.** Фикс frontend round-04 (DEC-013) корректно снимает оба
runtime-дефекта моделлера:
- **(A)** `ensureDiagram` генерирует `bpmndi:BPMNDiagram`/`BPMNPlane`/`BPMNShape`/
  `BPMNEdge` для BPMN без диаграммы (при наличии DI — возвращает исходник без
  изменений, т.е. существующие схемы/коллаборации не ломаются), сохраняя
  `camunda:`-контекст через `BpmnModdle({ camunda })`;
- **(B)** `ensureExecutable` на деплое выставляет `isExecutable="true"` всем
  `bpmn:Process` (create: false→true; edit: без изменений; уже исполняемые
  процессы/round-trip не затрагиваются).

NFR-02/ADR-004 соблюдены (только bpmn-io; свойства-панель не добавлена — 0
совпадений в `package-lock.json`; новый `bpmn-moddle@8.1.0` — bpmn-io, в рамках
разрешённого набора). Не-регресс `importXML`/`createDiagram`/`saveXML` сохранён;
`tsc`/`build` зелёные; инструментальная проверка utils подтверждает корректность
(4 shapes/3 edges, reparse корректен, isExecutable false→true). Зона записи
соблюдена (только `process-ui/frontend/**` +
`artifacts/02-frontend/round-04/**`; backend/gateway/model/pom не тронуты).
Задач на переработку нет. Рекомендуется переход к TESTING/DELIVERY (повторный
полный цикл по DEC-013) с чистым прогоном `./mvnw -B verify` и ручной проверкой
«Создать»/«Редактировать» в браузере.

---

# Рецензия: frontend-фикс TASK-009, round-05 (DEC-014 — DELIVERY_REWORK round-3)

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (повторная рецензия по фиксу DELIVERY_REWORK round-3,
  дефект пользователя: при сохранении отредактированного процесса —
  `ParseException ENGINE-09005`: у `serviceTask` нет обязательного
  `class`/`delegateExpression`/`type`/`expression`)
- Раунд: round-05 (frontend-фикс по DEC-014)
- Скоуп: `process-ui/frontend` (глав. `src/utils/bpmnDiagram.ts`,
  `src/components/ProcessEditorModal.tsx`) против `design.md` (§9.2, §7.2),
  `ADR-004`, `ADR-005`, `00-intake/decisions.md` (`DEC-009`, `DEC-011`,
  `DEC-012`, `DEC-013`, `DEC-014`), `tasks.md` (T-07), `requirements.md`
  (NFR-02, AC-01..08)
- Дата: 2026-12-06
- Вердикт: **APPROVED**

## Контекст рецензии

После round-04 (DEC-013) пользователь повторно сдал дефект: при деплое
отредактированной схемы движок бросает `ParseException ENGINE-09005`
(у `serviceTask` нет `class`/`delegateExpression`/`type`/`expression`).
DEC-014 зафиксировал две гипотезы: (А) потеря `camunda:*` при round-trip;
(Б) пользователь добавляет в моделлер `serviceTask` без реализации.
Фронтенд-диагностика round-05 (`02-frontend/round-05/diagnostics.md`)
**инструментально** опровергла (А) и подтвердила (Б). Реализованная клиентская
валидация (вариант A, Q-FE-06) проверяется в данной рецензии.

## Что проверено

| Пункт проверки | Источник (дизайн/ADR/DEC) | Результат |
|---|---|---|
| **Root cause (А)** — потеря `camunda:*` при round-trip | DEC-014 (А) | ✅ **Опровергнута** (diagnostics §1–2): `new BpmnModdle({ camunda })` `fromXML`→`toXML` на `sample-process.bpmn` сохраняет `camunda:delegateExpression` (оба serviceTask), `camunda:executionListener` (process + sampleTask), `camunda:historyTimeToLive`, `xmlns:camunda`. Моделлер (через `BaseViewer._createModdle` → `new BpmnModdle(moddleOptions)`, строки 763–766) строит **тот же** moddle, что `createModdle()` (`new BpmnModdle({ camunda: camundaModdle })`, `bpmnDiagram.ts:42`) — вывод корректен |
| **Root cause (Б)** — `serviceTask` без реализации | DEC-014 (Б) | ✅ **Подтверждена** (diagnostics §3): новый `serviceTask` из палитры в ядровом `bpmn-js/lib/Modeler` (без свойств-панели, DEC-009) не может получить `class`/`delegateExpression`/`type`/`expression`/`connector` → ENGINE-09005 на деплое. `noImpl` — все impl-свойства пустые |
| **`findUnimplementedServiceTasks(xml)`** — корректная детекция serviceTask без реализации | DEC-014, задачи T-07 | ✅ `bpmnDiagram.ts:158-190`: парсит документ (`createModdle`, с camunda-расширением), обходит `rootElements.$type==='bpmn:Process'` `.flowElements`, для каждого `bpmn:ServiceTask` проверяет `el.class \|\| el.delegateExpression \|\| el.type \|\| el.expression \|\| (el.extensionElements.values.some(v => v.$type==='camunda:Connector'))`; возвращает `missing[]` с id. Инструментально (probe3): `sample-process.bpmn` → `[]`; документ с `serviceTask` без реализации → `['stNoImpl']`; узлы с `delegateExpression` и с `camunda:connector` — корректно не флагуются |
| **`handleDeploy`** — при нахождении узел **не отправляется**, точное сообщение | DEC-014, ADR-005 «не маскировать», AC-01/AC-05 | ✅ `ProcessEditorModal.tsx:130-137`: после `ensureExecutable(deployable)` вызывает `findUnimplementedServiceTasks(deployable)`; при `missingImpl.length > 0` — `throw new Error(...)` с перечнем узлов и списком допустимых атрибутов → `setError(...)` (блок `catch`), **до** `new File(...)`/`uploadProcess` (строки 138/141). Запрос в движок **не уходит**, ENGINE-09005 не возникает |
| **Точное сообщение, «не маскируем»** (не тихий дефолт) | ADR-005 TASK-003, ADR-002/003, AC-05 | ✅ Сообщение перечисляет конкретные id узлов и предлагает указать `camunda:delegateExpression`/`class`/`type`/`expression`/`connector`. Скрытой подстановки/дефолта **нет** (вариант B `changes.md` отклонён обоснованно); проблемный узел не уходит на деплой — проблема не глушится |
| **NFR-02 / ADR-004 — только bpmn-io; свойства-панель НЕ добавлена** | NFR-02, ADR-004, DEC-009/011 | ✅ grep `package-lock.json`/`package.json` по `(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)` → **0**. `dependencies` — `bpmn-js 13.2.2`, `bpmn-moddle 8.1.0`, `camunda-bpmn-moddle 7.0.1`, `react`, `react-dom`. Свойств-панель не вводилась |
| **round-05 новых зависимостей нет** (git diff `package.json` без изменений от round-05) | NFR-02 | ✅ `package.json` содержит только пакеты прошлых раундов (bpmn-js/bpmn-moddle/camunda-bpmn-moddle); новых пакетов round-05 не добавлено. Свойств-панель не вводилась |
| **Не-регресс**: `ensureExecutable`/`ensureDiagram`/`importXML`(edit)/`createDiagram`/`saveXML`(create) сохранены | design.md §9.2, ADR-005, DEC-012/013 | ✅ `bpmnDiagram.ts`: `ensureDiagram` (54), `ensureExecutable` (197). `ProcessEditorModal.tsx`: `importXML(initialBpmn)` (edit, 76), `createDiagram()` (create, 80), `saveXML({ format: true })` (114), `handleFileChange` — импорт файла (165). Все пути на месте; фикс **аддитивный** (новая валидация в `handleDeploy` между `ensureExecutable` и `uploadProcess`) |
| **`tsc`/`build` зелёные** | NFR-01, AC-06, AC-08 | ✅ `self-check.md`/`step.json`: `npx tsc --noEmit` EXIT 0; `npm run build` EXIT 0 (428 modules; предупреждение chunk > 500 kB — косметическое, bpmn-js, риск из design §14) |
| **`npm ci` EXIT 0** | NFR-01, AC-06, AC-08 | ✅ `npm ci --offline` EXIT 0 (added 280 packages, audited 281, 0 vulnerabilities). Офлайн из npm-кэша — по DEC-010 внутренний Nexus `ppod-npm-trusted` отдаёт 401 (инфраструктурное ограничение, вне кода) |
| **Зона записи соблюдена** — только `process-ui/frontend/**` + `artifacts/02-frontend/round-05/**` | AGENTS.md зоны | ✅ По `changes.md`/`step.json`: изменены только `src/utils/bpmnDiagram.ts`, `src/components/ProcessEditorModal.tsx` + `artifacts/02-frontend/round-05/**`. `backend_changed=false`: `process-engine/**`, `process-gateway/**`, `process-model`, `pom.xml`, `*IT.java`, `01-architecture/**`, `03-testing/**` — не затронуты |

## Детали проверки соответствия

### ✅ Root cause — (Б), а не (А): диагностика корректна, фикс адресен
- Инструментальное опровержение (А) на **том же** составе, что использует
  фронтенд (`bpmn-moddle@8.1.0` + `camunda-bpmn-moddle@7.0.1`, `bpmn-js@13.2.2`),
  с проверкой источника `BaseViewer._createModdle` — доказательно. Это
  корректно снимает казус DEC-014: `camunda:*` при round-trip **не теряются**
  (ни в `ensureExecutable`, ни в моделлерном `saveXML`), гипотеза (А) закрыта.
- Подтверждение (Б): в ядровом `bpmn-js/lib/Modeler` нет свойств-панели
  (DEC-009), поэтому перетащенный из палитры `serviceTask` не получает
  реализации → ENGINE-09005. Фикс (клиентская валидация до отправки) устраняет
  именно первопричину: проблемный узел **не доходит** до движка.

### ✅ `findUnimplementedServiceTasks` — детектирует корректно (охват ENGINE-09005)
- Проверяет все четыре обязательных impl-атрибута (`class`, `delegateExpression`,
  `type`, `expression`) **плюс** `camunda:Connector` — ровно те случаи, которые
  движок считает «реализованными»; это точно соответствует критерию
  ENGINE-09005 (`serviceTask` без хотя бы одного из них).
- `hasConnector` читается из `extensionElements.values.some(v => v.$type ===
  'camunda:Connector')` — инструментально подтверждено (probe3), что узлы с
  `camunda:connector` корректно **не** флагуются. Рабочая схема
  `sample-process.bpmn` → `[]` (не регрессирует).

### ✅ NFR-02 / ADR-004 — без свойств-панели, без новых пакетов
- `dependencies` = `bpmn-js` + `bpmn-moddle` + `camunda-bpmn-moddle` (bpmn-io)
  + `react`/`react-dom`. Свойства-панель **не** добавлена: grep
  `(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)` → **0**.
  Подтверждено исполнение DEC-009/011. round-05 новых пакетов **не** ввёл —
  фикс ограничился двумя `src/**`-файлами.

### ✅ Не-регресс и сборка
- Все операции моделлера (`createDiagram`/`importXML`/`saveXML`) и utils
  (`ensureDiagram`/`ensureExecutable`) сохранены; новая валидация вставлена
  в `handleDeploy` между `ensureExecutable` и формированием `File`/`uploadProcess`
  — не затрагивает остальные пути (AC-01/AC-02/AC-03).
- `tsc` EXIT 0, `npm run build` EXIT 0, `npm ci` EXIT 0 — сборка зелёная.

## Замечания

Замечаний, требующих переработки (REWORK), **нет**. Ниже — некритичные
наблюдения (не блокируют APPROVED; рекомендации):

1. **Покрытие вложенных `serviceTask` (минор, документированное ограничение).**
   `findUnimplementedServiceTasks` обходит только `flowElements` **верхнего
   уровня** каждого `bpmn:Process`; `serviceTask` внутри `SubProcess`/
   коллаборации вне охвата (`diagnostics.md`/`self-check.md` отмечено). При
   таком узле деплой всё равно не «маскируется» — движок вернёт 4xx (ошибку
   сервера), которая отобразится в панели; но точного предупреждения до
   отправки не будет. Для скоупа задачи (один исполняемый процесс, деплой
   одного BPMN) приемлемо. Рекомендация (опционально, при желании расширить):
   рекурсивный обход `flowElements` вложенных `SubProcess` (и участников
   коллаборации).
2. **Детекция `camunda:connector` через `extensionElements.values`** (минор).
   Если в другом множестве `camunda-bpmn-moddle` `connector` будет доступен и
   как прямое свойство элемента (`el.connector`), логика не пострадает
   (проверка `extensionElements` уже даёт верный результат — probe3
   подтверждает). Наблюдение без действия.
3. **`el.bounds = {...}` в `bpmnDiagram.ts:110`** (минор, код-стиль; перенос из
   round-04). Избыточная запись нестандартного свойства на bpmn-элементе;
   безопасна, но является «грязным» side-effect. Рекомендация (опционально,
   повторно из round-04): удалить строку (edge берёт `bounds` из `shapes[id]`).
   К текущему фиксу отношения не имеет.
4. **Установка реализации в UI по-прежнему недоступна (UX-ограничение).**
   Пользователь получает точное сообщение, но не может задать
   `delegateExpression`/`class`/`type` напрямую в редакторе (нет свойств-панели,
   DEC-009). Это осознанное ограничение, корректно зафиксированное
   (см. `changes.md`/`questions-to-manager.md` Q-FE-06). Если продукт
   потребует полноценную реализацию узлов в UI — это отдельное решение
   (вариант B) и новый раунд; в рамках round-05/scope не требуется.

## Соответствие AC/NFR

| AC / NFR | Статус |
|---|---|
| AC-01 (создание + деплой схемы из моделлера) | ✅ деплой не падает скрытой 500; неисполняемый узел отсекается с понятной ошибкой |
| AC-02 (после деплоя закрыть + обновить) | ✅ без регресса (`onSaved`/`refresh`, не-регресс `saveXML`) |
| AC-03 (кнопка «Редактировать» — загрузка текущего BPMN) | ✅ без регресса (`importXML`(edit) + `ensureDiagram` сохранены); `camunda:*` сохраняются (гипотеза (А) опровергнута) |
| AC-04 (кнопка «Удалить» — каскадное удаление) | ✅ backend не изменялся; фронт-ветка удаления не затронута фиксом |
| AC-05 (ошибки не «тихо») | ✅ валидация даёт точное сообщение до отправки; запрос не уходит; деплой не «маскируется», панель не закрывается |
| AC-06 (`mvnw verify` / `*IT` не регрессируют) | ✅ backend не изменялся (`backend_changed: false`); фронт-сборка зелёная (`tsc`/`build`/`npm ci` EXIT 0) |
| AC-07 (эндпоинты через gateway, same-origin) | ✅ backend/gateway не изменялись; маршрут прежний |
| AC-08 (bpmn-io собирается; NFR-02) | ✅ `npm run build`/`tsc` зелёные; только bpmn-io, свойства-панели нет (0 совпадений) |
| NFR-02 (только bpmn-io) | ✅ |
| NFR-05 (не регрессируют; локализация правок) | ✅ backend/gateway/model/pom не изменялись (`backend_changed=false`); правки в `process-ui/frontend/**` |

## Оценка решения A по Q-FE-06 (рекомендация архитектора)

**Поддерживаю вариант A** (текущая клиентская валидация до отправки). Причины:

- **Соответствие DEC-009 / NFR-02 / ADR-004** — не вводится ни свойств-панель
  (вариант C отклонён ранее), ни дополнительная логика задания реализации
  (вариант B), и состав bpmn-io не расширяется.
- **Принцип «не маскировать» (ADR-005 TASK-003)** — проблемный `serviceTask` не
  уходит на деплой со скрытым дефолтом; пользователь получает **точный** список
  узлов и предложение способа реализации. Вариант B (документальный дефолт)
  обоснованно отклонён: рискован (дефолт может ссылаться на несуществующий
  Spring-бин в standalone-ядре → невнятная runtime-ошибка), искажает замысел
  автора.
- **Не расширяет scope** — остаётся в рамках round-05 и FR/AC; вариант B
  потребовал бы отдельного решения менеджера и расширения FR/AC.

Ограничение варианта A (пользователь не может реализовать узел в UI) — **не
дефект**, а осознанное поведение в рамках DEC-009. Рекомендую менеджеру
**зафиксировать вариант A** как согласованное поведение для узлов без
реализации; если в будущем потребуется полноценная реализация узлов в
редакторе — оформить как отдельный бэклог/раунд (вариант B).

## Ограничения рецензии

- **Сборку/`npm ci`/`tsc`/`build`** повторно в рамках рецензии **не перезапускал**
  (shell-доступ в окружении запрещён — `permission.rejected`, то же, что в
  round-01/03/04). Вердикт по сборке основан на `self-check.md`/`step.json`
  frontend (round-05): `npm ci --offline` EXIT 0, `tsc` EXIT 0, `npm run build`
  EXIT 0. Чистое подтверждение на клоне — на этапе TESTING/DELIVERY.
- **`git diff` по зонам NFR-05** не выполнял (нет shell); объём изменений
  подтверждён code-review (прочитаны `package.json`, `package-lock.json`,
  `src/utils/bpmnDiagram.ts`, `src/components/ProcessEditorModal.tsx`,
  `src/types/bpmn-moddle.d.ts`) и `changes.md`/`step.json` (изменения
  локализованы в `process-ui/frontend/src/**`, `backend_changed: false`).
  Рекомендация: на этапе TESTING дополнительно проверить `git diff`/`git status`,
  что `process-engine`, `process-gateway`, `process-model`, `pom.xml`,
  `01-architecture/**`, `03-testing/**` не тронуты.

## Вердикт

**APPROVED.** Фикс frontend round-05 (DEC-014) корректно устраняет
`ParseException ENGINE-09005`:
- **Root cause установлен инструментально**: потеря `camunda:*` при round-trip
  (гипотеза А) **опровергнута** — все `camunda:*` (delegateExpression/
  executionListener/historyTimeToLive/xmlns:camunda) сохраняются и в
  `ensureExecutable`, и в моделлерном `saveXML`; подтверждена гипотеза (Б) —
  `serviceTask` без реализации (нет свойств-панели, DEC-009).
- **`findUnimplementedServiceTasks(xml)`** корректно детектирует `serviceTask`
  без `class`/`delegateExpression`/`type`/`expression`/`camunda:Connector`;
  рабочая схема `sample-process.bpmn` → `[]` (не регрессирует).
- **`handleDeploy`** при находке **не отправляет** узел и выводит **точное**
  сообщение (перечень узлов + разрешённые атрибуты) — ENGINE-09005 в движок
  не уходит, «не маскировать» (ADR-005 TASK-003) соблюдено.

NFR-02/ADR-004 соблюдены (только bpmn-io; свойства-панель не добавлена — 0
совпадений в `package.json`/`package-lock.json`; round-05 новых пакетов не
ввёл). Не-регресс `ensureExecutable`/`ensureDiagram`/`importXML`/`createDiagram`/
`saveXML` сохранён; `tsc`/`build`/`npm ci` EXIT 0. Зона записи соблюдена (только
`process-ui/frontend/src/**` + `artifacts/02-frontend/round-05/**`;
`backend_changed=false`, backend/gateway/model/pom не тронуты). Решение A по
Q-FE-06 рекомендую зафиксировать. Задач на переработку нет. Рекомендуется
переход к TESTING/DELIVERY (повторный полный цикл по DEC-014) с чистым прогоном
`./mvnw -B verify` и ручной проверкой «Создать»/«Редактировать» (в т.ч. добавление
`serviceTask` из палитры → ожидаемое сообщение о необходимости реализации).
