# Приёмка TASK-001

Задача: Создание структуры многомодульного Maven-проекта
(process-gateway, process-ui, process-model, process-engine).

| Критерий | Проверка | Результат |
|---|---|---|
| AC-01: `mvn -B -DskipTests package` → BUILD SUCCESS, 4 модуля | test-report.md (03-testing/round-01), команда из корня через `./mvnw` | ✅ |
| AC-02: `mvn -B verify` → BUILD SUCCESS | test-report.md: unit 5/5 (surefire) + IT 2/2 (failsafe, `GatewayWebIT`) | ✅ |
| AC-03: родительский pom содержит ровно 4 модуля | test-report.md: `validate` + сверка `<modules>` (process-gateway, process-ui, process-model, process-engine) | ✅ |
| AC-04: схема зависимостей по DEC-005 | test-report.md: `dependency:tree` — в ui/model/engine поддерево `net.tyt.process` пусто, в gateway ровно `process-ui:compile` | ✅ |
| AC-05: пакетная структура по design.md | test-report.md: `find`-сверка с §5/§6 (12 java-файлов, `src/main/resources` во всех модулях) | ✅ |

- Review: **APPROVED** (01-architecture/review.md, round-01)
- Tests: **PASS** (03-testing/round-01/test-report.md, 5/5 AC)
- Открытые blocker/major: **0** (defects.md — «Дефектов не обнаружено»)
- Сборка: зелёная (`./mvnw -B verify` — BUILD SUCCESS)

## Примечания (не влияют на приёмку)

- Z-01: в Boot 4.2.0 `@AutoConfigureWebTestClient` удалена — IT использует
  ручную привязку WebTestClient (предусмотрено design.md §19.2), контракт §13
  не изменён (test-report.md).
- Z-02: среда сборки — JDK 25.0.3 с `--release 21`; NFR-03 соблюдён на уровне
  целевого байткода (self-check.md, review.md).
- Z-03: DEC-011 — рекомендована поправка `.opencode/agents/developer.md`
  (строка 41, `artifacts/TASK-*/02-development/**`); не блокирует,
  исполнение — пользователем.

- Итог: **ACCEPTED**
