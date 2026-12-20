# Plan: TASK-010 — DEVELOPMENT round-02 (DELIVERY_REWORK)

- Задача: **TASK-010** (имя шага в событии движка node-level)
- Причина раунда: **DELIVERY_REWORK** — пользователь запросил **усиленный вывод лога
  прохождения шагов процесса**, чтобы самостоятельно отслеживать каждый шаг и причину
  остановки процесса после шага 1 (в отредактированном через bpmn-js `sample-process.bpmn`).
- Шаг: 02-development, round-02
- Роль: developer

## Что закрывается в этом раунде

| Задача | Суть |
|---|---|
| T-09 | Структурированные INFO/DEBUG-логи прохождения шагов (node-level STARTED/COMPLETED / task-level / PROCESS_COMPLETED) |
| T-10 | Логи деплоя (id деплоя, ключ/версия/имя определения, перечень BPMN-узлов) и запуска (processKey, businessKey, processInstanceId) |
| T-11 | Настройка уровня логов `net.tyt.process.engine` через `application.yml` (переключаемо через env) |
| T-12 | Анализ причин остановки после шага 1 (демо-делегаты, валидация, отсутствие listener на новых узлах) |

## Затрагиваемые зоны (строго в рамках правил)

- `process-engine/src/main/**` — слушатели, делегаты, сервис, Kafka-продюсер (логирование).
- `process-engine/src/main/resources/application.yml` — уровень логов.
- `process-engine/src/test/**` — unit-тесты `ProcessServiceTest` (nodeNames).

**НЕ трогаю:** `process-model`, `process-gateway`, `process-ui`, `pom.xml`,
`01-architecture/**`, `03-testing/**`, `*IT.java`.

## Порядок

1. Слушатели (node/task/process) — INFO/DEBUG прохождения шагов.
2. Kafka-продюсер — DEBUG отправки в Kafka.
3. `ProcessService` — INFO деплой/запуск, DEBUG перечень узлов (`nodeNames`).
4. Делегаты — DEBUG.
5. `application.yml` — уровень `net.tyt.process.engine=DEBUG` (env-переключаемый).
6. Unit-тесты `nodeNames` (3 кейса) в `ProcessServiceTest`.
7. `./mvnw -B -pl process-engine,process-model -am test` — зелёная сборка.
8. Артефакты round-02.
