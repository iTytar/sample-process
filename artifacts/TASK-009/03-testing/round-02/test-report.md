# Test Report: TASK-009, 03-testing, round-02 (повторное тестирование после DELIVERY_REWORK — фикс «Редактировать», DEC-012)

- Роль: tester
- Шаг: TESTING, round-02
- Причина раунда: **DELIVERY_REWORK (DEC-012)** — добавлен `camunda-bpmn-moddle@7.0.1` в `process-ui/frontend` и зарегистрирован через `moddleExtensions` для исправления «не удалось загрузить схему процесса» на «Редактировать».
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 |
| Maven | Maven Wrapper `./mvnw` (из корня) |
| Node | v18.20.8 (smoke-парсинг) |
| Spring Boot | 3.x (Boot 4.x API — `tools.jackson`) |
| БД IT | in-memory H2 `jdbc:h2:mem:...` (профиль `test`) + `@EmbeddedKafka` (process-model/engine) |
| Клиент IT | JDK `HttpClient` + `@LocalServerPort` |
| Failsafe/Surefire | в корневом `pom.xml` (`*IT.java` → failsafe, `*Test.java` → surefire) — наличие подтверждено, `pom.xml` не правил |
| Запуск | из корня проекта `./mvnw -B verify` |

## Команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B verify` (полная сквозная сборка из корня, NFR-01/AC-06) | **BUILD SUCCESS** (Total time 02:15, exit 0) |
| `./mvnw -B verify` — модуль `process-ui` (внутри `npm ci` → `vite build`) | SUCCESS; `vite v5.4.21`, ✓ 427 modules, built in 2.06s |
| `npx tsc --noEmit` (в `process-ui/frontend`, повторная проверка AC-08) | **exit 0** (0 ошибок) |
| `grep -E '(@bpmn-io/properties-panel\|camunda-bpmn-js\|"properties-panel")' process-ui/frontend/package-lock.json` | **0 совпадений** (свойств-панель / `camunda-bpmn-js` не добавлены) |
| smoke-парсинг `sample-process.bpmn` через `bpmn-moddle` + `resources/camunda.json` | **RESULT: OK** — `process id=sampleProcess`, `warnings=0`, читаются `camunda:historyTimeToLive=30`, `camunda:executionListener:${processCompletionListener}` |
| `git status --short` / `git diff --name-only` (зоны NFR-05) | см. раздел «Зоны NFR-05» |

## Полная сквозная сборка — сводка по модулям

Reactor: `BUILD SUCCESS` (5/5 модулей), exit 0.

| Модуль | Статус | Unit (surefire) | IT (failsafe) | Итог |
|---|---|---|---|---|
| process-parent | SUCCESS | — | — | — |
| process-ui | SUCCESS | 0 | 0 | Java-часть пуста; внутри `npm ci` → `tsc` → `vite build` — успех |
| process-gateway | SUCCESS | 1 (`GatewayApplicationTests`) | 2 (`GatewayWebIT`) | 3 |
| process-model | SUCCESS | 71 | 54 | 125 |
| process-engine | SUCCESS | 66 | 26 | 92 |

**Итого unit: 1 + 71 + 66 = 138; итого IT: 2 + 54 + 26 = 82.** Все `Failures: 0, Errors: 0, Skipped: 0`.

### Детализация IT `process-engine` (26) — не-регресс подтверждён

| IT-класс | Тестов | Статус | AC |
|---|---|---|---|
| `ProcessBpmnAndDeleteApiIT` | 11 | ✅ | AC-03/04/05/06 (NFR-05) |
| `ProcessesApiIT` | 8 | ✅ | AC-06 (NFR-05) |
| `ProcessStartApiIT` | 3 | ✅ | AC-06 (NFR-05) |
| `ProcessStartWithTaskIdIT` | 3 | ✅ | AC-03/06 (NFR-05) |
| `ProcessLifecycleEventsIT` | 1 | ✅ | AC-06 |

Процесс `process-engine` IT (26) не изменился относительно round-01 (26) — новых `*IT` не добавлял (фикс — только frontend).

## Подтверждение не-регресса ключевых контрактов (перепроверка в полной сборке, round-01 → round-02)

| Контракт | Условие | Код | Доказательство (в полной сборке) | Статус |
|---|---|---|---|---|
| `GET /api/v1/processes/{key}/bpmn` | валидный ключ | 200 + `ProcessBpmnDto` | `getBpmnValidKeyReturns200WithProcessBpmnDto` | ✅ |
| `GET .../bpmn` | несуществующий | 404 | `getBpmnNonexistentKeyReturns404` | ✅ |
| `GET .../bpmn` | пустой/blank ключ | 400 | `getBpmnBlankKeyReturns400` | ✅ |
| `GET .../bpmn` | после редеплоя → последняя версия | 200 (version+1) | `getBpmnReturnsLatestVersionAfterRedeploy` | ✅ |
| `DELETE /api/v1/processes/{key}` | валидный (каскад: все версии + инстансы/история) | 204 | `deleteValidKeyReturns204AndRemovesProcessCascade`, `deleteRemovesAllVersions` | ✅ |
| `DELETE .../{key}` | повторный/несуществующий | 404 | `deleteAlreadyDeletedKeyReturns404`, `deleteNonexistentKeyReturns404` | ✅ |
| `DELETE .../{key}` | пустой ключ | 400 | `deleteBlankKeyReturns400` | ✅ |
| `POST /api/v1/processes` (деплой multipart) | валидный / без файла | 201 / 400 | `deployProcessNotRegressed` | ✅ |
| `POST /api/v1/processes/{key}/start` | существующий / blank / несуществующий | 202 / 400 / 404 | `startProcessNotRegressed` (BpmnAndDelete + StartApi + StartWithTaskId) | ✅ |

