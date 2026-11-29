# Plan: TASK-001, 02-development, round-01

- Роль: developer
- Дата: 2026-11-29
- Входы: `01-architecture/design.md` (ревизия 1, DEC-010), `01-architecture/tasks.md`
  (T-01..T-07, T-06 в новой редакции), `01-architecture/adr/` (ADR-001..ADR-006),
  `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-002..DEC-011).

## Порядок выполнения

```text
T-01 → T-02 → (T-03, T-04, T-05) → T-06 → T-07
  ✅     ✅          ✅      ✅      ✅     ✅      ✅
```

## Статус задач

| Задача | Статус | Примечание |
|---|---|---|
| T-01 git init (DEC-008) | ✅ | `git init -b main`; identity задан глобально, см. changes.md. |
| T-02 корневой pom, .gitignore, wrapper | ✅ | `./mvnw -B -N validate` → BUILD SUCCESS; Maven 3.9.16 (only-script). |
| T-03 process-model | ✅ | `./mvnw -B -pl process-model verify` → BUILD SUCCESS (1 тест). |
| T-04 process-ui | ✅ | `./mvnw -B -pl process-ui verify` → BUILD SUCCESS (2 теста). |
| T-05 process-engine | ✅ | `./mvnw -B -pl process-engine verify` → BUILD SUCCESS (1 тест). |
| T-06 process-gateway (WebFlux + Spring Cloud Gateway, DEC-010/ADR-006) | ✅ | Реализован по пересмотренному дизайну (design.md рев. 1 §8/§11.1):
  BOM Spring Cloud 2026.0.0 в корне, `spring-cloud-starter-gateway-server-webflux`
  (5.1.0 из BOM), actuator, process-ui (compile), `routes: []` в yml.
  `./mvnw -B -pl process-gateway -am verify` → BUILD SUCCESS, исполняемый jar.
  Старые webmvc-файлы заменены (перечень — changes.md). |
| T-07 полная проверка + маппинг AC | ✅ | 4 команды из корня — все BUILD SUCCESS;
  маппинг AC-01..AC-05 и фрагменты вывода — self-check.md. |

## Что делалось в рамках раунда (хронология)

1. T-01..T-05 выполнены по первоначальному дизайну (gateway в этот момент
   ещё не трогался; T-06 был начат по старому дизайну — см. changes.md).
2. Пришёл DEC-010 (gateway — Spring Cloud Gateway, WebFlux). По инструкции
   менеджера T-06/T-07 остановлены, gateway-файлы со старым дизайном
   сохранены без правок.
3. Пересмотр дизайна завершён (design.md рев. 1, ADR-006, tasks.md T-06
   новая редакция). T-06 выполнен заново: замена webmvc-стека на
   Spring Cloud Gateway (WebFlux) по §7/§8/§11.1; GatewayApplication.java
   и GatewayApplicationTests.java по новому дизайну не менялись
   (совпали дословно с §11.1/§19.1).
4. T-07: четыре проверки сборки из корня, dependency:tree, маппинг AC.

## Ограничения раунда (соблюдены)

- Не созданы `*IT.java` и `src/test/resources/it/**` (проверено: 0 файлов).
- Межмодульных зависимостей нет, кроме gateway → ui (DEC-005, ADR-002).
- `artifacts/00-intake/**`, `artifacts/01-architecture/**` не менялись.
- Коммиты не делал — их делает менеджер (DEC-008).
- Секретов в коде и конфигурации нет (NFR-04).
