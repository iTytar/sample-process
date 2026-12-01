# Defects: TASK-002, 03-testing, round-03 (РЕГРЕССИЯ)

Роль: tester. Дата: 2026-12-01.

Дефектов **нет**.

Регрессионная проверка round-03 пройдена: повторный прогон
`./mvnw -B -pl process-model clean verify` и `./mvnw -B clean verify`
(из корня) — `BUILD SUCCESS`, 26 unit + 22 IT, 0 failures/errors.
Изменения round-03 (DEC-019: упразднение пакета `config`, перенос
`TaskProperties` в корневой пакет, `@Bean Clock` в `ModelApplication`,
удаление `ModuleInfo`/`ModuleInfoTest`, неиспользуемого конструктора
`Task` и `.gitkeep`) не сломали поведение API и схему БД; AC-01..AC-06
подтверждены (6/6).

Неблокирующие наблюдения (WARN-лог при невалидном enum — NB-03 ревью;
предупреждение Mockito/JVM) — не квалифицированы как дефекты (см.
`test-report.md` «Неблокирующие наблюдения»).