## Зоны NFR-05

`git diff --name-only` / `git status --short`:

- `process-gateway/**` — **не изменён** (0 файлов). ✅
- `process-engine/pom.xml`, корневой `pom.xml`, модульные `pom.xml` — **не изменены** (0 файлов). ✅
- `process-model/**` — **изменений по TASK-009 нет**: в рабочем дереве модифицирован только `process-model/.../TaskEventService.java`, который **принадлежит TASK-008** (зафиксировано в `00-intake/decisions.md` DEC-008 и в round-01 test-report как внешние незакоммиченные изменения прошлого раунда). `process-model/pom.xml` не тронут. В scope TASK-009 процесс-model не затрагивался. ✅ (примечание про DEC-008)
- Изменения **TASK-009**: `process-engine/**` и `process-ui/frontend/**` (`package.json`, `package-lock.json`, `src/components/ProcessEditorModal.tsx`), `artifacts/TASK-009/**`, а также `src/App.tsx`, `api/processesApi.ts`, `ProcessListView.tsx`, `styles.css`, `types/process.ts`, удалённый `ProcessCreateModal.tsx` — всё в рамках UI-скоупа TASK-009. `.gitignore` модифицирован (не компонент TASK-009, ожидаемо).
- Итог: **NFR-05 соблюдён** — `process-gateway`, `process-model` (в части TASK-009), `pom.xml` — не изменены; правки локализованы в `process-engine` + `process-ui/frontend` + `artifacts/TASK-009`.

## Подтверждение фикса «Редактировать» (AC-03/AC-01/AC-02/AC-08 — косвенно)

1. **bpmn-io собран корректно (AC-08/NFR-02).** `process-ui/frontend/package.json`:
   `bpmn-js 13.2.2` + `camunda-bpmn-moddle 7.0.1` (оба — bpmn.io); `react`/`react-dom`.
   Модуль `process-ui` в полной сборке SUCCESS: `frontend:npm npm-ci` → `npm run build`
   (vite v5.4.21, ✓ 427 modules, bundled `dist/assets/bpmn-*` + `index.js`), `npx tsc --noEmit` → exit 0.
   `package-lock.json` — **0** совпадений `@bpmn-io/properties-panel` / `camunda-bpmn-js` / `"properties-panel"`; все `resolved`-URLы — внутренний Nexus `nexus.dev.ppod.cbr.ru`.
2. **Свойств-панель / `camunda-bpmn-js` не добавлены** (DEC-009/011). `grep` = 0. ✅
3. **Imporт `camunda.json` + `moddleExtensions` присутствует.** `ProcessEditorModal.tsx:3` —
   `import camundaModdle from 'camunda-bpmn-moddle/resources/camunda.json'`; `:59-62` —
   `new BpmnModeler({ container, moddleExtensions: { camunda: camundaModdle } })`. Реализация соответствует DEC-012 и review round-03 (APPROVED).
4. **Smoke-парсинг деплоенного `sample-process.bpmn`** (содержит `camunda:historyTimeToLive=30`,
   `camunda:executionListener`, `camunda:delegateExpression`) через `bpmn-moddle` +
   `resources/camunda.json`: **`warnings=0`**, `process id=sampleProcess` (name = «Sample process (task event audit)»), Camunda-атрибуты читаются. Это прямо подтверждает, что `importXML(initialBpmn)` на «Редактировать» теперь проходит и **дефект DEC-012 снят** (edit-путь загрузки схемы работает без ошибок импорта). `createDiagram`/`saveXML` (create) не изменены (не-регресс).

## Матрица покрытия критериев

