# infra-report.md — TASK-010, 00-devops, round-01 (диагностика рантайма)

- Задача: **TASK-010** (имя шага в событии движка node-level) — диагностика «остановки» процесса после «шага 1»
- Шаг: 00-devops, round-01
- Роль: devops
- Дата: 2026-12-06
- **Вердикт: READY** (окружение рабочее, диагноз установлен; см. `step.json`)

## Версии окружения (фактические, проверено `java -version` / `./mvnw -v` / `docker --version`)

| Компонент | Версия | Примечание |
|---|---|---|
| Java | 25.0.3 (LTS) | `java -version` → `java version "25.0.3" 2026-04-21 LTS` |
| Maven (wrapper) | 3.9.16 | `./mvnw -v` → `Apache Maven 3.9.16` |
| Docker | 25.0.5~astra1 | `docker --version` |
| Docker Compose | 2.20.2~astra1 | `docker compose version` |
| Брокер Kafka | apache/kafka:3.9.1 (KRaft single-node) | образ из `docker-compose.yml` |

## Состояние стенда на момент диагностики

- При старте шага стенд **был полностью снят** (предыдущий круг завершил очистку):
  `docker compose ps` — пусто; порты `8080/8081/8082/9092` — свободны.
- Запущен только MCP-стенд (не относится к TASK-010): `jira-mcp`, `ews-mcp`, `mcp-atlassian`, `qdrant`.
- В репозитории образы `net.tyt.process/*:0.0.1-SNAPSHOT` были **устаревшими** (Created=1970-01-01),
  т.е. содержали состояние до TASK-010 (без усиленного лога). Перед диагностикой образы **пересобраны** (см. `runbook.md`).

## Что сделано на раунде

1. Пересобраны образы `process-engine`, `process-model`, `process-gateway` (Jib `dockerBuild`) из текущих исходников
   TASK-010 — чтобы в лог попали INFO/DEBUG-сообщения прохождения шагов (`Шаг процесса [STARTED]/[COMPLETED]`).
   Сборка: `./mvnw -B -pl process-engine,process-model,process-gateway -am install -DskipTests` → **BUILD SUCCESS** (~01:41).
2. Включён **файловый лог движка**: `LOGGING_FILE_NAME=/app/logs/process-engine.log` + монтирование `./.data/logs:/app/logs`,
   `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=DEBUG` (изменение в `docker-compose.yml`, см. `changes.md`).
   Дополнительно консольные логи движка собраны на хосте (`docker compose logs -f process-engine`).
   Факт записи файла подтверждён: `ls -la /app/logs/process-engine.log` в контейнере — 11 864 байт, содержимое идентично консоли.
3. Стенд поднят, все сервисы `healthy` (`actuator/health` → `200` на engine/model/gateway, Kafka `healthy`).
4. Запущен процесс, собран фактический лог, выполнен диагноз (см. ниже и `runbook.md`/`_log-chain-excerpt.txt`).
5. Окружение **очищено** (стенд снят, порты свободны, временные файлы удалены) — см. `runbook.md` §Очистка.

## Задеплоенное определение процесса (ключевой факт диагностики)

Через `GET /api/v1/processes/sampleProcess/bpmn` получено **реальное** задеплоенное определение **v5**,
которое сохранилось в персистентной H2 движка (`.data/h2/engine.mv.db`) — это и есть правка пользователя
через bpmn-js-моделлер. Структура:

| Порядок | Узел (id) | Тип | name | node-listener (`${taskEventPublishingListener}`) | Делегат |
|---|---|---|---|---|---|
| 1 | `setTaskStatus` | serviceTask | **шаг 1** | нет | `${setTaskStatusDelegate}` |
| 2 | `sampleTask` | serviceTask | **шаг 2** | **да** (start+end) | `${sampleAutoCompleteDelegate}` |
| 3 | `Activity_1qy7frd` | **userTask** | **шаг 3** | **нет** | — (ручной, wait-state) |

> Важно: в исходном репозитории `process-engine/src/main/resources/bpmn/sample-process.bpmn` **нет** userTask
> «шаг 3» (там только `setTaskStatus` → `sampleTask` → `endEvent`). Правка пользователя была сделана в
> **задеплоенной** копии (v5) через моделлер и персистится в H2. Диагностика выполнена по **реальной** v5,
> а не по реконструкции. Использование именно v5 даёт достоверный ответ.

