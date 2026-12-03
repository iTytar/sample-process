# Runbook — TASK-005, стенд (docker compose)

## Поднять контур
```bash
docker compose up -d          # собрать образы + запустить все сервисы
# или с переопределениями:
cp .env.example .env && docker compose up -d
```

## Остановить
```bash
docker compose down           # сервисы остановлены/удалены, данные в .data/ сохраняются
docker compose down -v        # НЕ использовать для сохранения .data/ (удаляет тома)
```

## Пересобрать после изменения исходников
```bash
docker compose build
docker compose up -d
```

## Логи / статус
```bash
docker compose logs -f process-engine
docker compose logs -f kafka
docker compose ps
```

## Проверка здоровья
```bash
curl -s http://localhost:8080/actuator/health    # gateway
curl -s http://localhost:8081/actuator/health    # model
curl -s http://localhost:8082/actuator/health    # engine
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --list --bootstrap-server kafka:29092
```

## Данные
`.data/kafka`, `.data/h2/tasks`, `.data/h2/engine` — постоянный каталог в корне (DEC-001).
