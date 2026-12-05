# LAB9_AGENT_HANDOFF — передача проекта от ЛР 8 к ЛР 9

Для агента ЛР 9 («Docker, Compose, профили, `@ConfigurationProperties`, Actuator, метрики, логи»).
Сначала прочитайте `~/Workspace/02_UNIVERSITY_LABS/01_Java_Course/AGENT.md` (п. 3, 8, 9, 11).
Факты отделены от предположений; предположения помечены **[предположение]**.

## 1. Текущее состояние

| | |
|---|---|
| Папка ЛР 8 | `/home/atambek/Workspace/02_UNIVERSITY_LABS/01_Java_Course/LibraryProject_Lab8/library` |
| Git | `Atambek07/JAVA_LAB_8`, ветка `main`, всё закоммичено и запушено (коммит на задание, п. 11.2) |
| Статус | задания 1–7 и доп. задание сделаны; ревью `/critique` пройдено, замечания исправлены (`778f11f`) |
| Тесты | `mvn clean verify` — **283**, все зелёные, BUILD SUCCESS (2026-12-05) |
| Покрытие | строки 86,1 %, инструкции 85,8 %, ветви 73,0 % (порог 60 %) |
| Ручная проверка | браузер: вход, каталог, поиск HTMX, выдача в одной вкладке → видна во второй (WebSocket) |

ЛР 9 — в новой папке `LibraryProject_Lab9/` (п. 6), origin сразу сменить на `JAVA_LAB_9` (п. 9, 11.3).

## 2. Стек и версии

Java 21 (`JAVA_HOME=/home/atambek/.jdks/ms-21.0.12.1`), Maven 3.8+ (**wrapper нет** — нужен к
Dockerfile ЛР 9: `mvn wrapper:wrapper`), Spring Boot 4.1.2, Spring Framework 7.0.10, Spring Security
7.1.2 (+ `spring-security-messaging`), Hibernate 7.4.13, Flyway 11.10.1, PostgreSQL 17, Thymeleaf 3.1
+ `thymeleaf-extras-springsecurity6` 3.1.5, HTMX 2.0.11 и `@stomp/stompjs` 7.3.0 (WebJars,
`webjars-locator-lite` 1.1.5), Caffeine 3.2.4, springdoc 3.1.1, Testcontainers 2, JaCoCo 0.8.12.

## 3. Окружение на этом компьютере

```bash
cd ~/Workspace/02_UNIVERSITY_LABS/01_Java_Course/LibraryProject_Lab8/library
export JAVA_HOME=/home/atambek/.jdks/ms-21.0.12.1
export DB_PASSWORD=<…> JWT_SECRET="$(openssl rand -base64 48)" ADMIN_USERNAME=admin ADMIN_PASSWORD=<…>
docker compose up -d          # library-postgres, порт ${DB_PORT:-6767}
mvn clean verify              # тестам compose не нужен (Testcontainers, env из surefire в pom.xml)
mvn spring-boot:run           # http://localhost:8080/books
```

- `application.properties` импортирует необязательный `.env` (`spring.config.import=optional:file:.env[.properties]`), переменные окружения важнее.
- Том `library-db-data` общий с ЛР 5–7 (миграции те же, V1–V7).
- Локальный DNS (`10.40.20.122`) не разрешает `openlibrary.org` (IP `207.241.239.14`); для ручной
  проверки ЛР 7 запускали JVM с `-Djdk.net.hosts.file`. В Docker ЛР 9 это может всплыть снова.
- Ручные проверки делались на временном контейнере `postgres:17` (`docker run --rm`), он удалён.

## 4. Схема БД

Миграции без изменений с ЛР 6: V1 init, V2 seed, V3 users (ИНН), V4 books.version,
V5 users→persons, V6 users (учётки) + `reader_card_seq`, V7 refresh_tokens.
**Следующий свободный номер — V8.** В ЛР 8 новых таблиц нет.

## 5. Пакеты и классы (новое в ЛР 8)

- `config/SecurityConfig` — **две цепочки**: `apiSecurityFilterChain` (`@Order(1)`,
  `securityMatcher("/api/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")`, JWT,
  STATELESS, CSRF off) и `webSecurityFilterChain` (`@Order(2)`, formLogin `/login`, logout,
  сессия, CSRF, свой `HttpSessionRequestCache` без HTMX/`/ws`/`/loans/table`).
- `config/WebSocketConfig` (`/ws`, брокер `/topic`, `/queue`, user prefix `/user`),
  `config/WebSocketSecurityConfig` (`@EnableWebSocketSecurity`: SUBSCRIBE `/topic/loans` —
  LIBRARIAN/ADMIN, `/user/queue/notifications` — READER, всё прочее deny; CSRF в CONNECT).
- `web/*PageController` (`@Controller`): `LoginPageController`, `CatalogPageController`,
  `BookFormPageController` + `BookForm`, `LoansPageController`, `ReaderPageController`,
  `ReportsPageController`; `PageModelAdvice` (`csrfHeaders` для `hx-headers`, `dueSoon`).
- `service/LoanEvent`, `LoanEventNotifier` (`@TransactionalEventListener(AFTER_COMMIT)` →
  `/topic/loans`), `DueSoonNotifier` (`@Scheduled`, `convertAndSendToUser`).
- `LibraryService`: + `ApplicationEventPublisher`, `searchCatalog`, `allActiveLoans`, `loansDueOn`.
- `ApiExceptionHandler.handleExceptionInternal`: для путей **не** `/api/**` и не `/v3/api-docs`
  вызывает `response.sendError(код)` → HTML-страница `error/<код>.html`; для API — ProblemDetail.
