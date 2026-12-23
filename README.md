# app-dispatcher

Сервис маршрутизации и реестр привязок банковских счетов к целевым БД в составе `itone-pipeline`. Аутентифицирует вызывающие системы (`app-changer`, `app-generator`), выдаёт JDBC-маршруты по списку счетов и асинхронно регистрирует новые пачки счетов.

## Стек

| Компонент | Технология |
|---|---|
| Язык и сборка | Kotlin 2.4.20, JDK 25, Gradle 9.9.2 (Kotlin DSL) |
| Фреймворк | Spring Boot 4.0.10 (`webmvc`, `validation`, `data-jpa`, `actuator`) |
| Безопасность | `spring-security-crypto` (`BCryptPasswordEncoder`) |
| БД и миграции | PostgreSQL 16, Liquibase |
| Брокер сообщений | Не используется (взаимодействие только по HTTP REST) |
| Метрики и трейсинг | Micrometer + Prometheus, OpenTelemetry OTLP HTTP (`spring-boot-starter-opentelemetry`) |
| Логирование | Logback (`src/main/resources/file-logback.xml`) |

## Архитектура и логика работы

Точка входа — `AppDispatcherApplication` (`@SpringBootApplication`, `@EnableAsync`). Сервис обрабатывает синхронные запросы маршрутизации счетов и асинхронную регистрацию новых привязок `счёт -> JDBC URL`.

Основные пакеты (`ru.itone.illya4gurenko`):

- `controller` — `DispatcherController` (поиск маршрутов и тестовый эндпоинт логирования ошибок), `RegisterAccountController` (приём пачек регистрации и проверка статуса).
- `service`:
  - `AuthService` — проверяет заголовок `Authorization` (или `Basic`), сверяет пароль с BCrypt-хешем в `APP_DISPATCHER_PERMISSION`, проверяет активность разрешения (`PERMISSION = 1`) и совпадение логина с `systemId` / `sourceSystem`.
  - `DispatcherService` — фиксирует запрос в `APP_DISPATCHER_TRANS`, аутентифицирует вызывающую систему, ищет активные записи (`STATUS = 'ACTIVE'`) в `APP_DISPATCHER_DATASOURCE`, группирует счета по `jdbc_url` (неразмеченные и заблокированные счета возвращаются с `jdbc_url = ""`) и сохраняет результат в `APP_DISPATCHER_TRANS`.
  - `RegisterAccountService` — проверяет уникальность `batchUuid` (`409 Conflict` при дубликате), сохраняет пачку в `APP_DISPATCHER_REGISTER_BATCH` со статусом `IN_PROGRESS`, передаёт её в `RegisterAccountAsyncWorker` и отдаёт статус по `check-register`.
  - `TransactionService` — запись начального состояния, успешного ответа и ошибок в `APP_DISPATCHER_TRANS`.
- `worker` — `RegisterAccountAsyncWorker` (`@Async`, в транзакции обновляет существующие или вставляет новые записи в `APP_DISPATCHER_DATASOURCE` со статусом `ACTIVE`, затем переводит пачку в `COMPLETED` или `FAILED`).
- `config` — `ConfigServerEnvironmentPostProcessor`.
- `exception` — `DispatcherException`, `GlobalExceptionHandler` (единый JSON-формат ошибок `ResponseBodyDto`).
- `entity`, `repository` — JPA-сущности и репозитории Spring Data JPA.

Бизнес-метрики Micrometer: `itone_dispatcher_routes_total`, `itone_dispatcher_registrations_total`.

Таблицы БД (схема `"ACC_APP_DISPATCHER"`, миграции Liquibase `db/changelog/db.changelog-master.yaml`, служебные таблицы `databasechangelog_dispatcher` / `databasechangeloglock_dispatcher`):

- `APP_DISPATCHER_PERMISSION` — учётные записи клиентов (`LOGIN`, `PASS_BCRYPT`, `PERMISSION`), индекс `idx_dispatcher_permission_login`. Миграции создают записи для `APP_CHANGER` и `generate-files` (пароль по умолчанию `12345678`, `PERMISSION = 1`).
- `APP_DISPATCHER_DATASOURCE` — таблица маршрутизации (`ACCOUNT`, `JDBC_URL`, `JDBC_TYPE`, `STATUS = 'ACTIVE' | 'BLOCK'`), составной индекс `idx_dispatcher_datasource_account_status` (`ACCOUNT`, `STATUS`).
- `APP_DISPATCHER_TRANS` — аудит запросов маршрутизации (`ID = requestId`, `PROTOCOL_TYPE`, `SYSTEM_ID`, `REQ_DATA`, `RESP_DATA`, `STATUS`, `RESP_CODE`, `RESP_DESC`).
- `APP_DISPATCHER_REGISTER_BATCH` — статус асинхронных пачек регистрации (`BATCH_UUID`, `SOURCE_SYSTEM`, `STATUS = 'IN_PROGRESS' | 'COMPLETED' | 'FAILED'`, `ERROR_MESSAGE`, `REQ_DATA`).

## API и эндпоинты

Порт по умолчанию: `8085`.

Для бизнес-эндпоинтов требуется HTTP Basic Auth в заголовке `Authorization: Basic <base64(login:password)>` (поддерживается также заголовок `Basic`). В `POST /get-datasource-by-account` и `POST /register-account` логин должен совпадать с `data.systemId` и `sourceSystem` соответственно.

