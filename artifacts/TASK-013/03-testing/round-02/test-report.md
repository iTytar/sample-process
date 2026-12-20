# Test Report: TASK-013, TESTING round-02 (DELIVERY_REWORK: DEC-009 + DEC-010)

- Роль: tester
- Дата: 2026-12-20
- **Вердикт: PASS** (записан менеджером по финальному отчёту тестировщика)

## 1. Окружение

- Java 25.0.3, Maven 3.9.16 (wrapper); Docker 25.0.5, Compose 2.20.2.
- Стенд `process-stack` — остановлен до раунда; поднят `docker compose up -d` (4 сервиса healthy) для ручного сценария, по окончании — `docker compose down`.
- Docker-образы `process-model` (DEC-009) и `process-engine` (DEC-010) — сборки разработчика round-02 (Jib); **пересборка не понадобилась** — свежесть подтверждена sha256 (`TaskEventService.class` / `StepNormalizationService.class` в образе == свежая сборка).

## 2. Команды

| Команда | Результат |
|---|---|
| `./mvnw -B verify` (все модули) | **BUILD SUCCESS**, 02:49 min |
| `npx tsc --noEmit` (process-ui/frontend) | 0 ошибок |
| `git diff 7722f2f --stat -- process-gateway process-ui pom.xml process-model/pom.xml process-engine/pom.xml` | **пусто** |
| `git show --stat 7722f2f` | 10 файлов (5 код + 5 артефакты) — сверено |

## 3. Покрытие AC / решений

| Критерий | Статус | Подтверждение |
|---|---|---|
| AC-01..AC-06 (round-01) | ✅ нерегрессия | IT round-01 без изменений, зелёные |
| DEC-009 (guard): ретрансляции после завершения → no-op | ✅ | `TaskEventConsumerIT` 18/18 (16 round-01 + 2 новых) |
| DEC-010 (listener-гарантия) | ✅ | `ProcessCompletionListenerGuaranteeIT` 5/5 (новый) |
| Нерегрессия IT process-engine (TASK-012) | ✅ | 141 unit + 61 IT; 15 IT-классов TASK-012 без изменений, зелёные |
| AC-05 (сборки) | ✅ | verify — BUILD SUCCESS (см. §4) |
| Ручной сценарий (ключевой — дефект DEC-009) | ✅ пройден | §5 |

## 4. Итоги по модулям (`./mvnw -B verify`)

- process-gateway: 1 unit + 2 IT;
- process-model: **147 unit + 91 IT** (89 round-01 + 2 DEC-009);
- process-engine: **141 unit + 61 IT** (56 TASK-012 + 5 DEC-010);
- process-ui: `npm ci` + vite build OK.

## 5. Ручной сценарий на стенде — ПРОЙДЕН (3 части)

**(а) Ключевой** — процесс «как в UI» (REST multipart `uiNoListenerProc`: 2 × userTask, **0 listener'ов в XML**, проверено grep до деплоя):
- движок при деплое гарантировал listener (хранимая модель — `executionListener delegateExpression="${processCompletionListener}" event="end"`, 201, v1, depId 2901);
- задача → {initial, «СОЗДАНА»} (не кликабельна) → start с taskId → 202, pi=2904 → t=2 s {uiStep1, «UI Шаг 1»} (кликабельно) → **клик** (POST /tasks/{id}/complete-step, без тела — ровно UI-вызов) → **200** → {uiStep2, «UI Шаг 2»} → **клик** → 200 → t=1 s финал **{completed, «ЗАВЕРШЕНО»}** — именно то, что было дефектом (до фикса — «НЕ ОПРЕДЕЛЕНО»);
- логи движка: STARTED/COMPLETED обоих шагов + **PROCESS_COMPLETED от ProcessCompletionListener** (раньше для таких определений не публиковался никогда).

**(б) Негатив** — повторный клик после «ЗАВЕРШЕНО» → **409** «Активный (ожидающий) шаг не найден: задача {id}» (UI — баннер ошибки); состояние **не изменилось** (seq=6).

**(в) Нерегрессия round-01** — история: 6 записей, все state {id,name}, append-only: `initial|СОЗДАНА` → `uiStep1|UI Шаг 1` → `undefined|НЕ ОПРЕДЕЛЕНО` → `uiStep2|UI Шаг 2` → `undefined|НЕ ОПРЕДЕЛЕНО` → `completed|ЗАВЕРШЕНО`; системные id — span (не кликабельны), шаги — кнопки.

## 6. Дефекты

**Нет** (0 blocker/major/minor).

## 7. Запущено/остановлено

- Docker-стенд: поднят для ручного сценария → **`docker compose down` выполнен** (Container process-kafka Removed + Network process-stack_process-net Removed); стенд был остановлен до раунда.
- Финальная проверка «0 process-контейнеров» и удаление temp (`/tmp/opencode/task013-r2/`, `/tmp/opencode/task-013-verify-r2.log`) — **выполнена ролью devops** (shell тестировщика упал на permission denied в финале): подтверждение — devops-отчёт (0 контейнеров, temp удалён).
- Embedded Kafka/Tomcat IT — остановлены JUnit-фреймом; maven-процессы завершены.
- Образы Jib — в daemon (артефакты сборки, не ресурс раунда).