- Шаблоны: `templates/fragments/layout.html`, `login.html`, `error/{403,404,500,4xx}.html`,
  `books/{list,view,form}.html`, `loans/list.html`, `me/loans.html`, `reports/index.html`;
  статика `static/css/app.css`, `static/js/app.js`.

## 6. Неприкасаемые контракты

REST API ЛР 3–7 без изменений (полный список — `docs/lab8/API_EXAMPLES.md`, разделы 1–14).
Веб-страницы и права — раздел 15 того же файла. JSON событий: `/topic/loans` —
`{type, loanId, isbn, title, cardNumber}`; `/user/queue/notifications` — `{text, isbn, dueOn}`.

## 7. Тесты

Как в ЛР 7 плюс: `web/WebPagesIntegrationTest` (24, MockMvc + Testcontainers),
`web/WebSecurityIntegrationTest` (9, RANDOM_PORT, `BrowserSession` — HTTP-клиент с cookie и
`Accept: text/html`), `web/WebSocketIntegrationTest` (4, настоящий STOMP с cookie и CSRF в
CONNECT), `service/DueSoonNotifierTest` (1). `SecurityMatrixTest` — 61 строка (API).
Новый `@WebMvcTest` должен `@Import(SecurityConfig.class)`; `PageModelAdvice` берёт сервисы через
`ObjectProvider` — срезам их подставлять не нужно.

## 8. Особенности, ловушки, долги

- **Graceful shutdown (ЛР 9, задание 8)**: брокер простой (в памяти) — при перезапуске подписки
  теряются, клиент переподключается каждые 5 с (`reconnectDelay`).
- **Сессии в памяти Tomcat** — после перезапуска контейнера все выходят из системы (одна копия
  приложения — допустимо).
- **`AppProperties` (ЛР 9, задание 4)** должен вобрать: `app.jwt.*`, `app.admin.*`,
  `app.openlibrary.*` (base-url, тайм-ауты, cache-ttl, batch-timeout, retry-delay),
  `app.storage.dir`, `app.reports.overdue-cron`, **`app.notifications.due-soon-cron`** (ЛР 8,
  env `APP_DUE_SOON_CRON`). Сейчас всё через `@Value`.
- **Профили (задание 3)**: при `springdoc` выключенном в prod Swagger-пути API-цепочки дадут 404.
  `spring.thymeleaf.cache=false` в dev — удобно для правки шаблонов **[предположение]**.
- **Actuator (задание 5)**: `/actuator/**` сейчас попадёт в **веб-цепочку**
  (`anyRequest().authenticated()` → перенаправление на `/login`). Решить: добавить
  `/actuator/**` в `securityMatcher` API-цепочки (health — всем, остальное — ADMIN по JWT) или
  отдельную цепочку — спросить пользователя.
- **`requestId` в ProblemDetail (задание 7)** — только для API; страницы ошибок HTML.
- Долги из `/critique` ЛР 8 (сознательно не исправлены): `ReportsPageController` и
  `DueSoonNotifier` используют репозитории напрямую (ЛР 10 запрещает это для контроллеров —
  вынести в сервис); поиск каталога с `@EntityGraph` по коллекции авторов пагинирует в памяти
  (HHH90003004) и делает N запросов `availableCopies`; `%`/`_` в поиске не экранируются;
  `Thread.sleep(300)` в `WebSocketIntegrationTest.connect`; нет матрицы «роль — страница — код».
- Тест `hashMap_losesIncrements` намеренно ждёт < 1000; коммит `d28633b` в истории «красный».

## 9. Что ЛР 9 берёт из этой

| Что из ЛР 8 | Где в ЛР 9 | Состояние |
|---|---|---|
| Веб-интерфейс и WebSocket | работают в контейнере; healthcheck по `/actuator/health/readiness` | готово |
| cron напоминаний | `AppProperties` | `@Value` + env `APP_DUE_SOON_CRON` |
| Две цепочки безопасности | правила для `/actuator/**` | решить (п. 8) |
| Каталог хранения (обложки) | именованный том Compose | `./storage`, env `APP_STORAGE_DIR` |
| Личная очередь `/user/queue/...` | ЛР 10: уведомление о закреплении брони | готово |
| Страницы «Мои книги», карточка | ЛР 10: штрафы, кнопка «Забронировать» | готово |

## 10. Правила для агента ЛР 9

1. Работать в `LibraryProject_Lab9/library`; ЛР 8 не трогать.
2. До изменений — `mvn clean verify` (ожидается 283 зелёных).
3. Контракты п. 6 не менять; новые пути — в правила обеих цепочек осознанно.
4. Миграции — с V8. Секреты только из env (`.env` в `.gitignore`, `.env.example` — в репозиторий).
5. Коммит на задание, только при зелёном `mvn clean test` (внутри `if …; then git commit`), push без `--force`.
6. Неясное — спросить пользователя (AGENT.md п. 0).

## 11. Документация

- `docs/lab8/LAB8_COMPLETE_GUIDE.md` — руководство ЛР 8
- `docs/lab8/API_EXAMPLES.md` — все эндпоинты и веб-страницы с реальными ответами
- `docs/lab8/LAB8_ANSWERS.md` — ответы на контрольные вопросы
- `docs/lab8/LAB9_AGENT_HANDOFF.md` — этот файл
- `docs/lab3` … `docs/lab7` — прошлые лабы; `README.md` — обзор и запуск