## Наблюдаемость (логирование) — подтверждено в логе

- `logging.level.net.tyt.process.engine = ${LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE:DEBUG}` (application.yml, дефолт DEBUG).
- Пакет `net.tyt.process.engine` логируется на DEBUG; INFO-строки шагов (`Шаг процесса [...]`), деплоя и запуска
  печатаются при INFO.
- Секретов/PII в логе нет (NFR-04): выводятся `key`, `name`, `processInstanceId`, `businessKey` (UUID), `taskStatus`, topic/type/key.

## Диагноз (где и почему «останавливается» процесс)

**Остановка — это нормальный wait-state на userTask «шаг 3», а не падение/incident Подтверждающие факты:**

1. **Лог движка:** только `sampleTask` («шаг 2») публикует `Шаг процесса [STARTED]` и `[COMPLETED]`.
   Ни «шаг 1» (`setTaskStatus`), ни userTask «шаг 3» событий **не публикуют**; `PROCESS_COMPLETED` **отсутствует**.
   Исключений / `Incident` / `ERROR` в логе — **0**.
2. **БД движка (H2, активное состояние инстанса):**
   - `ACT_HI_PROCINST` для инстансов `1801` и `1809`: `START_TIME_` заполнен, **`END_TIME_` = null** → инстансы **активны** (не завершены).
   - `ACT_RU_TASK`: присутствуют активные задачи `name='шаг 3'`, `TASK_DEF_KEY_='Activity_1qy7frd'` для инстансов `1801` и `1809`.
   - `ACT_RU_EXECUTION`: активные исполнения инстансов `1801`/`1809` стоят на `ACT_ID_='Activity_1qy7frd'` (userTask «шаг 3»), `SUSPENSION_STATE_=1` (активно).
   - `ACT_HI_INCIDENT`: **COUNT = 0** (инцидентов нет).

**Вывод:** процесс **не упал и не «застрял»** — он корректно перешёл в **ожидание человека** на userTask «шаг 3».
Это ожидаемое поведение BPMN (wait-state). Причина, по которой в логе нет дальнейших строк («шаг 3» и `PROCESS_COMPLETED`):

- **node-listener `${taskEventPublishingListener}` объявлен в BPMN только на `sampleTask`** («шаг 2»).
  У userTask «шаг 3» (и «шага 1» `setTaskStatus`) node-listener **не подключён**, поэтому движок **не публикует**
  node-level `STARTED`/`COMPLETED` для этих узлов — они «невидимы» для process-model.
- `PROCESS_COMPLETED` не приходит, т.к. инстанс **не завершён** (ждёт на userTask).

Это подтверждает гипотезу архитектора (Q-DEV-03): симптом — не дефект движка, а **отсутствие node-listener
на добавленных моделлером узлах** и **ожидание на ручном userTask**. Чтобы процесс проходил все шаги и доходил до
`PROCESS_COMPLETED`, необходимо либо автоматизировать «шаг 3» (serviceTask/делегат), либо подключить
`${taskEventPublishingListener}` на добавленные узлы (вариант B из Q-DEV-03), либо настроить раннюю валидацию на
деплое (вариант C — предпочтителен по review).

## Открытые вопросы / риски

- **Q-DEVOPS-01** (см. `questions-to-manager.md`): при каких условиях считать диагностику завершённой —
  как поступить с «симптомом» (wait-state на userTask — норма; требуется ли решение по автоматизации «шага 3»
  или только по наблюдаемости). Ожидается решение менеджера/пользователя.
- Риск: смена уровня логов по умолчанию `DEBUG` шумная для постоянной эксплуатации (рекомендация review — `INFO`,
  DEBUG точечно). Не блокирует диагностику.
- Риск: в `.data/` (персистентный том) остались диагностические инстансы `1801`/`1809` в H2 движка и записи в
  model H2 — они не являются запущенными процессами и не удалялись, чтобы не затронуть пользовательское
  определение v5 (см. `runbook.md` §Очистка).
