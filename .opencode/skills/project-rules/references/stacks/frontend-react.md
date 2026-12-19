# Стек: TypeScript + React (Vite) + npm

Справочник для frontend-разработчика в проекте.

## Обзор

- **Язык**: TypeScript (строгий).
- **Фреймворк**: React 18.
- **Бандлер/dev-сервер**: Vite.
- **Менеджер пакетов**: npm (фиксируй зависимости в `package-lock.json`).
- **Модули**: `process-ui/frontend/` — самодостаточный фронтенд со своим `pom.xml`-агностичным каркасом (frontened не собирается Maven).

## Структура

```text
process-ui/frontend/
├── src/
│   ├── api/tasksApi.ts        # REST-клиент к back-end
│   ├── components/            # React-компоненты
│   ├── types/task.ts          # доменные типы
│   ├── App.tsx
│   ├── main.tsx
│   └── styles.css
├── index.html
├── package.json
├── package-lock.json
├── tsconfig.json
├── tsconfig.node.json
└── vite.config.ts
```

## Команды

Выполняй из каталога `process-ui/frontend`:

```bash
npm ci                        # чистая установка по lock-файлу
npm install                   # если lock-файла ещё нет
npm run build                 # сборка (vite build) → dist/
npx tsc --noEmit              # проверка типов без вывода
npm run test                  # если настроен тест-раннер (напр. Vitest)
npm run dev                   # dev-сервер (Vite)
```

## Правила

- Типизируй всё: без `any`, где можно вывести тип; общие типы — в `src/types/**`.
- Разделение: компоненты (UI) ← контракты типов ← REST-клиент в `src/api/`.
- API-контракт бери из `01-architecture/design.md`; пути/DTO/коды ошибок не выдумывай.
- Состояние и ошибки: единый стиль обработки в компонентах, без «магических» значений.
- Стиль компонентов: следуй именованию и структуре существующих файлов (`TaskListView.tsx`, `TaskCreateForm.tsx`, `StateChangeControl.tsx`).
- Секреты и токены — только через переменные окружения, никогда в исходники и коммиты.
- `dist/` и `node_modules/` в git не попадают (см. `.gitignore`).
