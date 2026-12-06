# History: TASK-009

## 00-intake (round 1)

- `requirement.md` / `questions.md` / `decisions.md` подготовлены.
- Прочитаны существующие артефакты TASK-007 (требования, дизайн, решения), код `process-ui/frontend` (App, ProcessListView, ProcessCreateModal, processesApi, types/process) и `process-engine`/gateway-конфигурация.
- Пользователю заданы 4 вопроса (Q-MGR-01..04) одним пакетом. Ответы приняты: встроенный bpmn-js моделлер; окно создания = моделлер + загрузка в систему; редактирование = загрузка текущей схемы + деплой новой версией; удаление = каскадное удаление деплоя.
- Зафиксированы DEC-001..004.
- Вердикт: READY_FOR_ARCHITECTURE. Переход к шагу ARCHITECTURE.
- **Git**: авто-коммиты включены (`auto_commit: true`), но инструмент `shell` заблокирован в данном окружении (permission denied) — выполнить `git commit` невозможно. Зафиксировано в history.md; коммит артефактов — по возможности после восстановления доступа к git.

## 01-architecture (round 1)

- Архитектор подготовил `design.md` (ревизия 1), ADR-001..005, `tasks.md` (T-01..T-08), `questions-to-manager.md` (Q-ARCH-01), `step.json` (READY_FOR_DEVELOPMENT).
- Q-ARCH-01 (семантика удаления: по ключу vs по deploymentId) — ответ в DEC-004 (все версии): принят вариант A (DELETE по ключу, все деплои каскадом). Зафиксирован DEC-005.
- ARCHITECTURE_APPROVAL: сводка предоставлена; пользователь запросил разъяснение шага «фронт конвертирует BPMN-XML → File» — разъяснено (saveXML → new File → существующий POST /processes). Пользователь согласовал. `approval.md` = APPROVED_BY_USER, DEC-006. Итерация 1/3.
- Вердикт: APPROVED_BY_USER. Переход к DEVELOPMENT.

## 02-development (round-01)

- Разработчик (backend process-engine): DTO `ProcessBpmnDto`; `getProcessBpmn`/`deleteProcess` в `ProcessService`; эндпоинты `GET /{key}/bpmn` (200) и `DELETE /{key}` (204); unit-тесты `ProcessServiceTest` (+8), `ProcessControllerTest` (+6); `GlobalExceptionHandler` правок не потребовал.
- Сборка `./mvnw -B -pl process-engine test` и `verify` → BUILD SUCCESS (66 unit; verify 66+15 *IT). Фактический метод получения BPMN — `getProcessModel(processDefinitionId)` (подтверждён `javap`).
- Вердикт: READY_FOR_REVIEW.

## 01-architecture/ARCHITECTURE_REVIEW (round-01)

- Архитектор: `review.md` — вердикт **APPROVED**. Контракты подтверждены; замечаний, требующих REWORK, нет. Безshell — сборка/git-diff подтверждены code-review + self-check, рекомендовано перепроверить на TESTING.

## 03-testing (round-01)

- Тестировщик: IT `ProcessBpmnAndDeleteApiIT` (11 тестов, все зелёные). `./mvnw -B -pl process-engine -am verify` + `./mvnw -B verify` → BUILD SUCCESS (66 unit + 26 *IT). Git-diff по `process-gateway/`, `pom.xml`, `process-engine/pom.xml` — пусто (NFR-05). AC-03/04/05/06/07 — PASS. Дефектов нет.
- Q-TEST-01 (AC-07 инспекция vs gateway-IT) → DEC-007 (принять по инспекции+сборке). Q-TEST-02 (незакоммиченные изменения TASK-008) → DEC-008 (вне скоупа TASK-009).
- Вердикт: PASS. Переход к FRONTEND_DEVELOPMENT.

## DELIVERY_REWORK round-02/03 (дефект «Редактировать»)

- Пользователь на приёмке сообщил дефект: при «Редактировать» — «Не удалось загрузить схему процесса». DELIVERY_REWORK.
- Диагноз (DEC-012): деплоенный `sample-process.bpmn` использует namespace `camunda:` (`camunda:historyTimeToLive`/`executionListener`/`delegateExpression`); ядровой `bpmn-js/lib/Modeler` без Camunda moddle-расширения отклонял `importXML` → ошибка на «Редактировать» (деплой при создании шёл через сервер и не зависел от моделлера).
- Фикс frontend round-03: добавлено `camunda-bpmn-moddle@7.0.1` (bpmn-io, без properties-panel/NFR-02) + регистрация `moddleExtensions: { camunda: camundaModdle }` в `ProcessEditorModal.tsx`. `npm ci`/`build`/`tsc` зелёные; `process-ui verify` BUILD SUCCESS; smoke-парсинг `sample-process.bpmn` — warnings=0.
- Review (architect round-02): APPROVED (DEC-012 снят; только bpmn-io; не-регресс). Минор: документационный дрейф `design.md §7.2/ADR-004`.
- Testing (tester round-02): PASS. `./mvnw -B verify` → BUILD SUCCESS (138 unit + 82 IT, 0 ошибок); зоны NFR-05 чисты; свойства-панель не добавлена; «Редактировать» подтверждено (smoke warnings=0). Дефектов нет.
- Повторная сдача.

