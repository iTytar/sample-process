# ADR-003: Сборка фронтенда в Maven — frontend-maven-plugin + копирование `dist` → `target/classes/static`; сохранение контракта `GET /`

- Статус: принято
- Дата: 2026-12-03
- Связь: DEC-003, DEC-005, FR-02/FR-03, AC-02/AC-03/AC-05, design.md §8, ADR-004 (TASK-001), ADR-002

## Контекст

DEC-003: сборка фронтенда — `com.github.eirslett:frontend-maven-plugin` —
`npm ci/install` + `npm run build` в рамках Maven-билда `process-ui`, результат
копируется в `target/classes/static` (без ручного npm вне Maven — AC-05/NFR-03).
DEC-005: инструмент — **Vite** (TypeScript + React), `npm run build` → `dist/`.
Нужно решить:
1. как выполнить npm-сборку внутри Maven;
2. как оформить копирование `dist/` в `target/classes/static` **без конфликта**
   с существующим `src/main/resources/static/index.html`;
3. как сохранить контракт `GET /` (GatewayWebIT проверяет тело на строку
   `process-ui`), т.к. React SPA перепишет `index.html`.

## Варианты

- A) **frontend-maven-plugin** (executions: `install-node-and-npm`, `npm ci`,
  `npm run build`) + **maven-resources-plugin `copy-resources`** в той же фазе
  `generate-resources` (порядок: frontend первым) копирует `frontend/dist/**` →
  `target/classes/static`. Плейсхолдер `src/main/resources/static/index.html`
  **удаляется** (ADR-002). `vite.config.ts`: `build.outDir='dist'`,
  `emptyOutDir: true`, `base: '/'`.
- B) Vite пишет напрямую в `target/classes/static` через `build.outDir` (без
  отдельного maven-copy). Один шаг, но `outDir` вне корня проекта Vite:
  `emptyOutDir` не срабатывает автоматически (Vite не очищает внешние каталоги),
  отчёт о собранном бандле уходит из привычного `dist`; хуже подконтрольность.
- C) Только `frontend-maven-plugin` без копирования, бандл остаётся в
  `frontend/dist` и **в jar не попадает** (не удовлетворяет AC-02).

## Решение

A.

## Обоснование

- B (Vite `outDir` в `target`) отклонён из-за утери понятного `dist` и
  неавтоматической очистки внешнего каталога; A оставляет Vite «стандартным»
  (`outDir='dist'`) и явно копирует результат туда, где ждёт Spring Boot
  (classpath `/static`) — прозрачно и воспроизводимо.
- Отсутствие конфликта: плейсхолдер `src/main/resources/static/index.html`
  **удалён** (ADR-002), поэтому стандартный `resources`-goal на `process-resources`
  ничего в `static` не кладёт; единственный источник `target/classes/static` —
  копирование собранного `frontend/dist`.
- **Порядок executions в пределах одной фазы `generate-resources`** = порядок
  объявления в `pom.xml`; frontend-maven-plugin объявляется **первым**,
  copy-resources — **вторым** → сначала сборка, потом копирование.
- **Сохранение контракта `GET /` (строка `process-ui`):** Vite-шаблон
  `frontend/index.html` содержит `<title>process-ui</title>` (и текст), Vite
  переносит эти узлы в собранный `dist/index.html` → копируется в
  `target/classes/static/index.html`. Значит тело `GET /` по-прежнему содержит
  `process-ui`. **GatewayWebIT не изменяется.**
- `npm ci` (по закоммиченному `package-lock.json`) вместо `npm install` —
  воспроизводимая сборка (NFR-03); Node/npm ставятся в `target` (`installDirectory`) —
  не в git, не требуют локального npm (AC-05).
- Node-версия фиксируется (`nodeVersion v22.11.0`, `npmVersion 10.9.0`) —
  воспроизводимость.

## Последствия

- `process-ui/pom.xml`: добавляются `frontend-maven-plugin` (version 1.15.1) и
  maven-resources-plugin execution `copy-frontend-to-classes` (phase
  `generate-resources`, output `target/classes/static`).
- `process-ui/frontend/...`: `package.json`, `package-lock.json` (в git),
  `tsconfig*.json`, `vite.config.ts`, `index.html` (title `process-ui`), `src/**`.
- `frontend/.gitignore`: `node_modules/`, `dist/`. `target/` в корневом `.gitignore`
  уже существует (Node в `target` исключён).
- Итог `./mvnw -B verify`: процесс-ui собирает фронтенд → бандл в
  `target/classes/static` → в jar (AC-02); gateway отдаёт его на `GET /` (AC-03).
- Требование сети: `install-node-and-npm` скачивает Node/npm — зафиксировано в
  риск §16 design.md (при оффлайне — вопрос менеджеру).
