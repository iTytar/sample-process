# ADR-001 (TASK-013): канал «модель → движок» — REST `POST /api/v1/processes/{pi}/steps/complete` (использование контракта TASK-012), без Kafka-продюсера в process-model

- Статус: принято (2026-12-20)
- Ревизии: 1 — 2026-12-20 (действующая)
- Связь: FR-02, FR-05, NFR-02, NFR-04, design.md §6, §7

## Контекст

По клику UI process-model должен завершить у движка **конкретный** шаг
(`processInstanceId` + `step.id`/`step.name`, DEC-002). На стороне движка уже
существуют **два** канала «закончить шаг» (TASK-012, контракт — NFR-04, не
меняется):

- REST `POST /api/v1/processes/{pi}/steps/complete`, тело
  `{"step":{"id","name"},"comment"?}` → 204/400/404;
- Kafka-топик `step-completions`, сообщение
  `{"processInstanceId","step":{"id","name"},"comment"?}`.

Проверка по коду: у `process-model` **нет** Kafka-продюсера
(`process-model/pom.xml` — только `spring-boot-starter-kafka` под consumer;
`application.yml` — только consumer-блок; `kafka/` — только
`TaskEventConsumer`). Межсервисного HTTP-клиента к движку также нет. Оба
варианта не требуют **новых Maven-зависимостей**: producer-автоконфигурация
уже входит в starter-kafka; `RestClient` — часть `spring-web`
(starter-webmvc). Разница — в конфигурации и семантике.

## Варианты

- **A — REST model → engine** на существующий
  `POST /api/v1/processes/{pi}/steps/complete` (выбран):
  - синхронный ответ: UI-клик получает детальный исход (200 / 409 / 503) —
    FR-05/AC-04 («ошибки — видимое сообщение», «повторный клик возможен»);
  - ошибка движка 404 (нет инстанса / нет шага) прямо маппится в 409 на UI —
    нет «молчаливого бездействия»;
  - движок уже реализован и протестирован (TASK-012) — процесс-engine
    **не меняется** (NFR-04: только использование);
  - IT process-model — фейковый движок на JDK `HttpServer` (0 новых
    зависимостей), mock без брокера.
- **B — publish в `step-completions`** (Kafka-продюсер в process-model):
  - асинхронно, fire-and-forget: UI-клик не может отразить ошибку движка
    (инстанс не найден / шаг не найден / движок неактивен) — клик «успешен»,
    а процесс стоит; FR-05/AC-04 выполняются слабо (ошибка видна только через
    логи движка);
  - при недоступном брокере/движке команда не дойдёт — состояние «в полёте»
    UI не имеет смысла;
  - требует новый producer-блок в `application.yml` process-model +
    consumer-группу/тему уже заняты движком (конфликты групп исключены, но
    канал дублирует A);
  - IT потребует embedded Kafka для сценария «успех» (тяжелее).
- **C — новый межсервисный endpoint в движке** (например
  `POST /internal/steps/complete`). Отклонено: нарушает «контракт TASK-012
  не менять, только использование» (интенты NFR-04) и добавляет движку код
  без выигрыша.

## Решение

**A** — REST-вызов process-model → process-engine на существующий
эндпоинт TASK-012:

- адрес — новый конфиг process-model (ADR-003/§6.2 design):
  `process-model.engine.base-url` (env `PROCESS_MODEL_ENGINE_BASE_URL`,
  дефолт `http://localhost:8082` для локальной разработки; в Docker —
  `http://process-engine:8082`, одна строка в `docker-compose.yml` —
  Q-ARCH-01);
- HTTP-клиент — `RestClient` (spring-web, 0 новых зависимостей), bean
  настраивается из `@ConfigurationProperties` (`TaskProperties.Engine`
  подгруппа: `baseUrl`, `connectTimeout` 5 s, `readTimeout` 10 s);
- тело запроса — ровно контракт TASK-012: `{"step":{"id":"<stepId>",
  "name":"<stepName>"}}` (id = `taskDefinitionKey` из трекера, name — из
  трекера; `comment` не передаётся);
- маппинг ответа: 204 → успех; 404 «нет инстанса» / 404 «нет шага с id» →
  самоисцеление трекера + 409 на UI (design §9); прочие 4xx/5xx → 502;
  соединение/таймаут → 503;
- вызов **не** идёт через gateway (межсервисно напрямую; gateway — только
  UI, NFR-03, маршруты не меняются).

## Последствия

- process-engine — **0 изменений** (git diff пустой; AC-06).
- process-model: новый `client/ProcessEngineClient` + подгруппа
  `process-model.engine.*` в `application.yml` (T-03, T-04).
- `docker-compose.yml` — одна строка env (вне зоны разработчика — Q-ARCH-01).
- IT process-model: фейковый движок (JDK `HttpServer`) + property
  `process-model.engine.base-url` (T-07).
- Синхронный вызов внутри HTTP-запроса UI: задержка клика = время обработки
  движка (десятки мс в локальном контуре) — приемлемо; таймауты ограничены
  (5 s / 10 s) → клик не «висит» (FR-05).
