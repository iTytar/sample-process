# Self-check: TASK-012, 02-development (backend), round-01

## Команды и результаты

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am compile` | **BUILD SUCCESS** (0 ошибок) |
| `./mvnw -B -pl process-engine -am test` (surefire, `*IT.java` исключены) | **BUILD SUCCESS**, **Tests run: 136, Failures: 0, Errors: 0, Skipped: 0** (финальный прогон 2026-12-20T09:14+07:00) |

Полный `./mvnw -B verify` **намеренно НЕ запускался** (IT — зона тестировщика, T-07/T-08):
демо-IT (4 шт., design §14 R3) обновятся тестировщиком в TESTING — до этого `verify` будет
красным на этапе failsafe. Это ожидаемое следствие DEC-008, не регрессия.

## Unit-тесты по классам (136 всего)

| Класс | n | Статус | Замечание |
|---|---|---|---|
| `StepNormalizationServiceTest` | 9 | ✅ | **новый** (T-01, весь список DoD) |
| `EngineDeployerTest` | 2 | ✅ | **новый** (T-02: mock-контракт + реальный нормализатор на демо-ресурсе) |
| `StepCompletionServiceTest` | 11 | ✅ | **новый** (T-03, весь список DoD) |
| `StepCompletionConsumerTest` | 11 | ✅ | **новый** (T-05, весь список DoD) |
| `ProcessServiceTest` | 29 | ✅ | обновлён (T-02: конструктор, валидный BPMN-helper, +3 теста нормализации) |
| `ProcessControllerTest` | 24 | ✅ | расширен (T-04: +7 тестов по таблице §5.1) |
| `EngineApplicationTests` | 1 | ✅ | **полный Spring-контекст стартует без Kafka-брокера** с новым consumer-блоком + `@KafkaListener` (DoD T-05 фактически подтверждён) |
| Прочие (listener/event/config/CloudEvent/TaskEventPayload/Publisher) | 49 | ✅ | без изменений, зелёные |

Покрытие новой/изменённой логики: `StepNormalizationService` — все публичные ветви
(нормализация ×6 сценариев, идемпотентность, invalid XML); `StepCompletionService` — все
п.1–5 ADR-005; `StepCompletionConsumer` — вся ack-семантика (успех/not-found×2/невалидное×4/
unknown-поля/name-null); `ProcessService.deployProcess` — 3 новых сценария + 8 прежних;
`ProcessController` — 7 сценариев нового эндпоинта.

## Контрольные проверки

- `grep -rn "SampleAutoCompleteDelegate\|sampleAutoCompleteDelegate" process-engine/src/main/` → **0 вхождений** (класс удалён; ссылок/упоминаний в main нет, включая комментарии)
- `process-engine/pom.xml` — 0 изменений (NFR-02)
- `process-model/**`, `process-gateway/**` — разработчиком round-01 не затронуты (NFR-03)
- `*IT.java`, `src/test/resources/it/**` — не тронуты (зона тестировщика)

## Запущено/остановлено

- Запускались только Maven-процессы сборки/тестов (завершены, артефакты — `target/**`).
- Фоновых процессов, Docker-контейнеров/сетей/томов, MCP-стендов, брокеров — **не запускал**.
- Очистка не требуется: ничего длительного не оставлено.

## Известные ограничения и замечания

1. **Jackson 3 (Boot 4.0.x) не имеет `@JsonIgnoreProperties`** — аннотация удалена из
   Jackson 3 (проверено по jackson-databind 3.1.5); поведение «неизвестные поля JSON
   игнорируются» теперь **по умолчанию** (`StreamReadFeature.IGNORE_UNDEFINED` включена
   по умолчанию — проверено по байт-коду jackson-core 3.1.5). Замысел design §4.1
   реализован, конвенция совпадает с `process-model/CloudEvent` (аннотации нет); поведение
   зафиксировано тестами (`unknownJsonFieldsAreIgnored`,
   `completeStepReturns204WhenNameAbsentAndUnknownFieldsIgnored`). Оформлено как **Q-DEV-01**
   (для протокола/утверждения отклонения от буквального design).
2. **`MethodArgumentNotValidException`** в Spring 7 (Boot 4) — пакет
   `org.springframework.web.bind` (в Spring 6 — `web.method.annotation`); обработчик
   настроен под актуальный пакет.
3. **Демо `sampleProcess` больше не само-завершается** (intended, DEC-008 п.1): «Запуск»
   демо оставляет инстанс на шаге `sampleTask` до «закончить шаг». Зафиксировать в
   delivery-report (R9).
4. **Pre-existing uncommitted-изменения прошлых задач** (TASK-008/009/010) в рабочем дереве
   (зафиксировано ещё в TASK-009 DEC-008). Файлы, которые я менял (ProcessService,
   ProcessController, application.yml, sample-process.bpmn, ProcessServiceTest,
   ProcessControllerTest, удалённый SampleAutoCompleteDelegate), содержали и их незакоммиченные
   правки — в коммит раунда попадает весь текущий контент этих файлов (git-механика). Файлы,
   которые я НЕ трогал (ProcessEngineConfig, TaskEventPayload, KafkaTaskEventPublisher,
   listeners, их тесты, process-model/**), в коммит **не включены**.
5. Кейс «узел без name» (T-01): обнаружено, что fluent-билдер Camunda при создании узла
   сам выставляет `name = id` — сервис корректно копирует то, что есть в модели; в тесте
   «узел без label» атрибут `name` удаляется явно. Поведение сервиса не менялось.
6. IT-ресурсы `it/global-node-events-process.bpmn` / `it/manual-node-listener-process.bpmn`
   ещё ссылаются на `${sampleAutoCompleteDelegate}` — их замена на `${noOpTestDelegate}` —
   работа тестировщика (T-07, R11); `NoOpTestDelegate` для них уже создан (test scope).

## Вердикт

Unit-тесты зелёные (136/136), main-компиляция без ошибок, зоны NFR-02/03 соблюдены,
в main нет `SampleAutoCompleteDelegate` и ссылок на него → **READY_FOR_REVIEW**.
