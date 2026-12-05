# ЛР 8 — Веб-интерфейс на Thymeleaf и HTMX, уведомления через WebSocket: полное руководство

Проект «Библиотека» (`kg.course:library`), лабораторная работа № 8, репозиторий
[`JAVA_LAB_8`](https://github.com/Atambek07/JAVA_LAB_8). Полные ответы страниц и API —
[`API_EXAMPLES.md`](API_EXAMPLES.md), ответы на вопросы — [`LAB8_ANSWERS.md`](LAB8_ANSWERS.md).

## Содержание

1. [Общая информация](#1-общая-информация)
2. [Архитектура и ключевые решения](#2-архитектура-и-ключевые-решения)
3. [Задание 1. Шаблоны и общий макет](#3-задание-1-шаблоны-и-общий-макет)
4. [Задание 2. Каталог книг](#4-задание-2-каталог-книг)
5. [Задание 3. Формы](#5-задание-3-формы)
6. [Задание 4. Частичное обновление (HTMX)](#6-задание-4-частичное-обновление-htmx)
7. [Задание 5. Безопасность веб-интерфейса](#7-задание-5-безопасность-веб-интерфейса)
8. [Задание 6. Страница выдач и «Мои книги»](#8-задание-6-страница-выдач-и-мои-книги)
9. [Задание 7. Уведомления в реальном времени](#9-задание-7-уведомления-в-реальном-времени)
10. [Дополнительное задание. Личные уведомления](#10-дополнительное-задание-личные-уведомления)
11. [Миграции и конфигурация](#11-миграции-и-конфигурация)
12. [Тесты](#12-тесты)
13. [Запуск с нуля и ручная проверка](#13-запуск-с-нуля-и-ручная-проверка)
14. [Известные ограничения и долги](#14-известные-ограничения-и-долги)

---

## 1. Общая информация

**Цель** (методичка): формировать HTML-страницы на сервере (Thymeleaf), обрабатывать и
проверять формы, частично обновлять страницу (HTMX), настроить Spring Security для веба со входом
через форму, передавать уведомления в реальном времени (WebSocket, STOMP). Работа выполнена на
проекте ЛР 7; страницы используют сервисный слой, а не REST API.

### 1.1. Что реализовано

| № | Требование | Где | Тест / проверка |
|---|---|---|---|
| 1 | Thymeleaf; макет `fragments/layout.html` (заголовок, меню по ролям, подвал, `th:replace`); `error/403, 404, 500` | `templates/fragments/layout.html`, `templates/error/*` | `WebSecurityIntegrationTest` |
| 2 | `CatalogPageController`: `/books` (10 на странице, поиск по названию и автору, параметры в ссылках), `/books/{isbn}` | `web/CatalogPageController.java`, `templates/books/list.html`, `view.html` | `WebPagesIntegrationTest` |
| 3 | `/books/new`, `/books/{isbn}/edit`: `th:object`/`th:field`/`th:errors`, `@Valid`, PRG, flash один раз, конфликт версий | `web/BookFormPageController.java`, `web/BookForm.java`, `templates/books/form.html` | `WebPagesIntegrationTest` |
| 4 | HTMX 2: поиск `keyup changed delay:300ms`, пагинация, фрагмент `books/list :: table` по `HX-Request`, `hx-delete` + `hx-confirm` | `templates/books/list.html` | `WebPagesIntegrationTest`, браузер |
| 5 | вторая `SecurityFilterChain`: API `securityMatcher("/api/**")` + `@Order(1)`; веб: `formLogin` `/login`, `/logout`, сессия, CSRF (`<meta>`, `hx-headers`), 403-страница | `config/SecurityConfig.java`, `web/PageModelAdvice.java` | `WebSecurityIntegrationTest` |
| 6 | `/loans`: форма выдачи, таблица с просрочкой, «Возврат» — HTMX, ошибки над формой; `/me/loans` | `web/LoansPageController.java`, `web/ReaderPageController.java` | `WebPagesIntegrationTest` |
| 7 | websocket, `/ws`, `/topic`, событие → `@TransactionalEventListener(AFTER_COMMIT)` → `/topic/loans`; подписка обновляет таблицу; `/ws` после входа | `config/WebSocketConfig.java`, `service/LoanEventNotifier.java`, `static/js/app.js` | `WebSocketIntegrationTest`, две вкладки |
| доп. | ежедневно: срок через 2 дня → `convertAndSendToUser` `/user/queue/notifications`, всплывающее сообщение, только владельцу | `service/DueSoonNotifier.java` | `DueSoonNotifierTest`, `WebSocketIntegrationTest` |
| — | страница «Отчёты» (решение пользователя) | `web/ReportsPageController.java` | `WebPagesIntegrationTest` |

### 1.2. Новые зависимости `pom.xml`

| Зависимость | Версия | Зачем |
|---|---|---|
| `spring-boot-starter-thymeleaf` | Boot 4.1.2 | шаблонизатор, `ThymeleafViewResolver` |
| `thymeleaf-extras-springsecurity6` | 3.1.5 (Boot) | `sec:authorize`, `sec:authentication` |
| `org.webjars.npm:htmx.org` | 2.0.11 | HTMX 2 из приложения (`/webjars/htmx.org/dist/htmx.min.js`), без CDN |
| `spring-boot-starter-websocket` | Boot 4.1.2 | WebSocket + STOMP, простой брокер |
| `spring-security-messaging` | 7.1.2 | `@EnableWebSocketSecurity` — права на сообщения |
| `org.webjars.npm:stomp__stompjs` | 7.3.0 | STOMP-клиент (`/webjars/stomp__stompjs/bundles/stomp.umd.min.js`) |
| `org.webjars:webjars-locator-lite` | 1.1.5 (Boot) | пути WebJars без версии |

HTMX уже вышел в 4.x — версия 2.0.11 выбрана по методичке («HTMX версии 2»).

### 1.3. Контракты: было → стало

REST API ЛР 3–7 **не менялся** (матрица `SecurityMatrixTest`, 61 строка, без изменений, кроме
нового `securityMatcher`). Новое — веб-страницы, `/ws` и одно поведение ошибок: для путей **вне**
`/api/**` ошибки теперь HTML-страницей (`error/<код>.html`), а не ProblemDetail.

### 1.4. Карта изменений

| Файл | Что |
|---|---|
| `pom.xml` | 7 зависимостей (п. 1.2) |
| `config/SecurityConfig.java` | `@Order(1)` + `securityMatcher` у API; новая `webSecurityFilterChain` `@Order(2)`; кэш запросов без HTMX |
| `config/WebSocketConfig.java`, `config/WebSocketSecurityConfig.java` | STOMP, брокер, права на сообщения |
| `web/LoginPageController`, `CatalogPageController`, `BookFormPageController`, `BookForm`, `LoansPageController`, `ReaderPageController`, `ReportsPageController`, `PageModelAdvice` | страницы |
| `web/ApiExceptionHandler.java` | `handleExceptionInternal`: вне `/api` — `sendError` |
| `service/LoanEvent`, `LoanEventNotifier`, `DueSoonNotifier` | события и уведомления |
| `service/AuthService.java` | `cardNumberOf(username)` |
| `LibraryService.java` | `ApplicationEventPublisher`; `searchCatalog`, `allActiveLoans`, `loansDueOn` |
| `repository/BookSpecifications.java` | `authorContains` (подстрока, `distinct`) |
| `repository/LoanRepository.java`, `UserRepository.java` | `findByReturnedOnIsNullOrderByDueOnAscIdAsc`, `findByReturnedOnIsNullAndDueOn`, `findByReaderCardNumber` |
| `templates/**`, `static/css/app.css`, `static/js/app.js` | шаблоны, стили, клиент STOMP и обработка ошибок HTMX |
| `application.properties` | `app.notifications.due-soon-cron` |
| тесты `web/WebPagesIntegrationTest`, `WebSecurityIntegrationTest`, `WebSocketIntegrationTest`, `BrowserSession`, `service/DueSoonNotifierTest`; правки `LibraryServiceTest` (мок `ApplicationEventPublisher`) | |

## 2. Архитектура и ключевые решения

```
Браузер ──HTTP──▶ FilterChainProxy
                   ├─ /api/**, Swagger ──▶ API-цепочка @Order(1): JWT, STATELESS, без CSRF ──▶ @RestController
                   └─ всё остальное  ──▶ веб-цепочка @Order(2): сессия, formLogin, CSRF ──▶ @Controller страниц
                                                                         │   (Model → Thymeleaf → HTML / фрагмент)
                                                                         ▼
                                                    LibraryService, CoverService, AuthService …
                                                          │ publishEvent(LoanEvent)
                                                          ▼ после COMMIT
                                     LoanEventNotifier ──▶ SimpMessagingTemplate ──▶ /topic/loans ──WebSocket──▶ браузер
```

| Решение | Почему | Альтернатива |
|---|---|---|
| Страницы через сервисы, не через REST | требование методички; нет второго HTTP-вызова и JWT в браузере | вызов своего API из контроллера — лишние сериализация и аутентификация |
| HTMX и STOMP из WebJars | решение пользователя: работает без интернета, версии зафиксированы в `pom.xml` | CDN |
| Поиск — два поля, подстрока | решение пользователя; `authorContains` вместо `hasAuthor` (точное совпадение, контракт `/api/books/search` ЛР 5 не трогаем) | одно поле |
| Сообщения над формой — `hx-swap-oob` | обновляется только таблица (методичка), форма с введённым не перерисовывается | вернуть блок «ошибки + форма + таблица» |
| Ошибки страниц через `sendError` в общем обработчике | `@RestControllerAdvice` ловит и ошибки страниц; ограничить его аннотацией нельзя — тогда 401/403 из фильтров ЛР 6 (handler = null) перестали бы обрабатываться | отдельный совет для страниц |
| Права на STOMP-сообщения | после `/critique`: проверка рукопожатия не мешала читателю подписаться на `/topic/loans` | только `/ws` authenticated |
| Просмотр веб-карточки считается в `ViewCounter` | как `GET /api/books/{isbn}` (ЛР 7) — допущение, записано в handoff ЛР 7 | не считать |

## 3. Задание 1. Шаблоны и общий макет

`templates/fragments/layout.html` содержит три фрагмента:

- `head(title)` — `<meta charset>`, `<meta name="_csrf">` и `<meta name="_csrf_header">`,
  `<title>`, CSS, HTMX; для вошедших (`sec:authorize="isAuthenticated()"`) — STOMP-клиент и `app.js`;
- `header` — меню: «Каталог» всем; «Выдачи», «Отчёты» — `sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')"`;
  «Мои книги» — `hasRole('READER')`; имя (`sec:authentication="name"`) и форма «Выйти»
  (POST `/logout`, `th:action` добавляет `_csrf`); для анонима — «Войти»;
- `footer` — подпись и контейнер всплывающих сообщений читателя (доп. задание).

Каждая страница подключает их: `<head th:replace="~{fragments/layout :: head('Каталог')}">`,
`<header th:replace="~{fragments/layout :: header}">`, `<footer th:replace="~{fragments/layout :: footer}">`.
`sec:authorize` выводит элемент только при выполнении выражения — недоступные пункты в HTML
вообще не попадают (тест `reader_forbiddenPage_shows403_andMenuMatchesRole`).

**Страницы ошибок.** Spring Boot при `sendError(код)` ищет `templates/error/<код>.html`, затем
`error/4xx.html`. Сделаны `403`, `404`, `500` и общая `4xx` (409, 400 …). Чтобы ошибки страниц
не становились JSON, `ApiExceptionHandler.handleExceptionInternal` для путей не `/api/**`
вызывает `response.sendError(status)` и возвращает `null` (ответ уже сформирован). HTML отдаётся,
когда клиент просит `Accept: text/html` (браузер — всегда); иначе Boot отвечает JSON.

## 4. Задание 2. Каталог книг

```java
@GetMapping("/books")
public String list(@RequestParam(required = false) String title, @RequestParam(required = false) String author,
                   @RequestParam(defaultValue = "0") int page,
                   @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
    Page<Book> books = library.searchCatalog(title, author, PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("title")));
    model.addAttribute("rows", …BookRow(book, authors, available)…);
    model.addAttribute("page", books); model.addAttribute("title", …); model.addAttribute("author", …);
    return htmx != null ? "books/list :: table" : "books/list";
}
```

- `PAGE_SIZE = 10`; сортировка по названию.
- `LibraryService.searchCatalog` = `hasTitle(title)` и `authorContains(author)`: `like lower(...)
  '%фрагмент%'`; `query.distinct(true)` — книга с двумя подходящими авторами не дублируется.
  Hibernate: `select distinct b… from books b join book_authors … join authors a … where lower(b.title) like ? and lower(a.name) like ? order by b.title offset ? rows fetch first ? rows only` (+ `count`).
- Ссылки страниц: `th:href="@{/books(page=${page.number + 1},title=${title},author=${author})}"` —
  Thymeleaf кодирует параметры в URL, поиск сохраняется (тест `searchParams_keptInPagerLinks`).
- Карточка `GET /books/{isbn}`: название, авторы, год, «N из M» свободных, обложка
  `/api/books/{isbn}/cover?size=small` (ЛР 7) если `CoverService.find` нашёл файл, иначе «Нет
  обложки»; кнопка «Изменить» — только персоналу. Неизвестный ISBN → 404-страница.

## 5. Задание 3. Формы

`BookForm` — JavaBean (геттеры/сеттеры нужны `th:field` и привязке данных) с
`@NotBlank isbn/title/authors`, `@Min(1450) @Max(2100) year`, `@Min(1) copies`, `version`.

```java
@PostMapping("/books/new")
public String create(@Valid @ModelAttribute("form") BookForm form, BindingResult errors, Model model, RedirectAttributes redirect) {
    Isbn isbn = parseIsbn(form, errors);                       // формат ISBN → rejectValue("isbn")
    if (isbn != null && library.findBook(isbn).isPresent()) errors.rejectValue("isbn", "duplicate", "Книга с таким ISBN уже есть в каталоге");
    if (errors.hasErrors()) return FORM;                        // 200, ошибки под полями, введённое сохранено
    library.addBook(new Book(isbn, …));
    redirect.addFlashAttribute("message", "Книга «…» добавлена");
    return "redirect:/books/" + isbn.value();                   // PRG
}
```

- `@Valid` + `BindingResult` сразу после объекта — без него ошибка проверки стала бы исключением.
- Шаблон: `th:object="${form}"`, поля `th:field="*{title}"`, под полем
  `<span th:if="${#fields.hasErrors('title')}" th:errors="*{title}">`, общие ошибки — `#fields.globalErrors()`.
- **Flash-сообщение**: `addFlashAttribute` кладёт атрибут в сессию до следующего запроса; после
  перенаправления он оказывается в модели карточки и удаляется — при F5 его нет (проверено
  тестом и curl, API_EXAMPLES §17).
- **Редактирование**: `updateBook(isbn, title, year, copies, version)` (как `PUT /api/books`); ISBN
  и авторы `readonly` — сервис их не меняет. `ObjectOptimisticLockingFailureException` →
  `errors.reject("conflict", "Книгу уже изменил другой пользователь. Обновите страницу…")` и ссылка
  «Обновить страницу»; `BookUnavailableException` (экземпляров меньше выданных) → ошибка под полем.
- Права: веб-цепочка (`/books/new`, `/books/*/edit` — LIBRARIAN/ADMIN, правило стоит **выше**
  `GET /books/{isbn}`, иначе шаблон `{isbn}` совпал бы с `new`) и `@PreAuthorize` в `LibraryService`.

## 6. Задание 4. Частичное обновление (HTMX)

```html
<input type="search" name="author" th:hx-get="@{/books}"
       hx-trigger="keyup changed delay:300ms, input changed delay:300ms, search"
       hx-target="#books-table" hx-swap="outerHTML" hx-include="#search" hx-push-url="true">
```

- `keyup changed delay:300ms` — по методичке: запрос через 300 мс после последнего нажатия и только
  если значение изменилось. При проверке в браузере выяснилось: вставка из буфера и автозаполнение
  не дают `keyup` — добавлен `input changed delay:300ms` (коммит `2b1e56a`); `changed` не даёт
  двойного запроса.
- `hx-include="#search"` — оба поля уходят вместе; `hx-push-url` — адрес обновляется.
- Сервер по `HX-Request` возвращает только `<div id="books-table" th:fragment="table">` (тест
  `htmxRequest_returnsOnlyTableFragment`: в ответе нет `<html>`).
- Пагинация: те же атрибуты `th:hx-get` на ссылках «Назад/Вперёд».
- Удаление: `<button th:hx-delete="@{/books/{isbn}(…)}" th:hx-confirm="'Удалить книгу «' + … + '»?'" hx-target="closest tr" hx-swap="outerHTML">`;
  `DELETE /books/{isbn}` → `ResponseEntity.ok("")`, строка заменяется пустотой. При активных выдачах —
  фрагмент `books/list :: row` с текстом ошибки (цикл `th:each` вынесен в `th:block`, чтобы фрагмент
  строки рендерился отдельно).
- `hx-confirm` и все тексты выводятся через `th:text`/атрибуты — Thymeleaf экранирует HTML.

## 7. Задание 5. Безопасность веб-интерфейса

```java
@Bean @Order(1)
SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, …) {
    http.securityMatcher("/api/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
        .csrf(csrf -> csrf.disable()).sessionManagement(STATELESS) … .oauth2ResourceServer(jwt) …
}

@Bean @Order(2)
SecurityFilterChain webSecurityFilterChain(HttpSecurity http, AuthenticationManager authenticationManager) {
    http.authenticationManager(authenticationManager)
        .requestCache(cache -> cache.requestCache(requestCache))          // без HTMX, /ws, /loans/table
        .authorizeHttpRequests(auth -> auth
            .requestMatchers("/login", "/error", "/error/**", "/css/**", "/js/**", "/webjars/**", "/favicon.ico").permitAll()
            .requestMatchers("/books/new", "/books/*/edit").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers(HttpMethod.GET, "/", "/books", "/books/{isbn}").permitAll()
            .requestMatchers("/books/**").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers("/loans/**", "/reports/**").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers("/me/**").hasRole("READER")
            .anyRequest().authenticated())                                 // в том числе /ws
        .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/books").permitAll())
        .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout"));
}
```

- Выбор цепочки: первая по `@Order`, чей `securityMatcher` совпал (вопрос 7 в ANSWERS).
- `formLogin`: `POST /login` обрабатывает `UsernamePasswordAuthenticationFilter` через тот же
  `AuthenticationManager` (`DaoAuthenticationProvider` + `DbUserDetailsService`, ЛР 6). Успех — 302
  на сохранённый адрес или `/books`, ошибка — `/login?error`; после входа выдаётся **новый**
  `JSESSIONID` (защита от фиксации сессии).
- CSRF: формы — скрытое поле `_csrf` (`th:action`); HTMX — `<body th:hx-headers="${csrfHeaders}">`,
  где `PageModelAdvice.csrfHeaders` = `{"X-CSRF-TOKEN": "<токен>"}`; токен также в `<meta>` (для STOMP).
- Нет входа → 302 `/login`; нет прав → `AccessDeniedHandlerImpl` → `sendError(403)` → `error/403.html`.
- Cookie веб-сессии не даёт доступа к API (тест `apiChain_ignoresWebSession` → 401 ProblemDetail).
- После `/critique`: истёкшая сессия — `app.js` по `htmx:beforeSwap` уходит на `/login` вместо
  вставки формы входа в таблицу; ошибки 4xx/5xx HTMX — всплывающим сообщением (`htmx:responseError`).

## 8. Задание 6. Страница выдач и «Мои книги»

- `GET /loans` — форма (`hx-post="/loans"`, `hx-target="#loans-table"`) и таблица
  `LibraryService.allActiveLoans()` (одна выборка с `@EntityGraph(book, reader)`), строки
  просроченных — `class="overdue"` и «просрочена».
- `POST /loans` — `library.issueBook(card, new Isbn(isbn), today)`; `LibraryException` (лимит,
  просрочка, нет экземпляров, нет читателя/книги) и `IllegalArgumentException` (формат ISBN) — не
  ошибка страницы, а текст. Ответ — фрагмент `loans/list :: table`, в нём
  `<div id="loan-message" hx-swap-oob="true">` с сообщением: HTMX вставит его в блок над формой.
- `POST /loans/{id}/return` — так же; повторный возврат → «уже возвращена».
- `GET /loans/table` — только таблица (для WebSocket).
- `GET /me/loans` — номер билета из учётной записи вошедшего (`AuthService.cardNumberOf`), не из
  параметра; все выдачи читателя со статусом.
- «Отчёты» (`/reports`, решение пользователя): топ книг, выдачи по категориям, просмотры, CSV о
  просрочках со скачиванием `/reports/files/{name}` (`OverdueReportService.resolveFile` — та же
  защита от обхода каталогов, что в ЛР 7; API-адрес `/api/reports/files` требует JWT).

## 9. Задание 7. Уведомления в реальном времени

- `WebSocketConfig`: `addEndpoint("/ws")`, `enableSimpleBroker("/topic", "/queue")`,
  `setApplicationDestinationPrefixes("/app")`, `setUserDestinationPrefix("/user")`.
- `LibraryService.issueValidated` и `returnBook` вызывают
  `events.publishEvent(new LoanEvent(ISSUED|RETURNED, id, isbn, title, card))` **внутри** транзакции.
- `LoanEventNotifier.onLoanEvent` — `@TransactionalEventListener(phase = AFTER_COMMIT)` →
  `messaging.convertAndSend("/topic/loans", event)`. При откате (нарушено правило) сообщения нет.
- Клиент (`static/js/app.js`): `new StompJs.Client({brokerURL: "ws://…/ws", connectHeaders: {X-CSRF-TOKEN: …}, reconnectDelay: 5000})`;
  на странице с `#loans-table` — `subscribe("/topic/loans", () => htmx.ajax("GET", "/loans/table", {target: "#loans-table", swap: "outerHTML"}))`.
- `/ws` — только после входа (рукопожатие — HTTP GET через веб-цепочку; без входа — 302).
- **После `/critique`** — `WebSocketSecurityConfig` (`@EnableWebSocketSecurity`): SUBSCRIBE
  `/topic/loans` — LIBRARIAN/ADMIN, `/user/queue/notifications` — READER, всё остальное
  (в том числе SEND от клиента в `/topic/**`, `/user/**`) запрещено; CONNECT требует CSRF-токен.
- Проверка: две вкладки встроенного браузера — выдача в первой появилась во второй без
  перезагрузки (2026-12-05); тест `issueAndReturn_elsewhere_arriveToSubscriber_afterCommit` —
  настоящий STOMP-клиент получает ISSUED и RETURNED, при отказе выдачи — ничего.

## 10. Дополнительное задание. Личные уведомления

`DueSoonNotifier.notifyDueSoon` (`@Scheduled(cron = "${app.notifications.due-soon-cron}")`, по
умолчанию 09:00): `library.loansDueOn(today + 2)` (метод без `@PreAuthorize` — у задачи по
расписанию нет `SecurityContext`) → для каждой выдачи учётка читателя
(`UserRepository.findByReaderCardNumber`; у читателя без учётки уведомление некому слать) →
`messaging.convertAndSendToUser(username, "/queue/notifications", new Notification(text, isbn, dueOn))`.
Spring доставляет только в WebSocket-сессии этого пользователя.

На всех страницах читателя в подвале — `<div id="toasts" data-notify>`; `app.js` подписывается на
`/user/queue/notifications` и показывает текст (`textContent`, без интерпретации HTML). После
`/critique` напоминание видно и при **открытии** страницы (`PageModelAdvice.dueSoon` — выдачи со
сроком в ближайшие 2 дня), потому что брокер доставляет только тем, у кого страница была открыта
в момент рассылки. Тест `dueSoonNotification_onlyToOwner`: двое подписаны, получает только владелец.

## 11. Миграции и конфигурация

Новых миграций нет (последняя V7, следующая — V8). Новый параметр:

| Параметр | Умолчание | Env | Смысл |
|---|---|---|---|
| `app.notifications.due-soon-cron` | `0 0 9 * * *` | `APP_DUE_SOON_CRON` | расписание напоминаний (доп. задание) |

Thymeleaf — настройки Boot по умолчанию (`classpath:/templates/`, `.html`, кэш включён).

## 12. Тесты

`mvn clean verify` → **283 теста, 0 падений**; покрытие строк 86,1 %, инструкций 85,8 %, ветвей 73,0 %.

| Класс | Тестов | Что проверяет |
|---|---:|---|
| `web/WebPagesIntegrationTest` | 24 | каталог (10 на странице, поиск, ссылки страниц), карточка и просмотры, фрагмент HTMX, `hx-delete`, удаление с выдачами, CSRF и права; формы: ошибки и сохранение значений, PRG и flash один раз, дубль ISBN, правка, конфликт версий, экземпляры < выданных; выдачи: просрочка, выдача и сообщение oob, нарушения правил, возврат; «Мои книги»; отчёты; напоминание при загрузке |
| `web/WebSecurityIntegrationTest` | 9 | на настоящем Tomcat: страница входа, перенаправление на вход, вход и сессия, неверный пароль, 403-страница и меню по ролям, меню персонала и `hx-headers`, выход только с CSRF, API без сессии, HTMX-запрос не становится целью после входа |
| `web/WebSocketIntegrationTest` | 4 | STOMP: `/topic/loans` после фиксации (ISSUED, RETURNED, при откате — нет), читателю тема закрыта, личная очередь — только владельцу, `/ws` без входа |
| `service/DueSoonNotifierTest` | 1 | напоминание только читателю с учётной записью, текст и дата |
| прочие (ЛР 3–7) | 245 | без изменений, кроме мока `ApplicationEventPublisher` в `LibraryServiceTest` |

`BrowserSession` (тестовый «браузер»): `java.net.http.HttpClient` с `CookieManager`, без
следования переадресациям, `Accept: text/html`, CSRF-токен из формы или `<meta>`.

## 13. Запуск с нуля и ручная проверка

```bash
cd LibraryProject_Lab8/library
export DB_PASSWORD=<…> JWT_SECRET="$(openssl rand -base64 48)" ADMIN_USERNAME=admin ADMIN_PASSWORD=<…>
docker compose up -d && mvn spring-boot:run
# создать библиотекаря (JWT админа) и читателя — README, раздел «Роли»
```

Адреса: <http://localhost:8080/login>, `/books`, `/loans`, `/me/loans`, `/reports`, Swagger
`/swagger-ui.html`, WebSocket `ws://localhost:8080/ws`. Пошаговая проверка всех заданий —
README, раздел «Сценарий проверки лабы».

Ручная проверка 2026-12-05 (встроенный браузер, временная PostgreSQL): вход библиотекарем →
каталог; `/loans` в двух вкладках, выдача в первой — строка во второй без перезагрузки; поиск
«толст» в поле «Автор» → «Война и мир», адрес `/books?title=&author=%D1%82…`.

## 14. Известные ограничения и долги

| # | Что | Почему / что делать |
|---|---|---|
| 1 | `ReportsPageController` и `DueSoonNotifier` используют репозитории напрямую | ЛР 10 запрещает это для контроллеров — вынести в сервис отчётов (как и REST `ReportController` ЛР 4) |
| 2 | Поиск каталога: `@EntityGraph` по коллекции авторов + LIMIT → пагинация в памяти (HHH90003004), N запросов `availableCopies` | для учебного объёма приемлемо; при росте — страница по id, затем авторы |
| 3 | `%` и `_` в поиске не экранируются (работают как шаблон LIKE) | безопасно (параметры привязываются), но неточно |
| 4 | Брокер STOMP в памяти, сессии в памяти Tomcat | одна копия приложения; при масштабировании — внешний брокер и общий storage сессий |
| 5 | Нет матрицы «роль — страница — код» как в ЛР 6 (сценарии точечные) | добавить `@ParameterizedTest` по таблице API_EXAMPLES §15 |
| 6 | `Thread.sleep(300)` в `WebSocketIntegrationTest.connect` (подписка регистрируется асинхронно) | заменить на ожидание RECEIPT |
| 7 | Напоминание: при остановке приложения в 09:00 рассылки за день нет | компенсирует показ при открытии страницы |
| 8 | Пароль администратора и прочие `app.*` через `@Value` | ЛР 9: `AppProperties` |
