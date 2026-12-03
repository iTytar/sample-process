# TASK-005 — Дефекты (03-testing, round-01)

### DEF-001
- **Severity:** blocker
- **Критерий:** AC-03, AC-06
- **Ожидаемо:** Файлы H2-БД (`tasks.mv.db`, `engine.mv.db`) появляются в каталоге данных
  `.data/h2/tasks/` и `.data/h2/engine/` (FR-05, DEC-004) и сохраняются после `docker compose down`/`up`
  (AC-06).
- **Фактически:** Файлы H2 создаются **внутри контейнера** в `/app/data/h2/engine.mv.db` и
  `/app/data/h2/tasks.mv.db` — **рядом с** точкой монтирования, а **не внутри** смонтированного каталога
  `/app/data/h2/engine/` / `/app/data/h2/tasks/`. Каталоги `.data/h2/tasks` и `.data/h2/engine` на хосте
  остаются **пустыми** в течение всего времени работы контейнеров. После `docker compose down` все
  файлы `.mv.db` уничтожаются вместе с контейнером, данные **теряются**.
- **Шаги воспроизведения:**
  1. `docker compose up -d` (весь контур), дождаться `healthy`.
  2. Создать задачу: `curl -X POST localhost:8081/api/v1/tasks -H 'Content-Type: application/json' -d '{"name":"persist-check","urgency":"HIGH"}'`.
  3. `ls -la .data/h2/tasks/` — **пусто** (ожидался `tasks.mv.db`).
  4. `docker compose exec process-model ls -la /app/data/h2/` — виден `tasks.mv.db` (в слое контейнера).
  5. `docker compose down && docker compose up -d` (AC-06).
  6. `curl -s localhost:8081/api/v1/tasks` → `{"content":[] ... totalElements:0}` — задача потеряна.
- **Доказательство:**
  - Хост, каталог `.data/h2/` после `up` (пусто, `.mv.db` отсутствует):
    ```
    .data/h2/tasks:  итого 8  (drwxr-xr-x root root) — пусто
    .data/h2/engine: итого 8  (drwxr-xr-x root root) — пусто
    find .data -name '*.mv.db'  →  (ничего; только ./process-model/data/h2/tasks.mv.db — локальный артефакт)
    ```
  - Внутри контейнера (иначе данные пишутся не в точку монтирования):
    ```
    docker compose exec process-model ls -la /app/data/h2/
    drwxr-xr-x ... tasks
    -rw-r--r-- ... tasks.mv.db        # 24576 байт — вне смонтированного /app/data/h2/tasks
    (engine: /app/data/h2/engine.mv.db — 147456 байт)
    ```
  - AC-06 (данные потеряны после перезапуска):
    ```
    # после DOWN+UP
    curl -s localhost:8081/api/v1/tasks
    {"content":[],"page":0,"size":20,"totalElements":0,"totalPages":0}
    ```
- **Корневая причина (вероятная):** Несоответствие точки монтирования. В `docker-compose.yml` том
  `/app/data/h2/engine` → `.data/h2/engine`, но H2 с URL `jdbc:h2:file:./data/h2/engine` создаёт файл
  `./data/h2/engine.mv.db` (суффикс `.mv.db`), т.е. файл ложится в `/app/data/h2/` — **родительскую**
  директорию, а не в `/app/data/h2/engine/`. Точка монтирования должна указывать на каталог/файл,
  куда реально пишет H2 (например, `.data/h2:/app/data/h2`), либо путь URL должен вести внутрь
  смонтированного подкаталога (DEC-004).
- **Статус:** open

### DEF-002
- **Severity:** major
- **Критерий:** AC-05 (частично) — gateway отвечает на 8080, но на запрос к `/api/v1/**` отдаёт
  **собственную** ошибку роутинга `404 Not Found` (WebFlux), а **не** проксирует в process-model.
- **Ожидаемо:** `curl localhost:8080/api/v1/tasks` → транслируется в `http://process-model:8081/api/v1/tasks`
  и возвращает ответ модели (`200` с телом `{"content":[], ...}`).
- **Фактически:** `curl localhost:8080/api/v1/tasks` → `404 Not Found` с телом
  `{"timestamp":...,"status":404,"error":"Not Found","requestId":...}` (ответ самого gateway, а не модели).
  Прямой запрос к `localhost:8081/api/v1/tasks` → `200` и корректное тело.
- **Шаги воспроизведения:**
  1. `docker compose up -d`, дождаться `healthy`.
  2. `curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/v1/tasks` → `404`.
  3. `curl -s -o /dev/null -w '%{http_code}' localhost:8081/api/v1/tasks` → `200`.
- **Доказательство:**
  ```
  $ curl -s -w ' [HTTP=%{http_code}]\n' localhost:8080/api/v1/tasks
  {"timestamp":"...","path":"/api/v1/tasks","status":404,"error":"Not Found","requestId":"..."} [HTTP=404]

  $ curl -s -w ' [HTTP=%{http_code}]\n' localhost:8081/api/v1/tasks
  {"content":[],"page":0,"size":20,"totalElements":0,"totalPages":0} [HTTP=200]
  ```
  Также изнутри gateway-контейнера `wget http://process-model:8081/api/v1/tasks` → `200` и корректное тело,
  т.е. сервис модели доступен из сети `process-net`, но маршрут не срабатывает.
- **Примечание:** Прямое обращение к модели через `localhost:8081` работает; проблема именно в
  маршрутизации `process-gateway`. Требуется диагностика конфигурации маршрута
  (`SPRING_CLOUD_GATEWAY_ROUTES_0_URI=http://process-model:8081` + `Path=/api/v1/**`), вероятной причиной
  может быть переопределение URI в обход файловой конфигурации маршрутов.
- **Статус:** open

---
*Замечание по побочному артефакту:* при ручной проверке AC-04 временно создавался топик `task-events`;
во время последующего `docker compose down` маркер удаления был полностью очищен Kafka (см. `test-report.md`),
остаточных файлов в `.data/kafka` нет.
