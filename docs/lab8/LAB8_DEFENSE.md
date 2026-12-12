# ЛР 8 с нуля: веб-интерфейс, вход через форму и WebSocket — теория, как сделано и как объяснить

Этот файл нужен, чтобы понять лабу самому и объяснить её преподавателю, не открывая код. По каждому заданию сначала идёт **теория** (что это за технология и зачем она), потом **как сделано в проекте** (файлы, код, что происходит по шагам), потом **как показать** и **что спросят**.

Отдельный подробный разбор HTMX (каждый атрибут, каждый HTTP-запрос) — в [HTMX_GUIDE.md](HTMX_GUIDE.md). Полный код и все ответы API — в [LAB8_COMPLETE_GUIDE.md](LAB8_COMPLETE_GUIDE.md) и [API_EXAMPLES.md](API_EXAMPLES.md). Ответы на контрольные вопросы методички — в [LAB8_ANSWERS.md](LAB8_ANSWERS.md).

Все пути указаны относительно папки `library/`. Java-классы лежат в `src/main/java/kg/course/library/`, шаблоны — в `src/main/resources/templates/`.

## Содержание

1. [Что было до ЛР 8 и что добавилось](#1-что-было-до-лр-8-и-что-добавилось)
2. [Главная мысль за 1 минуту](#2-главная-мысль-за-1-минуту)
3. [Теория: как сервер рисует страницы](#3-теория-как-сервер-рисует-страницы)
4. [Задание 1. Общий макет и страницы ошибок](#4-задание-1-общий-макет-и-страницы-ошибок)
5. [Задание 2. Каталог и карточка книги](#5-задание-2-каталог-и-карточка-книги)
6. [Задание 3. Формы: валидация, PRG, flash, конфликт версий](#6-задание-3-формы-валидация-prg-flash-конфликт-версий)
7. [Задание 4. HTMX: частичное обновление страницы](#7-задание-4-htmx-частичное-обновление-страницы)
8. [Задание 5. Безопасность веба: две цепочки, сессия, CSRF](#8-задание-5-безопасность-веба-две-цепочки-сессия-csrf)
9. [Задание 6. Страница выдач и «Мои книги»](#9-задание-6-страница-выдач-и-мои-книги)
10. [Задание 7. WebSocket и STOMP](#10-задание-7-websocket-и-stomp)
11. [Доп. задание. Личные уведомления читателю](#11-доп-задание-личные-уведомления-читателю)
12. [Путь одного запроса через всю систему](#12-путь-одного-запроса-через-всю-систему)
13. [Тесты](#13-тесты)
14. [План показа на 7–10 минут](#14-план-показа-на-710-минут)
15. [Вопросы преподавателя и ответы](#15-вопросы-преподавателя-и-ответы)
16. [Словарь терминов](#16-словарь-терминов)

---

## 1. Что было до ЛР 8 и что добавилось

**До ЛР 8** проект был только **REST API**: программы (Postman, Swagger) отправляли JSON на `/api/**` и получали JSON. Вход — по JWT-токену в заголовке `Authorization: Bearer ...` (ЛР 6). Человеку без Postman пользоваться этим было неудобно.

**В ЛР 8 появился веб-интерфейс** — обычный сайт в браузере:

| Адрес | Что это | Кто видит |
|---|---|---|
| `/login` | страница входа | все |
| `/books` | каталог: таблица, поиск, страницы по 10 | все |
| `/books/{isbn}` | карточка книги с обложкой | все |
| `/books/new`, `/books/{isbn}/edit` | формы добавления и правки книги | LIBRARIAN, ADMIN |
| `/loans` | выдача и возврат книг, активные выдачи | LIBRARIAN, ADMIN |
| `/reports` | отчёты | LIBRARIAN, ADMIN |
| `/me/loans` | «Мои книги»: свои выдачи и сроки | READER |

REST API остался **без изменений**. Страницы не ходят в REST API — они вызывают тот же **сервисный слой** (`LibraryService`) напрямую. Логика выдачи, лимиты и проверки одни и те же для API и для веба.

Что добавлено в `pom.xml`:

| Зависимость | Зачем |
|---|---|
| `spring-boot-starter-thymeleaf` | шаблонизатор: собирает HTML на сервере |
| `thymeleaf-extras-springsecurity6` | атрибуты `sec:authorize` — показывать элементы по роли |
| `org.webjars.npm:htmx.org:2.0.11` | библиотека HTMX, отдаётся самим приложением |
| `spring-boot-starter-websocket` | WebSocket + STOMP, брокер сообщений в памяти |
| `spring-security-messaging` | проверка прав на подписки WebSocket |
| `org.webjars.npm:stomp__stompjs:7.3.0` | STOMP-клиент для браузера |
| `webjars-locator-lite` | адреса WebJar-ов без номера версии |

---

## 2. Главная мысль за 1 минуту

Скажи преподавателю так:

> «В ЛР 8 у библиотеки появился веб-интерфейс. Страницы собирает сервер шаблонизатором Thymeleaf, они вызывают тот же сервисный слой, что и REST API. Чтобы страница не перезагружалась целиком, используется HTMX: поиск при вводе, пагинация, удаление, выдача и возврат обновляют только нужную часть страницы — сервер присылает кусок HTML.
> Для веба настроена вторая цепочка Spring Security: вход через форму, сессия, CSRF-защита. API-цепочка с JWT из ЛР 6 осталась без изменений и стоит первой.
> Формы проверяются через `@Valid`, ошибки показываются под полями, после сохранения — редирект и одноразовое сообщение (PRG + flash). Конфликт версий из ЛР 5 показывается на форме.
> Через WebSocket и STOMP таблица выдач обновляется у всех библиотекарей сразу после коммита транзакции. В доп. задании читатель получает личное уведомление, что через 2 дня нужно вернуть книгу».

---

## 3. Теория: как сервер рисует страницы

### 3.1. Два подхода к веб-интерфейсу

1. **Серверный рендеринг (наш случай).** Сервер сам собирает готовую HTML-страницу с данными и отправляет её браузеру. Так работают Thymeleaf, JSP, Django, PHP.
2. **SPA (React, Vue, Angular).** Браузер загружает JavaScript-приложение, оно запрашивает у сервера JSON и само строит HTML.

У серверного рендеринга вся логика и проверка прав в одном месте — на сервере, а приложение одно. Минус — каждое действие перезагружает страницу. Этот минус убирает HTMX (задание 4).

### 3.2. Thymeleaf

Шаблон — обычный HTML-файл с атрибутами `th:*`. Thymeleaf подставляет данные и выдаёт готовый HTML.

```html
<tr th:each="r : ${rows}">                         <!-- цикл по списку rows -->
    <td th:text="${r.book.title}">Название</td>     <!-- вставить название -->
</tr>
```

| Атрибут | Смысл |
|---|---|
| `${...}` | значение из модели (`Model`), которую заполнил контроллер |
| `th:text` | заменить текст внутри тега |
| `th:each` | повторить тег для каждого элемента (как `for`) |
| `th:if`, `th:unless` | вывести тег по условию |
| `th:href="@{/books/{isbn}(isbn=...)}"` | собрать ссылку с параметрами |
| `th:object`, `th:field`, `th:errors` | связь формы с объектом Java и вывод ошибок (задание 3) |
| `th:fragment`, `th:replace` | объявить кусок шаблона и вставить его в другой (задание 1) |
| `sec:authorize="hasRole('READER')"` | вывести тег, только если у пользователя есть роль |

### 3.3. `@Controller` и `@RestController`

| | `@RestController` (ЛР 3–7) | `@Controller` (ЛР 8) |
|---|---|---|
| Метод возвращает | объект → Spring делает **JSON** | строку — **имя шаблона** (`"books/list"`) |
| Данные | возвращаемый объект | кладутся в `Model` |
| Пример | `BookController` → `/api/books` | `CatalogPageController` → `/books` |

Метод страницы обычно выглядит так: получить параметры → вызвать сервис → положить результат в `Model` → вернуть имя шаблона. Spring находит файл `templates/<имя>.html`, Thymeleaf его заполняет, браузер получает HTML.

---

## 4. Задание 1. Общий макет и страницы ошибок

### Теория

На всех страницах одинаковые шапка, меню и подвал. Копировать их в каждый файл плохо: поменял меню — правь 10 файлов. В Thymeleaf общие куски выносят во **фрагменты** (`th:fragment`) и вставляют на страницы (`th:replace`). Это как вынести повторяющийся код в метод.

### Как сделано

Файл `templates/fragments/layout.html` содержит три фрагмента:

- `head(title)` — фрагмент **с параметром**: кодировка, заголовок вкладки «<title> — Библиотека», CSS, CSRF-токен в `<meta>`, подключение HTMX; для вошедших — ещё STOMP-клиент и `js/app.js`.
- `header` — шапка с меню:

```html
<a th:href="@{/books}">Каталог</a>
<a sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')" th:href="@{/loans}">Выдачи</a>
<a sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')" th:href="@{/reports}">Отчёты</a>
<a sec:authorize="hasRole('READER')" th:href="@{/me/loans}">Мои книги</a>
<span sec:authentication="name">user</span>           <!-- имя вошедшего -->
<form th:action="@{/logout}" method="post"><button>Выйти</button></form>
```

- `footer` — подвал и контейнер всплывающих уведомлений читателя (доп. задание).

Каждая страница подключает их одной строкой:

```html
<head th:replace="~{fragments/layout :: head('Каталог')}"></head>
<header th:replace="~{fragments/layout :: header}"></header>
<footer th:replace="~{fragments/layout :: footer}"></footer>
```

`~{файл :: фрагмент}` — ссылка на фрагмент. `th:replace` заменяет тег целиком содержимым фрагмента.

**Важно:** `sec:authorize` работает на сервере. Если у пользователя нет роли, пункта меню **нет в HTML вообще**, это не скрытие через CSS.

**Выход** — это форма `POST /logout`, а не ссылка: выход меняет состояние, поэтому требует CSRF-токен (задание 5). `th:action` добавляет скрытое поле `_csrf` сам.

### Страницы ошибок

`templates/error/403.html`, `404.html`, `500.html` (и общий `4xx.html`). Spring Boot сам ищет шаблон `error/<код>.html`, когда на странице случилась ошибка. Читатель открыл `/loans` → `403` → своя страница «Доступ запрещён» с макетом сайта, а не белая страница Whitelabel.

---

## 5. Задание 2. Каталог и карточка книги

### Как сделано

`web/CatalogPageController.java`:

```java
@GetMapping("/books")
public String list(@RequestParam(required = false) String title,
                   @RequestParam(required = false) String author,
                   @RequestParam(defaultValue = "0") int page,
                   @RequestHeader(value = "HX-Request", required = false) String htmx,
                   Model model) {
    Page<Book> books = library.searchCatalog(title, author,
            PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("title")));   // PAGE_SIZE = 10
    model.addAttribute("rows", books.getContent().stream().map(this::row).toList());
    model.addAttribute("page", books);
    model.addAttribute("title", title == null ? "" : title);
    model.addAttribute("author", author == null ? "" : author);
    return htmx != null ? "books/list :: table" : "books/list";
}
```

- `library.searchCatalog` — поиск через Specifications и пагинацию из ЛР 5. Spring Data делает два SQL-запроса: `SELECT ... LIMIT 10 OFFSET 0` (строки страницы) и `SELECT count(*)` (сколько всего, чтобы знать число страниц).
- `BookRow(book, authors, available)` — record для строки таблицы: книга, авторы через запятую, сколько экземпляров свободно.
- `title` и `author` кладутся обратно в модель, чтобы поле поиска осталось заполненным и **параметры попали в ссылки страниц**:

```html
<a th:href="@{/books(page=${page.number + 1},title=${title},author=${author})}">Вперёд →</a>
```

Так при переходе на страницу 2 поиск не сбрасывается — это требование задания.

**Карточка** `GET /books/{isbn}` (`view(...)` в том же контроллере): название, авторы, год, «свободно N из M», обложка из ЛР 7 (`<img src="/api/books/{isbn}/cover">`, если файл есть). Просмотр учитывается в `ViewCounter` из ЛР 7. Неизвестный ISBN → `NotFoundException` → страница `error/404.html`.

---

## 6. Задание 3. Формы: валидация, PRG, flash, конфликт версий

### 6.1. Теория: связывание формы с объектом

Браузер отправляет форму как набор строк `isbn=...&title=...&year=2020`. Spring умеет сам разложить их по полям Java-объекта — это **data binding**. Затем **Bean Validation** (`@NotBlank`, `@Min` и т. д.) проверяет объект, а ошибки складываются в `BindingResult`.

### 6.2. Объект формы

`web/BookForm.java` — отдельный класс для формы (не сущность `Book`): в форме авторы вводятся одной строкой через запятую, а версия идёт скрытым полем.

```java
@NotBlank(message = "Укажите ISBN")                private String isbn;
@NotBlank(message = "Укажите название")
@Size(max = 255, message = "Название не длиннее 255 символов") private String title;
@NotBlank(message = "Укажите хотя бы одного автора") private String authors;
@NotNull @Min(1450) @Max(2100)                     private Integer year;
@NotNull @Min(value = 1, message = "Не меньше одного экземпляра") private Integer copies = 1;
private Integer version;                           // @Version из ЛР 5, скрытое поле
```

### 6.3. Шаблон формы (`templates/books/form.html`)

```html
<form th:object="${form}" method="post">
    <p th:each="e : ${#fields.globalErrors()}" th:text="${e}">Ошибка</p>   <!-- ошибки всей формы -->
    <input type="text" th:field="*{title}">
    <span th:if="${#fields.hasErrors('title')}" th:errors="*{title}">ошибка</span>
    ...
    <input type="hidden" th:field="*{version}">
</form>
```

- `th:object="${form}"` — форма связана с объектом `form` из модели.
- `th:field="*{title}"` — ставит у `<input>` `name="title"`, `id="title"` и `value=` текущее значение. Поэтому **после ошибки введённые значения остаются в полях**.
- `th:errors="*{title}"` — текст ошибки этого поля **под полем**.
- `#fields.globalErrors()` — ошибки не конкретного поля, а всей формы (например, конфликт версий).
- Скрытое поле `_csrf` форма получает автоматически.

### 6.4. Контроллер (`web/BookFormPageController.java`)

```java
@PostMapping("/books/new")
public String create(@Valid @ModelAttribute("form") BookForm form, BindingResult errors,
                     Model model, RedirectAttributes redirect) {
    Isbn isbn = parseIsbn(form, errors);                       // формат ISBN → ошибка под полем
    if (isbn != null && library.findBook(isbn).isPresent()) {
        errors.rejectValue("isbn", "duplicate", "Книга с таким ISBN уже есть в каталоге");
    }
    if (errors.hasErrors()) {
        return FORM;                                           // та же форма с ошибками, статус 200
    }
    library.addBook(new Book(isbn, form.getTitle().trim(), form.authorList(), form.getYear(), form.getCopies()));
    redirect.addFlashAttribute("message", "Книга «" + form.getTitle().trim() + "» добавлена");
    return "redirect:/books/" + isbn.value();                  // PRG: редирект на карточку
}
```

- `@Valid` — запустить проверки аннотаций.
- `BindingResult errors` **обязательно сразу после** проверяемого параметра. Тогда при ошибках Spring не бросает исключение, а передаёт их в метод.
- `errors.rejectValue("isbn", ...)` — добавить свою ошибку к полю (дубликат ISBN проверяется не аннотацией, а запросом к БД).

### 6.5. PRG (Post/Redirect/Get)

**Проблема.** Если после `POST` сразу отдать страницу, то нажатие F5 повторит `POST`, и книга добавится второй раз (браузер спросит «Отправить данные повторно?»).

**Решение.** После успешного `POST` сервер отвечает **редиректом** (`302 Location: /books/9785...`). Браузер сам делает `GET` на карточку. Теперь F5 повторяет безопасный `GET`.

```
POST /books/new  →  302 Found, Location: /books/9785446109149
GET  /books/9785446109149  →  200, карточка с сообщением «Книга добавлена»
F5   →  снова GET, сообщения уже нет, книга не дублируется
```

### 6.6. Flash-атрибуты

После редиректа это уже **новый запрос**, и данные модели прошлого запроса пропали. Как показать «Книга добавлена»? `redirect.addFlashAttribute("message", ...)` кладёт значение в сессию **на один следующий запрос**. Spring достаёт его в модель карточки и сразу удаляет. В `templates/books/view.html`:

```html
<div class="alert success" th:if="${message}" th:text="${message}">Книга сохранена</div>
```

Обновил страницу — сообщения нет. Это и значит «показывается один раз».

### 6.7. Конфликт версий (`@Version` из ЛР 5)

**Ситуация.** Два библиотекаря открыли правку одной книги (у обоих версия 3). Первый сохранил — в БД версия стала 4. Второй сохраняет со старой версией 3.

**Как ловится.** Версия ушла в скрытом поле формы и вернулась в `form.getVersion()`. Сервис передаёт её в сущность, и Hibernate выполняет:

```sql
UPDATE books SET title=?, year=?, copies=?, version=4 WHERE isbn=? AND version=3
```

Строка уже имеет версию 4, поэтому обновлено 0 строк. Hibernate бросает `ObjectOptimisticLockingFailureException`. Контроллер ловит её и показывает на форме:

```java
} catch (ObjectOptimisticLockingFailureException e) {
    errors.reject("conflict", "Книгу уже изменил другой пользователь. Обновите страницу, "
            + "чтобы загрузить актуальные данные, и внесите изменения заново.");
    return FORM;
}
```

`errors.reject(...)` (без имени поля) — глобальная ошибка, она выводится вверху формы через `#fields.globalErrors()`. Изменения второго не затирают изменения первого.

Ещё одна проверка в `update(...)`: нельзя уменьшить число экземпляров ниже числа выданных (`BookUnavailableException` → ошибка под полем «Экземпляры»).

---

## 7. Задание 4. HTMX: частичное обновление страницы

> Здесь краткая версия. Полный разбор с теорией, каждым атрибутом и HTTP-запросами — в [HTMX_GUIDE.md](HTMX_GUIDE.md).

### Теория в двух абзацах

Обычный браузер умеет делать запрос только ссылкой или формой, и после ответа **перерисовывает всю страницу**. HTMX — маленькая JavaScript-библиотека: она даёт любому элементу атрибуты `hx-*`, по которым сама отправляет AJAX-запрос и **вставляет полученный HTML в нужное место** страницы. Сервер при этом возвращает не JSON, а готовый кусок HTML.

Любой атрибут HTMX отвечает на один из четырёх вопросов:

| Вопрос | Атрибут | Пример |
|---|---|---|
| какой запрос и куда | `hx-get`, `hx-post`, `hx-delete` | `hx-get="/books"` |
| когда | `hx-trigger` | `keyup changed delay:300ms` |
| куда вставить ответ | `hx-target` | `#books-table`, `closest tr` |
| как вставить | `hx-swap` | `outerHTML` — заменить элемент целиком |

### Как сервер отдаёт кусок, а не всю страницу

HTMX добавляет к каждому своему запросу заголовок `HX-Request: true`. Контроллер:

```java
return htmx != null ? "books/list :: table" : "books/list";
```

`books/list :: table` — только `<div id="books-table" th:fragment="table">` из шаблона, без шапки и меню. Адрес один и тот же: обычный переход получает всю страницу, HTMX — фрагмент.

### Что сделано на HTMX

| Функция | Атрибуты | Что происходит |
|---|---|---|
| Поиск при вводе | `hx-get="/books"`, `hx-trigger="keyup changed delay:300ms"`, `hx-target="#books-table"`, `hx-include="#search"`, `hx-push-url="true"` | через 300 мс после последней клавиши уходит один запрос, заменяется только таблица, адрес в браузере обновляется |
| Пагинация | `hx-get="/books?page=1&title=..."` на ссылках | страница меняется без перезагрузки, параметры поиска сохраняются |
| Удаление | `hx-delete="/books/{isbn}"`, `hx-confirm="Удалить книгу «...»?"`, `hx-target="closest tr"` | подтверждение, сервер отвечает пустым `200`, строка исчезает; если у книги есть выдачи — строка с текстом ошибки |
| Выдача и возврат | `hx-post` на форме и кнопках, `hx-swap-oob` | см. задание 6 |

Без JavaScript всё тоже работает: у формы поиска есть `action` и кнопка «Найти», у ссылок страниц — `href`. HTMX только делает это быстрее и без перезагрузки.

---

## 8. Задание 5. Безопасность веба: две цепочки, сессия, CSRF

### 8.1. Теория: почему для веба нужна своя цепочка

| | API (ЛР 6) | Веб (ЛР 8) |
|---|---|---|
| Кто клиент | программа (Postman, другой сервис) | человек в браузере |
| Как входит | `POST /api/auth/login` → JWT | форма `/login` |
| Как доказывает, кто он | заголовок `Authorization: Bearer <JWT>` в каждом запросе | cookie `JSESSIONID` (сессия) |
| Хранит ли сервер состояние | нет (STATELESS) | да, сессия на сервере |
| CSRF | выключен | включён |
| Нет входа | `401` в ProblemDetail | редирект на `/login` |
| Нет прав | `403` в ProblemDetail | страница `error/403.html` |

Требования такие разные, что одной настройкой не обойтись. В Spring Security можно объявить **несколько `SecurityFilterChain`**. Для каждого запроса берётся **первая цепочка, которая к нему подходит**.

### 8.2. Как сделано (`config/SecurityConfig.java`)

```java
@Bean @Order(1)                                   // проверяется первой
public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) {
    http.securityMatcher("/api/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
        .csrf(csrf -> csrf.disable())
        ... JWT, STATELESS, правила ЛР 6 ...
}

@Bean @Order(2)                                   // всё остальное
public SecurityFilterChain webSecurityFilterChain(HttpSecurity http, AuthenticationManager am) {
    http.authorizeHttpRequests(auth -> auth
            .requestMatchers("/login", "/error", "/error/**", "/css/**", "/js/**", "/webjars/**", "/favicon.ico").permitAll()
            .requestMatchers("/books/new", "/books/*/edit").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers(HttpMethod.GET, "/", "/books", "/books/{isbn}").permitAll()
            .requestMatchers("/books/**").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers("/loans/**", "/reports/**").hasAnyRole(LIBRARIAN, ADMIN)
            .requestMatchers("/me/**").hasRole("READER")
            .anyRequest().authenticated())              // в том числе /ws
        .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/books").permitAll())
        .logout(logout -> logout.logoutUrl("/logout").logoutSuccessUrl("/login?logout"));
}
```

- `securityMatcher` + `@Order(1)` — API-цепочка забирает только `/api/**` и Swagger, всё прочее идёт во вторую.
- Правила веба **повторяют таблицу доступа ЛР 6**: каталог читают все, менять книги и работать с выдачами — LIBRARIAN и ADMIN, «Мои книги» — READER.
- Порядок правил важен: `/books/new` стоит **выше** `GET /books/{isbn}`, иначе шаблон `{isbn}` совпал бы со словом `new`, и форма стала бы доступна всем.
- `AuthenticationManager` общий с API: пользователи и пароли (BCrypt) берутся из той же таблицы `users` (ЛР 6).

### 8.3. Как работает вход через форму

1. Аноним открывает `/loans` → цепочка видит «нужен вход» → запоминает адрес → `302` на `/login`.
2. `templates/login.html` — форма `POST /login` с полями `username`, `password` и скрытым `_csrf`.
3. Фильтр `UsernamePasswordAuthenticationFilter` проверяет логин и пароль через `AuthenticationManager` (BCrypt-сравнение с хешем в БД).
4. Успех → создаётся **сессия**, браузер получает cookie `JSESSIONID`, редирект на запомненный адрес (или `/books`).
5. Неверно → редирект на `/login?error`, шаблон показывает «Неверное имя пользователя или пароль» (одинаково для неверного логина и пароля — нельзя подбирать существующие имена).
6. Каждый следующий запрос приходит с cookie, и Spring берёт пользователя из сессии.

### 8.4. CSRF

**Атака.** После входа браузер **сам** прикладывает cookie сессии к любому запросу на наш сайт, даже если запрос инициировал чужой сайт. Злая страница может содержать скрытую форму `POST http://наш-сайт/loans/5/return` и отправить её от имени библиотекаря. Это **CSRF** (Cross-Site Request Forgery, подделка межсайтового запроса).

**Защита.** Сервер выдаёт странице секретный **CSRF-токен** и требует его у каждого изменяющего запроса (`POST`, `PUT`, `DELETE`). Чужой сайт этот токен прочитать не может. Нет токена — `403`.

**Почему в API выключен.** JWT передаётся в заголовке `Authorization`, браузер сам его не прикладывает, поэтому атака невозможна.

**Как токен попадает в запросы:**

| Откуда запрос | Как передаётся токен |
|---|---|
| обычная форма с `th:action` | Thymeleaf сам добавляет `<input type="hidden" name="_csrf">` |
| HTMX (`hx-post`, `hx-delete`) | `<body th:hx-headers="${csrfHeaders}">` — заголовок `X-CSRF-TOKEN` на всех запросах страницы; значение готовит `web/PageModelAdvice.csrfHeaders` |
| STOMP (WebSocket) | `<meta name="_csrf">` в `layout.html`, `app.js` кладёт токен в кадр `CONNECT` |

---

## 9. Задание 6. Страница выдач и «Мои книги»

### Страница `/loans` (LIBRARIAN, ADMIN)

`templates/loans/list.html`, `web/LoansPageController.java`:

- Форма «Номер билета + ISBN» → `hx-post="/loans"`.
- Таблица активных выдач. Просроченные подсвечены (`th:classappend="${r.overdue} ? 'overdue'"`, признак считает `loan.isOverdue(today)` по бину `Clock`).
- Кнопка «Возврат» в каждой строке → `hx-post="/loans/{id}/return"`.

Контроллер:

```java
@PostMapping("/loans")
public String issue(@RequestParam String cardNumber, @RequestParam String isbn, Model model) {
    try {
        Loan loan = library.issueBook(cardNumber.trim(), new Isbn(isbn), LocalDate.now(clock));
        model.addAttribute("notice", "Книга «" + loan.getBook().getTitle() + "» выдана читателю ...");
    } catch (LibraryException | IllegalArgumentException e) {
        model.addAttribute("error", e.getMessage());    // лимит, просрочка, нет экземпляров
    }
    addRows(model);
    return TABLE;                                       // "loans/list :: table"
}
```

**Ошибки бизнес-правил не исключения для страницы.** «Превышен лимит» — это сообщение пользователю, поэтому оно ловится и выводится над формой.

**Как обновить два места одним ответом.** Нужно обновить таблицу и сообщение над формой, а саму форму не трогать (чтобы не стереть введённые данные). Внутри фрагмента `table` лежит блок:

```html
<div id="loan-message" hx-swap-oob="true" th:if="${error != null or notice != null}">
    <div class="alert error" th:if="${error}" th:text="${error}">Ошибка</div>
</div>
```

`hx-swap-oob="true"` (out-of-band) говорит HTMX: этот кусок ответа вставь не в `hx-target`, а на место элемента с таким же `id` — пустого `<div id="loan-message">` над формой. Остальной ответ заменяет таблицу.

### «Мои книги» `/me/loans` (READER)

`web/ReaderPageController.java`. Читатель видит **только свои** выдачи и сроки. Номер билета берётся не из адреса, а из учётной записи вошедшего пользователя (`AuthService.cardNumberOf(имя)`), поэтому подставить чужой номер нельзя.

---

## 10. Задание 7. WebSocket и STOMP

### 10.1. Теория: зачем WebSocket

HTTP работает по схеме «клиент спросил — сервер ответил». Сервер **не может сам** написать браузеру. Если библиотекарь A выдал книгу, у библиотекаря B таблица останется старой, пока B не обновит страницу.

**WebSocket** — постоянное двустороннее соединение. Браузер открывает его один раз (запрос `GET /ws` с заголовком `Upgrade: websocket`, ответ `101 Switching Protocols`), и дальше сервер может присылать сообщения в любой момент.

**STOMP** — простой текстовый протокол поверх WebSocket, похожий на HTTP. Он добавляет понятия **«адрес назначения»** и **«подписка»**: клиент подписывается на `/topic/loans`, сервер отправляет сообщение в `/topic/loans`, и его получают все подписчики. Кадры: `CONNECT`, `SUBSCRIBE`, `SEND`, `MESSAGE`, `DISCONNECT`.

**Брокер** — компонент, который хранит подписки и раздаёт сообщения. У нас простой брокер в памяти приложения.

### 10.2. Настройка (`config/WebSocketConfig.java`)

```java
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws");                          // адрес подключения
    }
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");     // брокер в памяти: /topic — всем, /queue — лично
        registry.setApplicationDestinationPrefixes("/app");   // сообщения от клиента в @MessageMapping
        registry.setUserDestinationPrefix("/user");          // личные адреса /user/queue/...
    }
}
```

### 10.3. Права на подписки (`config/WebSocketSecurityConfig.java`)

```java
@EnableWebSocketSecurity
...
messages
    .nullDestMatcher().authenticated()                                    // CONNECT и т. п. — только вошедшим
    .simpSubscribeDestMatchers("/topic/loans").hasAnyRole("LIBRARIAN", "ADMIN")
    .simpSubscribeDestMatchers("/user/queue/notifications").hasRole("READER")
    .anyMessage().denyAll();                                              // всё остальное запрещено
```

Сам адрес `/ws` закрыт веб-цепочкой (`anyRequest().authenticated()`): аноним не подключится. Читатель не может подписаться на выдачи всех читателей. `@EnableWebSocketSecurity` требует CSRF-токен в кадре `CONNECT`.

### 10.4. Как событие доходит до браузера

```
LibraryService.issueBook / returnBook  (внутри @Transactional)
   └─ events.publishEvent(new LoanEvent(ISSUED, loanId, ...))       // ApplicationEventPublisher
          │  транзакция ещё не закоммичена — событие ждёт
          ▼  COMMIT
LoanEventNotifier.onLoanEvent(event)
   @TransactionalEventListener(phase = AFTER_COMMIT)
   └─ messaging.convertAndSend("/topic/loans", event)              // SimpMessagingTemplate → брокер
          ▼
Браузер (static/js/app.js):
   client.subscribe('/topic/loans', () =>
       htmx.ajax('GET', '/loans/table', {target: '#loans-table', swap: 'outerHTML'}));
          ▼
GET /loans/table → свежий фрагмент таблицы → вставлен
```

Почему так:

- **`ApplicationEventPublisher`** — сервис не знает про WebSocket. Он только сообщает «произошла выдача», а кто и как об этом оповестит — забота слушателя. Слои не смешиваются.
- **`AFTER_COMMIT`** — слушатель вызывается **только после успешного коммита**. Если выдача откатилась (например, нарушено правило), сообщения не будет. Обычный `@EventListener` сработал бы сразу, до коммита, и другие увидели бы выдачу, которой нет.
- **В сообщении нет HTML**, это только сигнал. Браузер сам перечитывает таблицу обычным запросом — с проверкой прав и актуальными данными.

**Проверка:** открыть `/loans` в двух вкладках (или в двух браузерах под двумя библиотекарями), выдать книгу в одной — во второй таблица обновится сама.

---

## 11. Доп. задание. Личные уведомления читателю

### Задача

Каждый день найти выдачи, срок которых наступает **через 2 дня**, и отправить напоминание **только владельцу** выдачи. На всех страницах читателя показывается всплывающее окно.

### Как сделано (`service/DueSoonNotifier.java`)

```java
@Scheduled(cron = "${app.notifications.due-soon-cron}")       // по умолчанию 0 0 9 * * * — в 9:00
public int notifyDueSoon() {
    LocalDate dueOn = LocalDate.now(clock).plusDays(DAYS_BEFORE_DUE);   // сегодня + 2
    for (Loan loan : library.loansDueOn(dueOn)) {
        var user = users.findByReaderCardNumber(loan.getReader().getCardNumber());
        if (user.isEmpty()) continue;                         // у читателя может не быть учётной записи
        messaging.convertAndSendToUser(user.get().getUsername(), QUEUE,  // QUEUE = "/queue/notifications"
                new Notification(text, isbn, dueOn));
    }
}
```

- `@Scheduled(cron = ...)` — планировщик из ЛР 7 запускает метод по расписанию.
- `convertAndSendToUser(username, "/queue/notifications", ...)` — Spring превращает адрес в личный для конкретного пользователя. Браузер подписывается на `/user/queue/notifications`, и брокер доставляет сообщение **только WebSocket-сессиям этого пользователя**. Другой читатель его не получит.
- В браузере (`app.js`) сообщение показывается через `toast(...)`. Текст вставляется через `textContent`, а не `innerHTML`, поэтому HTML внутри текста не выполнится (защита от XSS).

**Если читателя не было онлайн**, WebSocket-сообщение до него не дойдёт. Поэтому `PageModelAdvice.dueSoon` при открытии **любой** страницы читателя ещё раз проверяет его выдачи со сроком в ближайшие 2 дня и выводит напоминания в подвал.

**Нужно дальше:** этот же личный канал в ЛР 10 используется для уведомления о закреплении брони.

---

## 12. Путь одного запроса через всю систему

Библиотекарь нажимает «Возврат» на странице `/loans`:

```
1. Браузер (HTMX)   POST /loans/17/return
                    Cookie: JSESSIONID=...   X-CSRF-TOKEN: ...   HX-Request: true
2. Spring Security  /api/** ? нет → веб-цепочка (@Order 2)
                    сессия → пользователь librarian, роль LIBRARIAN
                    CSRF-токен верный? да
                    /loans/** требует LIBRARIAN/ADMIN → пропустить
3. Контроллер       LoansPageController.returnBook(17)
4. Сервис           LibraryService.returnBook(...)  @Transactional  @PreAuthorize(STAFF)
                    → UPDATE loans SET returned_on = ... WHERE id = 17
                    → publishEvent(LoanEvent RETURNED)
                    → COMMIT
5. После коммита    LoanEventNotifier → /topic/loans → все открытые страницы выдач
6. Ответ            фрагмент loans/list :: table + <div id="loan-message" hx-swap-oob>
7. Браузер          HTMX заменяет таблицу и сообщение «Книга возвращена»
```

---

## 13. Тесты

`mvn clean verify` → **283 теста, 0 падений**; покрытие строк 86,1 % (порог 60 %).

Новые тесты ЛР 8 — в `src/test/java/kg/course/library/web/`:

**`WebPagesIntegrationTest`** — страницы, формы, HTMX:
- каталог анониму: 10 книг, без кнопок персонала; параметры поиска в ссылках страниц; поиск по названию и автору;
- карточка книги и учёт просмотра; неизвестная книга — 404;
- HTMX-запрос получает только фрагмент таблицы;
- удаление через `hx-delete`: строка исчезает; с активной выдачей — строка с ошибкой; без CSRF или от читателя — 403;
- форма: доступна только персоналу; ошибки под полями, значения сохраняются; успех — редирект и flash один раз; дубль ISBN; правка; конфликт версий с предложением обновить страницу; экземпляров меньше выданных;
- выдачи: только персоналу, просрочка отмечена; выдача — новая строка и сообщение out-of-band; нарушение правила — ошибка над формой, выдачи нет; возврат убирает строку;
- «Мои книги» показывают выдачи своего билета; напоминание при открытии страницы.

**`WebSecurityIntegrationTest`** — вход и права:
- `/login` открыт и содержит CSRF-поле; защищённая страница без входа → редирект на `/login`;
- вход через форму → редирект в каталог, сессия сохраняется; неверный пароль → `/login?error`;
- HTMX-запрос без сессии не запоминается как адрес возврата;
- читатель на чужой странице → 403, меню соответствует роли; меню персонала;
- выход требует CSRF; API-цепочка не использует веб-сессию.

**`WebSocketIntegrationTest`** — настоящий STOMP-клиент:
- выдача и возврат приходят подписчику после коммита (откатившаяся выдача не приходит);
- напоминание о сроке получает только владелец выдачи;
- читатель не может подписаться на `/topic/loans`;
- анонимное подключение к `/ws` отклоняется.

---

## 14. План показа на 7–10 минут

1. Запустить БД и приложение (`docker compose up -d`, затем IDEA или `mvn spring-boot:run`), открыть `http://localhost:8080/books`.
2. **Без входа:** каталог, поиск при вводе (F12 → Network: один запрос, в ответе только `<div id="books-table">`), страницы, карточка книги. Кнопок «Добавить» и «Удалить» нет.
3. Открыть `http://localhost:8080/loans` → редирект на `/login`.
4. **Войти читателем:** в меню «Мои книги», нет «Выдачи». Ручной заход на `/loans` → страница 403.
5. **Войти библиотекарем** (в другом браузере или режиме инкогнито):
   - «Добавить книгу»: отправить пустую форму → ошибки под полями; заполнить → редирект на карточку и сообщение; F5 → сообщения нет.
   - Открыть правку книги в двух вкладках, сохранить в одной, потом в другой → сообщение о конфликте версий.
   - Удалить книгу без выдач → подтверждение, строка исчезла.
6. **Выдачи:** открыть `/loans` в двух вкладках. Выдать книгу в одной — во второй таблица обновилась сама. Выдать читателю сверх лимита → ошибка над формой, введённые данные остались. Возврат.
7. Показать в коде: `SecurityConfig` (две цепочки, `@Order`), `CatalogPageController.list` (`HX-Request`), `LoanEventNotifier` (`AFTER_COMMIT`).
8. Запустить тесты `web/*` в IDEA — зелёные.

---

## 15. Вопросы преподавателя и ответы

**Чем Thymeleaf отличается от React?**
Thymeleaf собирает HTML на сервере, браузер получает готовую страницу. React собирает страницу в браузере из JSON. У нас серверный рендеринг плюс HTMX для частичных обновлений, приложение одно.

**Почему страницы не используют REST API?**
Так требует методичка, и так проще: контроллер страниц в том же приложении и вызывает сервис напрямую, без лишнего HTTP-запроса, сериализации JSON и токена. Бизнес-логика всё равно одна — в `LibraryService`.

**Что такое `th:fragment` и `th:replace`?**
`th:fragment` объявляет именованный кусок шаблона, `th:replace` вставляет его вместо тега. Так шапка и меню описаны один раз в `layout.html`.

**Как меню зависит от роли?**
`sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')"` — тег выводится только при нужной роли. Проверка на сервере: недоступного пункта нет в HTML. А прямой заход на адрес блокирует Spring Security (страница 403).

**Что такое PRG и зачем?**
Post/Redirect/Get: после успешного `POST` сервер отвечает редиректом, браузер делает `GET`. Тогда F5 не отправит форму повторно и книга не добавится дважды.

**Что такое flash-атрибут?**
Значение, которое переживает ровно один редирект: кладётся в сессию, показывается на следующей странице и удаляется. Поэтому «Книга добавлена» видно один раз.

**Зачем `BindingResult` сразу после `@Valid`?**
Тогда ошибки валидации передаются в метод, и мы показываем форму с ошибками. Без него Spring бросил бы исключение и пользователь увидел бы страницу ошибки.

**Почему введённые значения не пропадают после ошибки?**
`th:field` подставляет в `value` текущее значение объекта формы, а объект пришёл из запроса с тем, что ввёл пользователь.

**Как ловится конфликт версий?**
Версия идёт скрытым полем. Hibernate делает `UPDATE ... WHERE isbn=? AND version=?`; если запись уже изменили, обновлено 0 строк, и бросается `ObjectOptimisticLockingFailureException`. Контроллер показывает на форме «Книгу уже изменил другой пользователь, обновите страницу».

**Как сервер понимает, что запрос от HTMX?**
По заголовку `HX-Request: true`. Есть — возвращаем фрагмент `books/list :: table`, нет — всю страницу.

**Зачем две цепочки безопасности?**
У API и веба разные способы входа (JWT и форма с сессией), разная реакция на отказ (401/403 JSON и редирект/страница 403) и разное отношение к CSRF. Первая цепочка с `securityMatcher("/api/**")` и `@Order(1)` забирает API, остальное идёт во вторую.

**Что такое CSRF и почему в API он выключен?**
Атака, при которой чужой сайт отправляет запрос от имени вошедшего пользователя: браузер сам прикладывает cookie сессии. Защита — секретный токен в каждом изменяющем запросе. В API вход по JWT в заголовке, браузер сам его не отправит, поэтому атака невозможна.

**Как HTMX отправляет CSRF-токен?**
На `<body>` стоит `hx-headers` с JSON `{"X-CSRF-TOKEN": "..."}`. Атрибуты HTMX наследуются, поэтому заголовок уходит со всеми запросами страницы.

**Чем WebSocket отличается от HTTP?**
HTTP — запрос-ответ, сервер сам писать не может. WebSocket — постоянное двустороннее соединение, сервер присылает сообщения когда нужно.

**Что такое STOMP и брокер?**
STOMP — протокол поверх WebSocket с адресами и подписками. Брокер хранит подписки и рассылает сообщения: отправили в `/topic/loans` — получили все подписчики.

**Почему `@TransactionalEventListener(AFTER_COMMIT)`, а не сразу отправить из сервиса?**
Чтобы оповещать только о том, что реально записалось в БД. Если транзакция откатится, сообщения не будет. И сервис не зависит от WebSocket — он только публикует событие.

**Как сделать, чтобы уведомление получил только владелец выдачи?**
`convertAndSendToUser(username, "/queue/notifications", ...)`. Spring направляет его только в WebSocket-сессии этого пользователя. А подписаться на `/user/queue/notifications` разрешено только роли READER.

**Что будет, если читатель был не в сети в момент рассылки?**
WebSocket-сообщение не сохраняется. Поэтому при открытии любой страницы `PageModelAdvice.dueSoon` ещё раз находит его выдачи со сроком в ближайшие 2 дня и показывает напоминание.

**Откуда берётся HTMX — из интернета?**
Нет, из WebJar-зависимости в `pom.xml`. Приложение само отдаёт файл по `/webjars/htmx.org/dist/htmx.min.js`, страница работает без интернета.

---

## 16. Словарь терминов

| Термин | Простыми словами |
|---|---|
| Серверный рендеринг | HTML собирает сервер, браузер только показывает |
| Шаблон | HTML-файл с местами для данных (`th:*`) |
| Фрагмент | именованный кусок шаблона, который можно вставить или отдать отдельно |
| `Model` | «коробка с данными» от контроллера к шаблону |
| Data binding | Spring раскладывает поля формы по полям Java-объекта |
| PRG | после POST — редирект, потом GET; F5 не дублирует действие |
| Flash-атрибут | данные, которые живут один редирект |
| Оптимистическая блокировка | `@Version`: при записи проверяется, что запись не менял кто-то другой |
| AJAX | запрос из JavaScript без перезагрузки страницы |
| HTMX | библиотека: AJAX и вставка HTML через атрибуты `hx-*` |
| Сессия | данные о вошедшем пользователе на сервере, браузер хранит только cookie `JSESSIONID` |
| CSRF | атака чужим сайтом от имени пользователя; защита — секретный токен |
| `SecurityFilterChain` | набор фильтров и правил доступа Spring Security для группы адресов |
| WebSocket | постоянное двустороннее соединение браузера с сервером |
| STOMP | протокол сообщений поверх WebSocket: адреса, подписки |
| Брокер | раздаёт сообщения подписчикам адреса |
| `@TransactionalEventListener` | слушатель события, который срабатывает в нужной фазе транзакции (например, после коммита) |
| XSS | внедрение чужого HTML/JS в страницу; защита — выводить текст как текст (`th:text`, `textContent`) |
