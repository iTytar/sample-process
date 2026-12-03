# Decisions: TASK-004

| ID | Решение | Основание | Дата |
|---|---|---|---|
| DEC-001 | Полный сквозной сценарий: добавить `GET /api/v1/tasks` (список) в process-model; настроить маршрут gateway `/api/v1/** → http://localhost:8081`; UI тянет реальные данные через gateway | Ответ на Q-MGR-01 (вариант A) | 2026-12-03 |
| DEC-002 | Интерфейс списка задач — **просмотр + создание + смена состояния**: `GET /api/v1/tasks` (список), `POST /api/v1/tasks` (создание), `PUT /api/v1/tasks/{id}/state` (смена состояния) | Ответ на Q-MGR-02 | 2026-12-03 |
| DEC-003 | Сборка фронтенда — **frontend-maven-plugin** (`com.github.eirslett:frontend-maven-plugin`): `npm ci/install` + `npm run build` в рамках Maven-билда `process-ui`, результат копируется в `target/classes/static` (без ручного npm вне Maven) | Ответ на Q-MGR-03 (вариант A) | 2026-12-03 |
| DEC-004 | Контракт списка — **с пагинацией**: `GET /api/v1/tasks?page=..&size=..` → страница с метаданными (элементы включают текущее состояние) | Ответ на Q-MGR-04 (вариант C) | 2026-12-03 |
| DEC-005 | Инструмент сборки фронтенда — **Vite** (TypeScript + React); `npm run build` → `dist/`, копируется в статические ресурсы jar | Ответ на Q-MGR-05 (вариант A) | 2026-12-03 |
