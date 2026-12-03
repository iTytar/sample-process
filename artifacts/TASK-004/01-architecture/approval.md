# Approval: TASK-004 — согласование архитектуры

- Ревизия дизайна: 1 (2026-12-03)
- Итерация согласования: 1/3
- Вердикт: **APPROVED_BY_USER**

## Сводка (показана пользователю)

**Цель.** Сквозной сценарий: UI-интерфейс списка задач в `process-ui`
(TypeScript/React/npm → Maven jar), отдаваемый gateway на рутовой странице.

**Ключевые решения (что и почему):**

- **process-model** — новый `GET /api/v1/tasks?page&size` (Spring Data Pageable,
  сортировка `createdAt DESC`), каждый элемент = задача + текущее состояние
  (один JPQL-запрос по набору id, без N+1). Свой DTO `TaskPage`/`TaskEntry`
  вместо сериализации Spring `Page` (ADR-001) — последний нестабилен как
  API-контракт (вложенные `pageable`/`sort`). Валидация: `size` 1..100
  (101→100, ≤0→400), `page<0`→400.
- **process-ui** — из Java-скелета в чистый фронтенд-модуль (Vite + React + TS):
  удаляются `ModuleInfo`, `ModuleInfoTest`, placeholder `index.html`,
  `spring-boot-starter-test`. UI: просмотр списка, форма создания (POST), смена
  состояния (PUT) — DEC-002.
- **Сборка** — `frontend-maven-plugin` (Node v22.11, `npm ci` + `npm run build`)
  + `maven-resources-plugin` копирование `dist` → `target/classes/static`, всё в
  фазе `generate-resources`. `package-lock.json` коммитится (воспроизводимость).
- **gateway** — маршрут `/api/v1/** → http://localhost:8081` (конфигурация,
  без Maven-зависимости на model — модуль остаётся независимым). CORS не нужен
  (same-origin через gateway). `GET /` продолжает отдавать UI — контракт
  «process-ui» сохранён через `<title>` в Vite-шаблоне, `GatewayWebIT` не меняется.

**Риски.** Сборка требует скачивания Node/npm из сети (`install-node-and-npm`).
Jackson 3/Boot 4: сериализация records проверяется в IT по полям.

**Альтернативы.** Spring `Page` напрямую (отклонено — нестабильный JSON-контракт).

## Ответ пользователя

- Итерация 1 (2026-12-03): задан вопрос «почему не spring page?» → после
  пояснения **подтверждён** кастомный `TaskPage` (ADR-001).
- Итерация финал (2026-12-03): **«Согласовать, зону расширить»** — дизайн
  согласован; зона записи разработчика расширена на `process-ui/frontend/**`
  (Q-ARCH-01 → DEC-007); `process-engine` не затрагивается (Q-ARCH-02 → DEC-008).

## Решения

- DEC-006 (архитектура согласована, кастомный TaskPage подтверждён)
- DEC-007 (зона разработчика расширена на фронтенд-файлы)
- DEC-008 (process-engine не затрагивается)

## Основание

Ответы пользователя на согласование архитектуры (шаг ARCHITECTURE_APPROVAL,
итерация 1/3). Вердикт: `APPROVED_BY_USER` → переход к DEVELOPMENT.