## DELIVERY_REWORK round-2 (дефекты после повторного теста: «Редактировать снова не загрузило», «Создать → Определение не найдено для деплоя N»)

- Пользователь на приёмке round-2 сообщил: снова «не может загрузить» на редактировании; и `ProcessEngineException: Определение не найдено для деплоя 1301` при создании.
- Диагностика (frontend round-04, DEC-013): (A) загружаемый BPMN не содержит DI-блока `bpmndi:BPMNDiagram` → `importXML` падает `no diagram to display` (не camunda-расширение; оно сохранялось для round-trip `camunda:`); (B) `createDiagram()` → `isExecutable="false"` → Camunda не регистрирует определение → `findDeployed` бросает «Определение не найдено для деплоя».
- Фикс (frontend round-04): `ensureExecutable` (на деплое `isExecutable="true"` всем bpmn:Process) + `ensureDiagram` (генерация DI/Plane/Shape/Edge перед импортом, если DI отсутствует; идемпотентно); dep `bpmn-moddle@8.1.0` (bpmn-io, NFR-02). Backend не изменялся.
- Review (architect round-04): APPROVED. Testing (tester round-03): PASS — `./mvnw -B verify` BUILD SUCCESS (138 unit + 82 IT, 0 ошибок), 8/8 AC, инструментально 15/15. Зона round-04 — только process-ui/frontend.
- Повторная сдача (после исправления).

## 00-devops / DELIVERY (round-08, финальная приёмка)

- Ответ на вопрос пользователя («выполнялся ли `mvn clean install` перед приёмкой»): **да, выполнен**.
  `./mvnw -B clean install` → **BUILD SUCCESS** (exit 0, Total 04:10), 5/5 модулей, 220 тестов
  (138 unit + 82 IT, 0 ошибок). `install` поставил 4 jar-а в `~/.m2/repository/net/tyt/process/...`;
  Jib пересобрал образы `net.tyt.process/*:0.0.1-SNAPSHOT`.
- Свежие артефакты: `process-engine/-gateway/-model/ui` jar-ы (16:06-16:08); статика `process-ui/target/
  classes/static` (index.html + assets `index-C2TtrUtt.js` 725955 Б и др.); фикс DEC-013
  (`ensureExecutable`/`ensureDiagram`) — маркеры `isExecutable`/`bpmndi:BPMNDiagram`/`BPMNShape`/
  `historyTimeToLive` присутствуют в свежем минифицированном бандле.
- Очистка окружения выполнена: стек TASK-009 не поднимался, `docker compose ps` пуст, порты 808x/9092
  свободны, временные логи `task009-*.log` удалены; `.env`/`node_modules`/`target`/`.data` в `.gitignore`.
  MCP-инфраструктура и root-процессы (8051/8054) — не TASK-009, не тронуты.
- Вердикт: **READY** (build_verdict PASS). Изменений конфигурации проекта не вносилось.


- Devops (пред-сдача): `./mvnw -B verify` → **BUILD FAILURE** на модуле `process-ui`, шаг `npm ci`: `E401 Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"` (внутренний реестр `ppod-npm-trusted`, задан в `~/.npmrc` и в `resolved`-URL `package-lock.json`). Первопричина — та же инфраструктурная проблема доступа к Nexus, что в **DEC-010**; не ошибка Java-кода/тестов/сборки фронта. Java-модули в этом прогоне недостижимы, т.к. `process-gateway` зависит от `process-ui` (jar), и даже `-pl ... -am verify` падает на том же `npm ci`.
- Очистка окружения: стенд `process-stack` снят (`docker compose down`: контейнеры process-engine/model/gateway/kafka удалены, сеть `process-stack_process-net` удалена); task-процессов (`java/npm/vite/node`) нет; `.data/`, `node_modules/`, `dist/`, `target/` — генерируемые, подтверждены в `.gitignore`; посторонняя инфраструктура (`jira-mcp`, `ews-mcp`, `mcp-atlassian`, `qdrant`, root java 8051/8054) не тронута. Конфиги/сборка не менялись.
- Q-DEVOPS-01 (восстановление auth к внутреннему Nexus / вариант с публичным реестром) — зафиксирован в `questions-to-manager.md`. AC-06/NFR-01/AC-08 формально **не подтверждены**.
- Вердикт: **BLOCKED** (build_verdict FAIL).
