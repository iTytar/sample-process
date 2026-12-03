# История TASK-007

## 2026-12-03T11:20:00Z — INTAKE
- Роль: manager. Статус: DONE, вердикт: READY_FOR_ARCHITECTURE.
- Файлы: 00-intake/requirements.md, questions.md, decisions.md, step.json.
- Вопросы: Q-MGR-01 → DEC-001 (список загруженных в Camunda процессов), Q-MGR-02 → DEC-002 (деплой BPMN по файлу), Q-MGR-03 → DEC-003 (спец. маршрут gateway /api/v1/processes/** → engine), Q-MGR-04 → DEC-004 (меню слева + модал).
- Комментарий: затрагивает backend process-engine (Camunda: список определений + деплой по файлу) и process-gateway (маршрут к движку), UI (боковое меню, список процессов, модал загрузки). AC-01..07 измеримы; контракт существующего запуска процесса не ломается.

## 2026-12-03T11:35:00Z — 01-architecture
- Роль: architect. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT.
- Файлы: design.md, adr/ADR-001..005, tasks.md, questions-to-manager.md, step.json.
- Решения: список определений (ADR-001), деплой BPMN по файлу + идемпотентность (ADR-002), маршрут gateway к движку (ADR-003), нативное меню/модал (ADR-004), переиспользование ApiError (ADR-005).
- Вопрос: Q-ARCH-01 → DEC-005 (идемпотентный успех при повторной загрузке идентичного BPMN).

## 2026-12-03T11:40:00Z — ARCHITECTURE_APPROVAL
- Роль: manager. Статус: DONE, вердикт: APPROVED_BY_USER.
- Файлы: 01-architecture/approval.md; DEC-006 в 00-intake/decisions.md.
- Пользователь согласовал дизайн (итерация 1/3) без замечаний → переход к DEVELOPMENT.

## 2026-12-03T12:10:00Z — 02-development (backend, round-01)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- Файлы: dto/ProcessDefinition (new), exception/InvalidBpmnException (new), service/ProcessController/ProcessService/GlobalExceptionHandler, unit-тесты; process-gateway application.yml (маршрут /api/v1/processes/** → 8082, order -1).
- Команды: ./mvnw -B verify — BUILD SUCCESS (engine unit 41, IT 4; gateway; model; ui); существующий POST .../start контракт цел.
- Вопросы: Q-DEV-01 → DEC-007 (вариант B: файл-не-XML → 400 по SAXParseException), Q-DEV-02 → DEC-008 (обход deploymentTime через Deployment-query).
- Кружение: по DEC-007 направлена доработка (вариант B) — в работе.

## 2026-12-03T12:25:00Z — FRONTEND_DEVELOPMENT (round-01)
- Роль: frontend. Статус: DONE, вердикт: READY_FOR_REVIEW.
- Файлы (новые): types/process.ts, api/processesApi.ts, components/{Sidebar,ProcessListView,ProcessCreateModal}.tsx; изменёны App.tsx, styles.css.
- Команды: npm ci OK, npx tsc --noEmit OK, npm run build OK (40 модулей).
- Раздел «Задачи» (TASK-006) без изменений логики (FR-02); без новых зависимостей (NFR-02); контракт задач/backend не изменён.

## 2026-12-03T12:30:00Z — 02-development backend (круг Q-DEV-01)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- Применён DEC-007 (вариант B): `ProcessEngineException` с причиной `SAXParseException` (файл-не-XML) → `InvalidBpmnException` 400; `ParseException` → 400 сохранён; прочие сбои движка → 500 (без маскировки). Добавлен unit-тест. Q-DEV-01/Q-DEV-02 закрыты.
- Команды: ./mvnw -B verify — BUILD SUCCESS (engine unit 42 + IT 4; gateway, model, ui); POST .../start контракт цел.

## 2026-12-03T12:55:00Z — ARCHITECTURE_REVIEW (round-01)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md.
- Violations: нет. Неблокирующие замечания: N+1 к Deployment в listProcesses (низкий), fallback Instant.EPOCH, валидация name в сервисе вместо @Size. Решения DEC-007/008 подтверждены.
- Вопросы: нет (Q-DEV-01/02 закрыты).

## 2026-12-03T13:00:00Z — 03-testing (round-01)
- Роль: tester. Статус: DONE, вердикт: **FAIL** (открыт blocker DEF-001).
- Файлы: 03-testing/round-01/{test-plan,test-report,defects,questions-to-manager,step}; новый ProcessesApiIT (8 сценариев), ресурсы it/test-process.bpmn, it/invalid-model.bpmn.
- Команды: ./mvnw -B verify — BUILD SUCCESS (5 модулей; AC-06); live-сценарий AC-07 — FAIL.
- DEF-001 (blocker, AC-07): маршрут process-engine через gateway не активируется — (1) неверный префикс `spring.cloud.gateway.routes` в application.yml (актуальный — `spring.cloud.gateway.server.webflux.routes`, DEC-010); (2) в боевом `gateway-routes.yml` нет маршрута `process-engine-processes`. Live: GET/POST /api/v1/processes через gateway → 404, движок напрямую → 200/201; с исправлением → 200/201.
- OBS-001 (minor): шумовой стектрейс Kafka в тесте (не падение).
- Вопрос: Q-TEST-01 → DEC-009 (вариант A: исправить префикс application.yml + добавить маршрут в gateway-routes.yml).
- Покрытие AC: 3/7 подтверждено (AC-01, AC-03, AC-06); AC-02/04/05 — IT (перепроверка после fix); AC-07 — FAIL.
- Комментарий: цикл FAIL → DEVELOPMENT (round-02, DEF-001).

## 2026-12-03T13:20:00Z — 02-development (round-02, DEF-001 часть 1)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- Файл: process-gateway/src/main/resources/application.yml — префикс `spring.cloud.gateway.routes` → `spring.cloud.gateway.server.webflux.routes` (DEC-010); оба маршрута сохранены в нужном порядке (process-engine-processes order -1 → 8082 до process-model-api → 8081).
- Команда: ./mvnw -B -pl process-gateway verify — BUILD SUCCESS (2 теста).

## 2026-12-03T13:20:00Z — DEV_OPS (round-02, DEF-001 часть 2)
- Роль: devops. Статус: DONE, verdict: READY.
- Файл: gateway-routes.yml — добавлен маршрут process-engine-processes (order -1, /api/v1/processes/** → http://process-engine:8082) перед process-model-api (→ 8081). YAML валиден. Контракт маршрутов боевого compose-стенда закрыт.

## 2026-12-03T13:50:00Z — 03-testing (round-02)
- Роль: tester. Статус: DONE, вердикт: **PASS (7/7 AC)**.
- Файлы: 03-testing/round-02/{test-plan,test-report,defects,questions-to-manager,step}.
- Команды: ./mvnw -B verify — BUILD SUCCESS (engine IT 12, model 34, gateway 2); live-подъём engine(8082)+gateway(8080) из jar.
- DEF-001 (blocker) — **verified/закрыт**: AC-07 PASS (GET 200/POST 201 через gateway, специфичный маршрут выигрывает, CORS нет); AC-02/04/05 подтверждены; AC-01/03/06 без регресса. OBS-001 (minor) — информационное.
- Вопросы: нет (Q-TEST-01 закрыт DEC-009). Окружение очищено (процессы остановлены, data/ и временные файлы удалены).

## 2026-12-03T14:05:00Z — DELIVERY (round-02)
- Роль: manager. Статус: DONE, вердикт: ACCEPTED_BY_USER.
- Файлы: 04-delivery/round-02/delivery-report.md, step.json.
- Пользователь принял задачу без замечаний (итерация 1/1). DEC-010.
- Ограничения: список без пагинации (ADR-001); инстансы вне scope; UI-сценарии контрактно+сборка.

## 2026-12-03T14:10:00Z — ACCEPTANCE — DONE
- Роль: manager. Статус: DONE, вердикт: ACCEPTED.
- Файлы: 05-acceptance/checklist.md, decision.md, step.json.
- Чек-лист закрыт (7/7 AC, review APPROVED, тест PASS, DEF-001 закрыт, сборка зелёная, APPROVED_BY_USER, ACCEPTED_BY_USER; окружение очищено).
- Задача завершена: ACCEPTANCE → DONE.
