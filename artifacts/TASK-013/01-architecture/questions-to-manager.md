# Вопросы менеджеру: TASK-013 (01-architecture, round-01)

### Q-ARCH-01
- Контекст: канал «модель → движок» — REST на существующий endpoint
  TASK-012 (ADR-001). Адрес движка для process-model — новый конфиг
  `process-model.engine.base-url` (дефолт `http://localhost:8082` —
  локальная разработка). В Docker-стенде контейнер process-model должен
  ходить на `http://process-engine:8082` → нужна **одна строка env** в
  `docker-compose.yml` (сервис `process-model`):
  `PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082`.
  Файл `docker-compose.yml` **не входит в зону записи разработчика**
  (AGENTS.md: зоны dev — `src/main/**`, `src/test/**` (кроме `*IT.java`),
  `pom.xml`, `.artifacts/02-development/**`; docker-compose — зона
  devops «по прямому указанию пользователя»).
- Почему блокирует: **не блокирует** проектирование/разработку — только
  работу Docker-стенда (без строки клики в стенде будут 503, локальная
  разработка и IT не затронуты). Нужно закрыть до DELIVERY.
- Варианты:
  A) микро-DEV_OPS-шаг: devops правит одну строку (конвенция TASK-010/
  round-02, где devops вёл docker-compose) — рекомендовано;
  B) менеджер выдаёт разработчику точечное одноразовое исключение на
  1 строку (фиксируется в DEC);
  C) другой механизм без правки compose (например, дефолт
  `http://process-engine:8082` в `application.yml` + env `localhost`
  для локалки) — отклонено: ломает локальную разработку без Docker,
  противоречит прецеденту `KAFKA_BOOTSTRAP_SERVERS` (дефолт localhost +
  env в Docker).
- Рекомендация: **A** (микро-DEV_OPS после DEVELOPMENT, до TESTING/
  DELIVERY; tasks.md — T-05).
- Влияние на артефакты/сроки: tasks.md T-05 (1 строка), design §11.2;
  сроки — несущественно (1 строка + `docker compose config`).
