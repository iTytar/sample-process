# Test Plan: TASK-009, 03-testing, round-03 (повторное интеграционное тестирование после DELIVERY_REWORK round-2 — frontend round-04, DEC-013)

- Роль: tester
- Шаг: TESTING, round-03
- Причина раунда: **DELIVERY_REWORK round-2 (DEC-013)** — исправление `ensureDiagram`/`ensureExecutable`, добавлен прямой dep `bpmn-moddle@8.1.0` в `process-ui/frontend`. Backend не изменялся (`backend_changed: false`).
- Дата: 2026-12-06
- Входы: `00-intake/requirements.md` (AC-01..08, NFR-01/02/05), `00-intake/decisions.md` (DEC-009/011/012/013), `01-architecture/design.md` §11, `01-architecture/review.md` (round-04 APPROVED), `02-frontend/round-04/{diagnostics.md, changes.md, self-check.md, step.json}`, существующие `*IT` `process-engine`.

## Матрица покрытия `AC-...` → тест → тип → что проверяем

| Критерий | Тест / проверка | Тип | Что проверяем |
|---|---|---|---|
| AC-06 | `./mvnw -B verify` из корня, сборка `process-ui` (внутри `npm ci`→`build`) | integration (build) | Полная сквозная сборка BUILD SUCCESS (включая фронтенд-сборку bpmn-io); существующие `*IT` не регрессируют |
| NFR-01 | `./mvnw -B verify` | integration (build) | BUILD SUCCESS; суммарные unit+IT по модулям |
| AC-08 / NFR-02 | grep `package-lock.json` | static | Свойства-панель / `camunda-bpmn-js` отсутствуют (`@bpmn-io/properties-panel`, `properties-panel`, `camunda-bpmn-js` = 0); новый `bpmn-moddle@8.1.0` — bpmn-io, в рамках разрешённого набора |
| NFR-05 | `git diff --name-only` / `git status --short` | static | `process-gateway`, `pom.xml` не изменены; правки локализованы в `process-ui/frontend/**` (+ `artifacts/TASK-009/**`, `.gitignore`); `process-engine`/`process-model` в рабочем дереве — только накопленные изменения TASK-008 (DEC-008) и backend-раундов TASK-009, **не** round-04 |
| AC-03 (дефект A) | Инструментально (node + bpmn-moddle/bpmn-js в `/tmp/opencode`, вне репо) | integration (js) | `ensureDiagram(sample-process.bpmn)` → добавляет DI (1 diagram/1 plane/4 shapes/3 edges), сохраняет `camunda:`-атрибуты, `sequenceFlow`, id процесса; повторный parse/round-trip корректен |
| AC-03 (дефект A) | Инструментально (идепотентность) | integration (js) | `ensureDiagram` на XML, где DI **уже есть** → возвращает исходник **без изменений** (существующие схемы/коллаборации не ломаются) |
| AC-01/AC-02 (дефект B) | Инструментально | integration (js) | `ensureExecutable(bpmnXml)` на `isExecutable="false"` → `"true"`; на уже `"true"` — без изменений; `camunda:`-атрибуты сохраняются; round-trip/reparse корректен |
| AC-05 | code review `ProcessEditorModal.tsx` | static (code review) | `ensureDiagram`/`ensureExecutable` в `try/catch` → сообщение в панели; панель не закрывается; прежняя обработка ошибок сохранена |
| AC-04 | существующие `*IT` `process-engine` | integration | Не-регресс каскадного удаления (не затронут этим фиксом) |
| AC-07 | существующие `*IT` + инспекция маршрута gateway | integration/static | Не-регресс эндпоинтов через gateway; маршрут прежний (backend не изменялся) |
| AC-01/02/03 (UI-часть) | сборка `process-ui` + инструментальная проверка utils | integration (js) | Фронтенд-сборка зелёная; utils (`ensureDiagram`/`ensureExecutable`) корректны — но прямой браузерный клик не выполняется (ограничение метода, см. test-report) |

## Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 |
| Maven | `./mvnw` (из корня) |
| Node | v18.20.8 (инструментальная проверка utils) |
| Frontend deps | `bpmn-js 13.2.2`, `bpmn-moddle 8.1.0`, `camunda-bpmn-moddle 7.0.1`, `react`, `react-dom` |
| БД IT | in-memory H2 `test` + `@EmbeddedKafka` |
| Клиент IT | JDK `HttpClient` + `@LocalServerPort` |
| Failsafe/Surefire | в корневом `pom.xml` (`*IT.java` → failsafe, `*Test.java` → surefire) — наличие подтверждено (готово, `pom.xml` не правлю) |
| Запуск | `./mvnw -B verify` из корня |

## Команды

1. `./mvnw -B verify` (полная сквозная сборка).
2. `grep -E '(@bpmn-io/properties-panel|properties-panel|camunda-bpmn-js)' process-ui/frontend/package-lock.json` → `0`.
3. grep `"bpmn-moddle": "8.1.0"` в `package.json` + `package-lock.json`.
4. `git diff --name-only` / `git status --short` (зоны NFR-05).
5. Инструментальный тест utils (node + esbuild-бандл `bpmnDiagram.ts` → bpmn-moddle): `ensureExecutable(false→true, true, camunda-сохранение, reparse)`, `ensureDiagram(sample → DI 4/3, camunda/sequenceFlow/id, репarse)`, `ensureDiagram(existing DI → без изменений)`.
