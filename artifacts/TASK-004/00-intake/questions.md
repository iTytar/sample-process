# Questions: TASK-004

| ID | Вопрос | Ответ | Пометка |
|---|---|---|---|
| Q-MGR-01 | process-model не имеет эндпоинта «список задач» (GET /api/v1/tasks), а gateway — маршрута к process-model. Откуда брать данные для списка? | **Добавить API списка + маршрут**: `GET /api/v1/tasks` в process-model, маршрут gateway `/api/v1/** → localhost:8081`, UI тянет реальные данные через gateway (полный сквозной сценарий). | DEC-001 |
| Q-MGR-02 | Что умеет интерфейс списка задач в этом задании? | **Просмотр + создание + смена состояния** (`POST /api/v1/tasks`, `PUT /api/v1/tasks/{id}/state`). | DEC-002 |
| Q-MGR-03 | Как Maven собирает npm-фронтенд в jar process-ui? | **frontend-maven-plugin** (`com.github.eirslett`): npm ci/install + `npm run build` в ходе Maven-билда, результат копируется в `target/classes/static`. | DEC-003 |
| Q-MGR-04 | Контракт `GET /api/v1/tasks` (список) с учётом показа состояния? | **Список с пагинацией** (`GET /api/v1/tasks?page=..&size=..`), возвращает страницу/Page с метаданными. | DEC-004 |
| Q-MGR-05 | Инструмент сборки фронтенда? | **Vite** (TypeScript + React), `npm run build` → `dist/`. | DEC-005 |