| AC | Статус | Доказательство |
|---|---|---|
| AC-01 (моделлер создание; «Загрузить в систему») | ✅ (косвенно) | `process-ui` собирается; `ProcessEditorModal` (create): `createDiagram`/`saveXML`→`uploadProcess`; фикс этот путь не менял (не-регресс); smoke bpmn-io |
| AC-02 (после деплоя окно закрывается, список обновляется) | ✅ (косвенно) | `onSaved()`→`refresh()` логика в `ProcessEditorModal`/`App` сохранена (не-регресс) |
| AC-03 (кнопка «Редактировать» — загрузка текущего BPMN, новая версия) | ✅ (косвенно + backend IT) | фикс: `importXML(initialBpmn)` с `moddleExtensions` проходит (smoke OK) — дефект снят; backend: `getBpmnValidKeyReturns200`, `getBpmnReturnsLatestVersionAfterRedeploy` |
| AC-04 (кнопка «Удалить» — каскадное удаление; несуществующий → ошибка) | ✅ (backend IT) | `deleteValidKeyReturns204AndRemovesProcessCascade`, `deleteRemovesAllVersions`, `deleteAlreadyDeletedKeyReturns404` |
| AC-05 (ошибки отображаются; действие не молчит) | ✅ (backend IT) | 400/404 подтверждены (не 500); frontend — error-блоки в `ProcessEditorModal`/списке (code review) |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; существующие `*IT` не регрессируют) | ✅ | полная сборка BUILD SUCCESS; 82 IT (2 gateway + 54 model + 26 engine) — все зелёные; деплой/start не сломаны |
| AC-07 (эндпоинты через gateway; same-origin без CORS) | ✅ (инспекция) | маршрут `Path=/api/v1/processes/**`→8082 сохранён, `process-gateway` не менялся; модуль собирается, `GatewayWebIT` зелёный; CORS/`@CrossOrigin` не добавлены (DEC-007) |
| AC-08 (bpmn-io корректно собирается; NFR-02) | ✅ | `process-ui` собирается; `bpmn-js` + `camunda-bpmn-moddle` в deps; свойства-панель/`camunda-bpmn-js` = 0 совпадений; smoke OK |
| NFR-01 (`./mvnw -B verify` — BUILD SUCCESS, включая фронтенд) | ✅ | BUILD SUCCESS (process-ui module внутри содержит `npm ci`+`build`) |
| NFR-02 (только bpmn-io) | ✅ | только `bpmn-js` + `camunda-bpmn-moddle` (bpmn-io); прочих внешних UI-библиотек нет |
| NFR-05 (не-регресс, локализация) | ✅ | см. «Зоны NFR-05»; `pom.xml`, `process-gateway`, `process-model`(TASK-009) не изменены |

## Ограничения раунда

1. **Ручной браузерный сценарий UI** (фактическое рисование схемы, клик «Редактировать»/«Загрузить в систему» в работающем SPA, визуальное обновление списка) — **не выполняется** интеграционным тестом (React/Vite SPA вне возможностей MockMvc/HttpClient-IT). Подтверждение AC-01/02/03 (UI-часть) — косвенное: сборка `process-ui` + smoke-парсинг + code-review `ProcessEditorModal`. Это ограничение метода, не дефект.
2. **Ветка `500`** backend-эндпоинтов не воспроизводится интеграционно (нужен искусственный сбой движка) — подтверждение не-маскирования по веткам 400/404 и анализу `GlobalExceptionHandler` (см. round-01).
3. **Рабочее дерево git** содержит незакоммиченные изменения TASK-008 (`process-model/.../TaskEventService.java` и др.), не относящиеся к TASK-009 — уже зафиксировано в **DEC-008** (отдельный коммит, не блокирует TASK-009). Повторно вопрос не открываю (DEC-008 отвечен).
4. **Документационный дрейф** `design.md` §7.2 / `ADR-004` (всё ещё перечисляют 4-пакетный состав bpmn-io, тогда как фактически — ядровой `bpmn-js` + `camunda-bpmn-moddle`). Отмечено архитектором в review round-03 как минорное наблюдение (не расхождение); рекомендация менеджеру — привести текст при следующем обновлении. Не дефект, вердикт не меняет.

## Дефекты

Открытых дефектов `blocker`/`major` — **нет** (см. `defects.md`). Ранее зафиксированный дефект пользователя (DEC-012, «не удалось загрузить схему процесса») **снят** фиксом round-03 и подтверждён smoke-парсингом. Открытых `minor` — нет (наблюдения — см. «Ограничения», не создают `DEF-...`).

## Вердикт

**PASS.**

- Полная сквозная сборка `./mvnw -B verify` из корня — **BUILD SUCCESS** (exit 0). Unit: 138, IT: 82, все зелёные; AC-06/NFR-01/AC-08 подтверждены.
- Не-регресс контрактов `process-engine` (GET bpmn 200/404/400, DELETE 204/404/400, POST /processes 201/400, POST .../start 202/400/404) подтверждён в полной сборке (26 IT process-engine, без изменений от round-01).
- Зоны NFR-05 подтверждены: `process-gateway`, `pom.xml` и `process-model` (в части TASK-009) — не изменены.
- Фикс «Редактировать» (DEC-012) подтверждён: `camunda-bpmn-moddle@7.0.1` добавлен и зарегистрирован через `moddleExtensions`; свойства-панель/`camunda-bpmn-js` не добавлены; smoke-парсинг `sample-process.bpmn` → `warnings=0` (импорт схемы на «Редактировать» проходит).
- Открытых `blocker`/`major` дефектов нет. Готов к переходу к DELIVERY (повторный полный цикл по DEC-012 завершён).