| Метод | Путь | Авторизация | Назначение |
|---|---|---|---|
| `POST` | `/get-datasource-by-account` (алиас `/get-datasoure-by-account`) | Basic Auth | Поиск активных JDBC-маршрутов по списку счетов. Ошибки: `400` (`VALIDATION_ERROR`, `INVALID_REQUEST_BODY`), `401` / `403` (`ACCESS_DENIED`) |
| `POST` | `/register-account` | Basic Auth | Приём пачки счетов на асинхронную регистрацию (`200 OK` / `ACCEPTED`, при дубликате `409 Conflict` / `DUPLICATE_BATCH_UUID`) |
| `GET` | `/check-register/{uuid}` | Basic Auth | Статус пачки регистрации (`IN_PROGRESS`, `COMPLETED`, `FAILED`; `404` / `BATCH_NOT_FOUND`) |
| `GET` | `/test-error` | Нет | Диагностический эндпоинт, записывает `ERROR` в журнал |
| `GET` | `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | Нет | Проверки состояния и Kubernetes-пробы |
| `GET` | `/actuator/prometheus`, `/actuator/metrics`, `/actuator/info` | Нет | Метрики Prometheus, Micrometer и информация о приложении |

## Конфигурация

Локальный `src/main/resources/application.yaml` настроен на `localhost`:

- Порт: `${SERVER_PORT:8085}`.
- PostgreSQL: `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:itone_db}`, пользователь `${DB_USER:itone_user}`, пароль `${DB_PASSWORD:root}`, `spring.jpa.hibernate.ddl-auto=validate`.
- Actuator: открыты `health,info,metrics,prometheus`, включены `liveness`/`readiness` пробы (`show-details: never`).
- Трейсинг OpenTelemetry: `TRACING_ENABLED` (`true`), `TRACING_SAMPLING_PROBABILITY` (`1.0`), `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` (`http://tempo:4318/v1/traces`); экспорт OTLP-метрик отключён (`management.otlp.metrics.export.enabled=false`).

Свойства `app-dispatcher.*`:

| Свойство | По умолчанию | Назначение |
|---|---|---|
| `app-dispatcher.dynamic.log.path` | `./logs` | Каталог файловых логов |

Интеграция с `sys-config-server` реализована через `ConfigServerEnvironmentPostProcessor` (`META-INF/spring.factories`). Приоритет источников: переменные окружения > `sys-config-server` > локальный `application.yaml`. По умолчанию отключена, активируется при `SYS_CONFIG_ENABLED=true` или заданном `SYS_CONFIG_SERVER_URL`:

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `SYS_CONFIG_ENABLED` | `false` | Включение/отключение загрузки из конфиг-сервера |
| `SYS_CONFIG_SERVER_URL` | `http://sys-config-server:8080` | Базовый URL `sys-config-server` |
| `SYS_CONFIG_PROFILE` | `docker` | Профиль конфигурации |
| `SYS_CONFIG_APPLICATION` | `app-dispatcher` | Имя приложения в конфиг-сервере |
| `SYS_CONFIG_RETRIES` | `10` | Количество попыток запроса при старте |
| `SYS_CONFIG_RETRY_DELAY_MS` | `3000` | Задержка между попытками (мс) |
| `SYS_CONFIG_FAIL_FAST` | `true` | Прерывать запуск при недоступности конфиг-сервера |

Логирование настроено в `src/main/resources/file-logback.xml`: вывод в `STDOUT` и ротируемый файл `${app-dispatcher.dynamic.log.path}/app.log` (ротация по дате и размеру `25MB`, хранение до `3` архивов `.log.gz`, общий лимит `1GB`, уровень `INFO`).

## Локальный запуск

Требуется **JDK 25** (зафиксировано в `build.gradle.kts` через toolchain).

1. Запустите локальную БД PostgreSQL (`postgres_dispatcher` на порту `5432`, БД `itone_db`, пользователь `itone_user`, пароль `root`):

   ```bash
   docker compose up -d
   ```

2. Запустите сервис через Gradle (Linux/macOS):

   ```bash
   ./gradlew bootRun
   ```

   Windows (PowerShell):

   ```powershell
   .\gradlew.bat bootRun
   ```

   При локальном запуске без Grafana Tempo экспорт трейсов можно отключить переменной `TRACING_ENABLED=false`. При старте Liquibase автоматически создаст схему `"ACC_APP_DISPATCHER"`, таблицы, индексы и учётные записи по умолчанию.

3. Проверьте health, метрики и маршрутизацию:

   ```bash
   curl http://localhost:8085/actuator/health
   curl http://localhost:8085/actuator/prometheus
   curl -X POST http://localhost:8085/get-datasource-by-account \
     -H "Content-Type: application/json" \
     -H "Authorization: Basic QVBQX0NIQU5HRVI6MTIzNDU2Nzg=" \
     -d '{"data":{"systemId":"APP_CHANGER","requestId":"550e8400-e29b-41d4-a716-446655440000","account":["ACC_GPB_001"]},"status":"Success"}'
   ```

## Тестирование

Требуется **JDK 25**. Testcontainers и Docker не требуются: модульные и интеграционные тесты (`src/IntegrationTest` с `MockMvc`) работают на in-memory H2 (`MODE=PostgreSQL`) с отключённым Liquibase (`ddl-auto: create-drop`).

- Модульные тесты:

  ```bash
  ./gradlew test
  ```

- Интеграционные тесты (`src/IntegrationTest`):

  ```bash
  ./gradlew integrationTest
  ```

- Полный прогон:

  ```bash
  ./gradlew check integrationTest
  ```

На Windows используйте `.\gradlew.bat` вместо `./gradlew`.
