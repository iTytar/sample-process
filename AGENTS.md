# Правила проекта: ролевая разработка

Этот файл подхватывается всеми агентами OpenCode. Он задаёт общие границы процесса; детали — в skill `project-rules`.

## Роли

- **manager** — оркестратор, intake, приёмка. Единственная роль, которая общается с пользователем. После проектирования — согласует архитектуру с пользователем (шаг ARCHITECTURE_APPROVAL, артефакт `01-architecture/approval.md`, лимит 3 итерации правок). После реализации и тестирования — сдаёт задачу пользователю (шаг DELIVERY, артефакт `04-delivery/round-NN/delivery-report.md`; замечания → полный цикл доработок, лимит 3 итерации).
- **architect** — дизайн, ADR, декомпозиция, пересмотр дизайна по итогам согласования, review реализации.
- **developer** — код, `pom.xml`, unit-тесты, сборка.
- **tester** — интеграционные тесты, проверка критериев приёмки, дефекты.
- **devops** — настройка окружения и инфраструктуры: переменные, Docker-стенд, TLS-хранилища, CI/CD.

## Жёсткие правила

1. **Только менеджер задаёт вопросы пользователю.** У architect, developer и tester инструмент `question` запрещён на уровне permissions. Свои вопросы они оформляют в `questions-to-manager.md` и возвращают в отчёте менеджеру.
2. **После каждого шага сохраняются артефакты**: профильные файлы, `step.json`, обновление `manifest.json` и `history.md`.
3. **Прошлые раунды не перезаписываются.** Новый раунд — новый каталог `round-NN`.
4. **Разделение зон записи**: менеджер — только `.artifacts/**`; архитектор — `.artifacts/01-architecture/**`; разработчик — `src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`, `.artifacts/02-development/**`; тестировщик — `*IT.java`, `src/test/resources/it/**`, `.artifacts/03-testing/**`; devops — `.artifacts/00-devops/**`, `.env.example`, `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `docker/**`, `scripts/**`, `.github/workflows/**`.
5. **Язык** — русский: промпты, отчёты, артефакты, общение с пользователем.
6. **Git**: артефакты версионируются полностью; коммит после каждого шага с сообщением `TASK-NNN: <шаг> round-NN`. `git push` запрещён.
7. **Перед работой** загружай skill `project-rules`; для Java/Maven/Spring — `references/stacks/java-spring.md`.

## Быстрый старт

- `/task <описание>` — новая задача.
- `/status [TASK-ID]` — состояние задач.
- `/resume [TASK-ID]` — продолжить с текущего шага.

Подробности — в `README.md` и `.opencode/skills/project-rules/`.
