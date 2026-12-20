# Env-контракт: TASK-013, devops round-01 (T-05, DEC-004)

## Новая переменная: `PROCESS_MODEL_ENGINE_BASE_URL`

| Атрибут | Значение |
|---|---|
| Сервис | `process-model` (`docker-compose.yml` → `services.process-model.environment`) |
| Значение в compose | `http://process-engine:8082` (внутреннее DNS-имя сервиса в сети compose + порт 8082) |
| Биндится к property | `process-model.engine.base-url` (Spring Boot relaxed binding: `PROCESS_MODEL_ENGINE_BASE_URL` → `process-model.engine.base-url`; подгруппа `TaskProperties.Engine`, ADR-001) |
| Default (без env) | `http://localhost:8082` — локальная разработка вне Docker (ADR-001, §6.2 design.md) |
| Тип/формат | URL (scheme `http`/`https`, host, порт). В стенде — `http://process-engine:8082` |
| Секрет? | **Нет** — сервисный адрес внутри сети compose (NFR-03: секретов в стенде нет) |
| Кто читает | `ProcessEngineClient` (process-model, T-03) — REST-вызов `POST /api/v1/processes/{pi}/steps/complete` к движку |

## Правила валидации

- Значение — базовый URL движка **без** суффикса пути; endpoint
  `/api/v1/processes/{pi}/steps/complete` дописывается кодом (ADR-001).
- Таймауты клиента — не в этой переменной: `connectTimeout` 5 s /
  `readTimeout` 10 s (ADR-001, подгруппа `TaskProperties.Engine`).
- Переменная **не** в `.env.example`: значение фиксировано в `docker-compose.yml`
  (внутри сети compose адрес не меняется; `.env.example` — только для
  переопределений портов/образов по NFR-03). Локальный default
  `http://localhost:8082` зашит в `application.yml` — env не нужен.
- Изменение значения без вопроса менеджеру запрещено (границы роли devops).

## Состояние

- `docker-compose.yml` — строка добавлена (T-05), `docker compose config` — валиден.
- `.env.example` / `.env` — 0 изменений.
- IT process-model задаёт `process-model.engine.base-url` свойством к фейковому
  движку (T-07, зона тестировщика) — compose-значение IT не затрагивает.
