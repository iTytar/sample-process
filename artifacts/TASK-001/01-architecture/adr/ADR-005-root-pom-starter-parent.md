# ADR-005: Корневой pom — parent = spring-boot-starter-parent (vs BOM-импорт)

- Статус: принято
- Дата: 2026-11-29
- Связь: FR-01, NFR-01, NFR-02, NFR-03

## Контекст

Корневой `pom.xml` (packaging `pom`) должен задавать единые версии
зависимостей и плагинов для 4 модулей.

## Варианты

- A) Корневой pom наследуется от
  `org.springframework.boot:spring-boot-starter-parent:4.2.0`.
- B) Корневой pom — автономный: импорт `spring-boot-dependencies` как BOM в
  `dependencyManagement` + ручное `pluginManagement` (версии compiler,
  surefire, failsafe, spring-boot-maven-plugin).

## Решение

A.

## Обоснование

- Единый источник версий: starter-parent управляет и зависимостями (BOM
  внутри), и плагинами: maven-compiler-plugin с `release=${java.version}`,
  версии surefire/failsafe, spring-boot-maven-plugin с готовым execution
  `repackage`. Меньше XML — меньше мест для рассинхронизации.
- Проект моно-технологичный (все модули — Spring-экосистема), внешнего
  корпоративного родителя нет — главный аргумент в пользу B не работает.

## Последствия

- `java.version=21` в `properties` корня распространяется на все модули
  (NFR-03).
- Конфигурация surefire/failsafe (excludes `*IT` / includes `*IT` +
  executions integration-test,verify) добавляется в `build/plugins` корня —
  версии уже управляются starter-parent (design.md §7).
- Если в будущем появится корпоративный родитель — миграция на вариант B.
