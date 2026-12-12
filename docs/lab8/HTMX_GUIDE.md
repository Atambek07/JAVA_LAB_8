# Веб-интерфейс библиотеки: Thymeleaf + HTMX с нуля

Это полный разбор веб-части проекта для тех, кто раньше не видел HTMX. Сначала теория (как работает веб, Thymeleaf, HTMX), потом разбор каждого места в проекте, где используется HTMX: что происходит по шагам, какие HTTP-запросы уходят и что приходит в ответ. В конце: как проверить руками, сравнение с React и вопросы для защиты.

Веб-интерфейс сделан в ЛР 8, в ЛР 10 к нему добавились бронирование, штрафы и журнал. Код в примерах взят из ЛР 10. В ЛР 8 всё устроено так же, только нет кнопки «Отметить оплату» штрафа и страницы журнала. Все пути указаны относительно папки `library/`.

## Содержание

1. [Как вообще работает сайт](#1-как-вообще-работает-сайт)
2. [Два способа делать веб-интерфейс](#2-два-способа-делать-веб-интерфейс)
3. [Thymeleaf: как сервер собирает HTML](#3-thymeleaf-как-сервер-собирает-html)
4. [Контроллер страниц: @Controller против @RestController](#4-контроллер-страниц-controller-против-restcontroller)
5. [HTMX: теория](#5-htmx-теория)
6. [Все атрибуты HTMX, которые есть в проекте](#6-все-атрибуты-htmx-которые-есть-в-проекте)
7. [Разбор 1. Поиск в каталоге при вводе](#7-разбор-1-поиск-в-каталоге-при-вводе)
8. [Разбор 2. Пагинация без перезагрузки](#8-разбор-2-пагинация-без-перезагрузки)
9. [Разбор 3. Удаление книги](#9-разбор-3-удаление-книги)
10. [Разбор 4. Выдача, возврат и штрафы: out-of-band](#10-разбор-4-выдача-возврат-и-штрафы-out-of-band)
11. [CSRF: зачем токен и как HTMX его отправляет](#11-csrf-зачем-токен-и-как-htmx-его-отправляет)
12. [Ошибки и истёкшая сессия: события HTMX](#12-ошибки-и-истёкшая-сессия-события-htmx)
13. [WebSocket + HTMX: таблица обновляется у всех](#13-websocket--htmx-таблица-обновляется-у-всех)
14. [Работает и без JavaScript](#14-работает-и-без-javascript)
15. [Как HTMX подключён к проекту](#15-как-htmx-подключён-к-проекту)
16. [Как проверить руками и какими тестами покрыто](#16-как-проверить-руками-и-какими-тестами-покрыто)
17. [HTMX или React: сравнение](#17-htmx-или-react-сравнение)
18. [Вопросы на защите и ответы](#18-вопросы-на-защите-и-ответы)
19. [Шпаргалка на одну страницу](#19-шпаргалка-на-одну-страницу)

---

## 1. Как вообще работает сайт

У любого сайта есть две стороны:

- **Браузер (клиент).** Умеет отправлять HTTP-запросы и показывать HTML.
- **Сервер.** У нас это Spring Boot-приложение. Принимает запрос и возвращает ответ.

Один «шаг» сайта выглядит так:

```
Браузер                                   Сервер (Spring Boot)
   │  GET /books HTTP/1.1                     │
   │ ───────────────────────────────────────► │  находит метод контроллера,
   │                                          │  берёт книги из БД,
   │  HTTP/1.1 200 OK                         │  собирает HTML
   │  Content-Type: text/html                 │
   │  <html> ... таблица книг ... </html>     │
   │ ◄─────────────────────────────────────── │
   │                                          │
 показывает страницу
```

**HTTP-запрос** состоит из метода (`GET` прочитать, `POST` создать или выполнить действие, `PUT` изменить, `DELETE` удалить), адреса (`/books?title=Война`), заголовков (служебная информация, например `Cookie`, `HX-Request`) и иногда тела (данные формы или JSON).

**HTTP-ответ** состоит из кода (`200` успешно, `302` перенаправление, `403` нет прав, `404` не найдено, `500` ошибка сервера), заголовков (`Content-Type` говорит, что внутри: HTML, JSON, картинка) и тела.

Классический сайт без JavaScript умеет отправлять запросы только двумя способами:
1. переход по ссылке `<a href="...">` (всегда `GET`);
2. отправка формы `<form method="get|post">`.

И в обоих случаях браузер **выбрасывает текущую страницу и рисует новую целиком**. Именно это ограничение снимает HTMX.

---

## 2. Два способа делать веб-интерфейс

### Способ 1. Сервер присылает готовый HTML (server-side rendering)

Сервер сам собирает HTML-страницу с данными и отправляет её. Браузер только показывает. Так работают Thymeleaf (Java), Django (Python), Rails (Ruby), PHP.

- **Плюсы:** вся логика в одном месте (на сервере), безопасность и права проверяются там же, JavaScript почти не нужен, одно приложение.
- **Минус (без HTMX):** любое действие перезагружает всю страницу.

### Способ 2. Сервер присылает только данные (SPA: React, Vue, Angular)

Браузер один раз загружает большое JavaScript-приложение. Потом это приложение само запрашивает у сервера **JSON** (`[{"isbn": "...", "title": "..."}]`) и само строит из него HTML прямо в браузере.

- **Плюсы:** очень гибкий интерфейс, подходит для сложных приложений (редакторы, карты, мессенджеры).
- **Минусы:** фактически два приложения (фронт и бэк), нужна сборка (npm, Vite), вход по токену на клиенте, CORS, логику отображения пишут на JavaScript/TypeScript.

### Где здесь HTMX

HTMX — это **способ 1 без его минуса**. Сервер по-прежнему присылает HTML (не JSON), но не всю страницу, а **кусочек**, и HTMX вставляет этот кусочек в нужное место. Страница не перезагружается, при этом своего JavaScript почти нет.

```
Обычный сайт:   клик → сервер → ВСЯ страница HTML  → браузер перерисовывает всё
React (SPA):    клик → сервер → JSON              → JavaScript строит HTML сам
HTMX:           клик → сервер → КУСОК HTML        → HTMX вставляет его в нужное место
```

В проекте есть оба входа: REST API `/api/**` с JSON и JWT (ЛР 3–7, для Postman, Swagger и любых внешних клиентов) и веб-страницы `/books`, `/loans`, `/me/loans` и т. д. на Thymeleaf + HTMX (ЛР 8). Страницы ходят **не в REST API, а напрямую в сервисный слой** (`LibraryService`, `ReservationService` и т. д.), так требует методичка ЛР 8.

---

## 3. Thymeleaf: как сервер собирает HTML

**Thymeleaf** — шаблонизатор. Шаблон — обычный HTML-файл с дополнительными атрибутами `th:*`. Сервер подставляет в него данные и получает готовый HTML. Шаблоны лежат в `src/main/resources/templates/`.

Пример из `templates/books/list.html` (упрощено):

```html
<tr th:each="r : ${rows}">
    <td><a th:href="@{/books/{isbn}(isbn=${r.book.isbn.value})}" th:text="${r.book.title}">Название</a></td>
    <td th:text="${r.authors}">Авторы</td>
    <td th:text="${r.book.year}">2020</td>
</tr>
```

| Конструкция | Что делает | Аналог в Java |
|---|---|---|
| `${rows}` | берёт значение `rows` из `Model`, которую заполнил контроллер | `model.get("rows")` |
| `th:each="r : ${rows}"` | повторяет тег для каждого элемента списка | `for (var r : rows)` |
| `th:text="${r.book.title}"` | заменяет текст внутри тега | `r.book().getTitle()` |
| `th:if` / `th:unless` | выводит тег, только если условие истинно / ложно | `if` |
| `th:href="@{/books/{isbn}(isbn=...)}"` | собирает ссылку, подставляет параметры и кодирует их | `"/books/" + isbn` |
| `th:classappend="${r.overdue} ? 'overdue'"` | добавляет CSS-класс по условию | тернарный оператор |
| `th:fragment="table"` | даёт имя куску шаблона, чтобы отдать его отдельно | — |
| `th:replace="~{fragments/layout :: header}"` | вставляет кусок из другого шаблона (общая шапка) | вызов метода |
| `sec:authorize="hasRole('READER')"` | выводит тег, только если у пользователя есть роль | `@PreAuthorize` |

Текст внутри тегов («Название», «2020») — заглушка. Её видно, если открыть файл в браузере как обычный HTML, а Thymeleaf её заменяет.

### Фрагменты: самое важное для HTMX

В `books/list.html` таблица обёрнута так:

```html
<div id="books-table" th:fragment="table">
    ... таблица и кнопки страниц ...
</div>
```

`th:fragment="table"` значит: этот `<div>` можно отрендерить **отдельно от всей страницы**. Если контроллер вернёт имя шаблона `"books/list"`, получится вся страница. Если вернёт `"books/list :: table"`, получится только этот `<div>` с таблицей, без шапки, меню и подвала. Синтаксис: `файл :: имя_фрагмента`.

Именно так сервер отдаёт HTMX «кусок HTML».

### Общий макет

`templates/fragments/layout.html` содержит общие для всех страниц куски: `head` (стили, скрипты HTMX и STOMP), `header` (меню с пунктами по ролям, имя пользователя, кнопка «Выйти»), `footer` (подвал и контейнер всплывающих уведомлений). Каждая страница подключает их через `th:replace`, поэтому меню описано один раз.

---

## 4. Контроллер страниц: @Controller против @RestController

В проекте два вида контроллеров:

| | `@RestController` (API) | `@Controller` (страницы) |
|---|---|---|
| Пример | `BookController` → `/api/books` | `CatalogPageController` → `/books` |
| Метод возвращает | объект (`BookResponse`) → Spring превращает в **JSON** | строку: **имя шаблона** (`"books/list"`) |
| Данные для ответа | возвращаемый объект | кладутся в `Model` |
| Вход | JWT в заголовке `Authorization: Bearer ...` | форма `/login`, сессия (cookie `JSESSIONID`) |
| CSRF | выключен (браузер сам токен в заголовок не кладёт) | включён |

Метод каталога из `src/main/java/kg/course/library/web/CatalogPageController.java`:

```java
@GetMapping("/books")
public String list(@RequestParam(required = false) String title,          // ?title=...
                   @RequestParam(required = false) String author,         // ?author=...
                   @RequestParam(defaultValue = "0") int page,            // ?page=... (с нуля)
                   @RequestHeader(value = "HX-Request", required = false) String htmx, // есть ли заголовок HTMX
                   Model model) {
    Page<Book> books = library.searchCatalog(title, author,
            PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("title")));  // 10 книг, по названию
    model.addAttribute("rows", books.getContent().stream().map(this::row).toList());
    model.addAttribute("page", books);
    model.addAttribute("title", title == null ? "" : title);
    model.addAttribute("author", author == null ? "" : author);
    return htmx != null ? "books/list :: table" : "books/list";
}
```

Построчно:
- `@RequestParam(required = false)` — параметр из адреса, может отсутствовать.
- `@RequestHeader(value = "HX-Request", required = false)` — заголовок `HX-Request`. **HTMX добавляет его к каждому своему запросу** со значением `true`. Обычный переход по ссылке его не содержит, тогда переменная `htmx` равна `null`.
- `library.searchCatalog(...)` — сервисный слой, тот же, что использует REST API. Логика поиска одна на оба интерфейса.
- `model.addAttribute(...)` — кладём данные, которые шаблон достанет через `${rows}`, `${page}`, `${title}`.
- Последняя строка — **главная для HTMX**: запрос от HTMX получает только фрагмент таблицы, обычный запрос получает всю страницу. **Адрес один и тот же — `/books`.**

---

## 5. HTMX: теория

### Что это

HTMX — JavaScript-библиотека (в проекте версия 2.0.11). Её подключают одной строкой `<script>`, и после этого любой HTML-элемент получает новые возможности через атрибуты `hx-*`. **Писать JavaScript не нужно: поведение описывается атрибутами в HTML.**

### Идея: четыре вопроса

Обычный HTML разрешает делать запрос только ссылке и форме, только по клику или отправке, и всегда заменяет всю страницу. HTMX снимает эти ограничения. Любой атрибут `hx-*` отвечает на один из вопросов:

| Вопрос | Атрибут | Пример |
|---|---|---|
| **Какой** запрос и **куда**? | `hx-get`, `hx-post`, `hx-put`, `hx-delete` | `hx-get="/books"` |
| **Когда** его отправить? | `hx-trigger` | `hx-trigger="keyup changed delay:300ms"` |
| **Куда** вставить ответ? | `hx-target` | `hx-target="#books-table"` |
| **Как** вставить? | `hx-swap` | `hx-swap="outerHTML"` |

Если научиться читать эти четыре атрибута, понятен весь HTMX в проекте.

### Жизненный цикл одного запроса HTMX

1. **Событие.** Пользователь что-то сделал (нажал клавишу, кликнул). HTMX проверяет `hx-trigger` элемента.
2. **Сбор данных.** HTMX собирает значения: самого элемента (если у него есть `name`), полей формы (для не-GET запросов), полей из `hx-include`.
3. **Запрос.** HTMX отправляет AJAX-запрос (через `XMLHttpRequest`, без перезагрузки страницы) и добавляет заголовки: `HX-Request: true`, `HX-Current-URL` (текущий адрес страницы), `HX-Target` (id цели), `HX-Trigger` (id элемента, если он есть) и заголовки из `hx-headers`.
4. **Ответ.** Сервер возвращает **HTML** (не JSON).
5. **Вставка (swap).** Если код ответа 2xx, HTMX вставляет HTML в `hx-target` способом из `hx-swap`. Если 4xx/5xx — **по умолчанию ничего не вставляет** (см. раздел 12).
6. **Обработка нового HTML.** HTMX просматривает вставленный кусок и «оживляет» в нём атрибуты `hx-*`. Поэтому кнопки «Удалить» в новой таблице тоже работают.

### Значения по умолчанию

Если атрибут не указан:
- `hx-trigger`: для `<input>`, `<select>`, `<textarea>` — `change`; для `<form>` — `submit`; для остальных — `click`.
- `hx-target`: сам элемент, который отправил запрос.
- `hx-swap`: `innerHTML` (заменить содержимое цели).

### Наследование

Атрибуты HTMX **наследуются** вниз по дереву: `hx-headers` на `<body>` действует на все элементы страницы. Так в проекте CSRF-токен прописан один раз (раздел 11).

---

## 6. Все атрибуты HTMX, которые есть в проекте

| Атрибут | Значение | Где в проекте |
|---|---|---|
| `hx-get="URL"` | при срабатывании отправить `GET` на URL | поиск, пагинация (`books/list.html`) |
| `hx-post="URL"` | отправить `POST` | выдача, возврат, оплата штрафа (`loans/list.html`) |
| `hx-delete="URL"` | отправить `DELETE` | удаление книги (`books/list.html`) |
| `hx-trigger="..."` | когда отправлять: имя события + модификаторы | поиск при вводе |
| `hx-target="CSS-селектор"` | куда вставить ответ: `#id`, `closest tr` (ближайший родитель `<tr>`) | везде |
| `hx-swap="outerHTML"` | заменить **сам** элемент-цель целиком, а не только его содержимое | везде |
| `hx-include="#search"` | добавить к запросу значения полей из другого элемента | поиск (оба поля формы) |
| `hx-push-url="true"` | записать адрес запроса в адресную строку браузера | поиск, пагинация |
| `hx-confirm="текст"` | перед запросом показать окно «ОК / Отмена» | удаление книги, оплата штрафа |
| `hx-headers='{"X":"Y"}'` | добавить заголовки к запросам | `<body>` всех страниц (CSRF) |
| `hx-swap-oob="true"` | этот кусок ответа вставить не в цель, а в элемент с тем же `id` | сообщение над формой выдачи |

Варианты `hx-swap`, чтобы понять разницу:

| Значение | Что получится из `<div id="t">старое</div>` при ответе `<div id="t">новое</div>` |
|---|---|
| `innerHTML` (по умолчанию) | `<div id="t"><div id="t">новое</div></div>` — вложенный дубль |
| `outerHTML` | `<div id="t">новое</div>` — элемент заменён целиком |
| `beforeend` | ответ добавлен в конец содержимого |
| `delete` | цель удаляется, ответ игнорируется |

Фрагмент `books/list :: table` сам начинается с `<div id="books-table">`, поэтому в проекте везде `outerHTML`: старый `div` заменяется новым, без вложенного дубля.

---

## 7. Разбор 1. Поиск в каталоге при вводе

### Код (`templates/books/list.html`)

```html
<form id="search" class="search" th:action="@{/books}" method="get">
    <input type="search" name="title" placeholder="Название" th:value="${title}"
           th:hx-get="@{/books}"
           hx-trigger="keyup changed delay:300ms, input changed delay:300ms, search"
           hx-target="#books-table"
           hx-swap="outerHTML"
           hx-include="#search"
           hx-push-url="true">
    <input type="search" name="author" ... те же атрибуты ...>
    <button type="submit" class="button">Найти</button>
</form>

<div id="books-table" th:fragment="table">
    ... таблица ...
</div>
```

### Атрибуты по одному

- `th:hx-get="@{/books}"` — Thymeleaf превращает это в `hx-get="/books"`. Приставка `th:` нужна только чтобы Thymeleaf правильно собрал адрес. В браузер уходит обычный `hx-get`.
- `hx-trigger="keyup changed delay:300ms, input changed delay:300ms, search"` — три триггера через запятую:
  - `keyup` — отпустили клавишу;
  - `input` — значение изменилось любым способом, в том числе вставкой из буфера и автозаполнением, когда `keyup` не возникает;
  - `changed` — модификатор: отправлять, **только если значение действительно поменялось** (стрелки, Shift и т. п. запрос не вызовут);
  - `delay:300ms` — модификатор **debounce**: ждать 300 мс после последнего нажатия. Если за это время нажали ещё одну клавишу, таймер начинается заново. Печатаешь «Война» — уходит **один** запрос, а не пять;
  - `search` — событие поля `type="search"`, когда его очищают крестиком.
- `hx-target="#books-table"` — ответ вставить в `<div id="books-table">`.
- `hx-swap="outerHTML"` — заменить этот `div` целиком.
- `hx-include="#search"` — к запросу добавить **все поля формы `#search`**. Без этого при вводе в «Название» ушло бы только `title`, и фильтр по автору потерялся бы. Поля формы HTMX сам добавляет только в не-GET запросы, поэтому для `GET` это указано явно.
- `hx-push-url="true"` — после ответа адресная строка станет `/books?title=Война&author=`. Можно обновить страницу (F5) или скопировать ссылку и получить тот же результат, кнопка «Назад» тоже работает.

### Что происходит по шагам

Пользователь печатает «Вой» в поле «Название».

**1.** Каждое нажатие перезапускает таймер на 300 мс. Через 300 мс после «й» HTMX отправляет:

```http
GET /books?title=Вой&author= HTTP/1.1
HX-Request: true
HX-Current-URL: http://localhost:8080/books
HX-Target: books-table
Cookie: JSESSIONID=...
```

**2.** Spring Security (веб-цепочка `webSecurityFilterChain`, `@Order(2)` в `config/SecurityConfig.java`) пропускает запрос: `GET /books` разрешён всем.

**3.** `CatalogPageController.list(...)` получает `title="Вой"`, `author=""`, `page=0`, `htmx="true"`. Вызывает `library.searchCatalog(...)`, тот делает SQL-запрос к PostgreSQL через Specifications (ЛР 5) и возвращает первые 10 книг.

**4.** Так как `htmx != null`, контроллер возвращает `"books/list :: table"`. Thymeleaf рендерит только фрагмент:

```http
HTTP/1.1 200 OK
Content-Type: text/html;charset=UTF-8

<div id="books-table">
    <table>
        <thead>...</thead>
        <tbody>
            <tr id="book-9785171183669"> ... Война и мир ... </tr>
        </tbody>
    </table>
</div>
```

Ни `<html>`, ни шапки, ни меню в ответе нет — только таблица.

**5.** HTMX находит на странице `#books-table` и заменяет его (`outerHTML`) пришедшим `div`.

**6.** HTMX меняет адресную строку на `/books?title=Вой&author=`.

**Итог:** поле ввода, курсор, шапка и прокрутка остались на месте, поменялась только таблица.

### Если открыть ту же ссылку напрямую

`http://localhost:8080/books?title=Вой` в новой вкладке — это обычный переход, заголовка `HX-Request` нет. Контроллер вернёт `"books/list"`, то есть всю страницу с уже заполненным полем (`th:value="${title}"`) и отфильтрованной таблицей. **Один адрес, два вида ответа.**

---

## 8. Разбор 2. Пагинация без перезагрузки

Внутри фрагмента `table` (`templates/books/list.html`):

```html
<a th:if="${page.hasNext()}" class="button small"
   th:href="@{/books(page=${page.number + 1},title=${title},author=${author})}"
   th:hx-get="@{/books(page=${page.number + 1},title=${title},author=${author})}"
   hx-target="#books-table" hx-swap="outerHTML" hx-push-url="true">Вперёд →</a>
```

- `th:href` и `th:hx-get` содержат **один и тот же адрес** с номером страницы **и параметрами поиска**. Поэтому при переходе на вторую страницу поиск не сбрасывается (требование задания 2 ЛР 8).
- У ссылки нет `hx-trigger`, значит по умолчанию `click`. HTMX перехватывает клик и отменяет обычный переход.
- Ответ — снова фрагмент `table`, в нём уже новые кнопки «Назад/Вперёд» с новыми номерами страниц. Сервер присылает и данные, и **элементы управления** для следующего шага. Это главный принцип HTMX: **состояние живёт в HTML от сервера, а не в JavaScript-переменных**.

Запрос:

```http
GET /books?page=1&title=Вой&author= HTTP/1.1
HX-Request: true
```

---

## 9. Разбор 3. Удаление книги

### Шаблон (кнопка в каждой строке таблицы)

```html
<th:block th:each="r : ${rows}">
<tr th:fragment="row" th:id="'book-' + ${r.book.isbn.value}">
    ...
    <td sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')" class="actions">
        <button class="button small danger"
                th:hx-delete="@{/books/{isbn}(isbn=${r.book.isbn.value})}"
                th:hx-confirm="'Удалить книгу «' + ${r.book.title} + '»?'"
                hx-target="closest tr"
                hx-swap="outerHTML">Удалить</button>
    </td>
</tr>
</th:block>
```

- `sec:authorize="hasAnyRole('LIBRARIAN','ADMIN')"` — читатель и гость **вообще не получат** эту кнопку в HTML. Это не скрытие через CSS: кнопки нет в ответе сервера.
- `hx-delete` — HTTP-метод `DELETE`. Обычный HTML отправлять `DELETE` не умеет, HTMX умеет.
- `hx-confirm` — перед запросом браузер покажет окно подтверждения (`window.confirm`). «Отмена» — запрос не уходит.
- `hx-target="closest tr"` — цель — **ближайшая строка таблицы вверх по дереву** от кнопки, то есть строка этой книги.
- Строка объявлена как `th:fragment="row"`, чтобы её можно было отрендерить отдельно (см. ошибку ниже). Цикл `th:each` вынесен в `th:block` снаружи, поэтому фрагмент — одна строка, а не весь цикл.

### Контроллер

```java
@DeleteMapping("/books/{isbn}")
public Object delete(@PathVariable String isbn, Model model) {
    Isbn id = new Isbn(isbn);
    try {
        library.removeBook(id);           // сервис удаляет книгу (+ запись в журнал, ЛР 10)
        covers.deleteFilesOf(id);         // удаляем файлы обложки (ЛР 7)
        return ResponseEntity.ok("");     // 200 и пустое тело
    } catch (IllegalStateException e) {   // у книги есть активные выдачи
        model.addAttribute("r", row(library.getBook(id)));
        model.addAttribute("rowError", e.getMessage());
        return "books/list :: row";       // та же строка + текст ошибки
    }
}
```

### Успех

```http
DELETE /books/978-5-17-118366-9 HTTP/1.1
HX-Request: true
X-CSRF-TOKEN: 4f1c...            ← из hx-headers на <body>, см. раздел 11

HTTP/1.1 200 OK
Content-Length: 0
```

HTMX заменяет `<tr>` (`outerHTML`) **пустотой** — строка исчезает со страницы.

### Ошибка (у книги есть выдачи)

Сервер возвращает `200` и HTML той же строки, где под названием появилась надпись `<div class="field-error">...</div>`. HTMX заменяет старую строку новой — пользователь видит причину прямо в таблице.

Почему `200`, а не `409`? HTMX по умолчанию **не вставляет** ответы с кодами 4xx/5xx. Бизнес-ошибка здесь — не сбой страницы, а сообщение пользователю, поэтому оно приходит как обычный HTML. В REST API (`DELETE /api/books/{isbn}`) та же ситуация отдаёт `409` с ProblemDetail: там клиент — программа, а не человек.

---

## 10. Разбор 4. Выдача, возврат и штрафы: out-of-band

Страница `/loans` (только LIBRARIAN и ADMIN), шаблон `templates/loans/list.html`, контроллер `web/LoansPageController.java`.

### Задача

После выдачи книги нужно обновить **два места**:
1. таблицу активных выдач;
2. сообщение **над формой** («Книга выдана…» или «Превышен лимит»).

При этом саму форму перерисовывать нельзя, иначе пропадут введённые номер билета и ISBN. А `hx-target` указывает только на одно место. Решение — **out-of-band swap** (вставка «вне очереди»).

### Шаблон

```html
<div id="loan-message"></div>                  <!-- 1. пустое место для сообщения -->

<form class="form" th:hx-post="@{/loans}" hx-target="#loans-table" hx-swap="outerHTML">
    <input type="text" name="cardNumber" required>
    <input type="text" name="isbn" required>
    <button type="submit">Выдать книгу</button>
</form>

<div id="loans-table" th:fragment="table">     <!-- 2. фрагмент, который вернёт сервер -->
    <div id="loan-message" hx-swap-oob="true" th:if="${error != null or notice != null}">
        <div class="alert error"   th:if="${error}"  th:text="${error}">Ошибка</div>
        <div class="alert success" th:if="${notice}" th:text="${notice}">Готово</div>
    </div>
    <table> ... строки выдач, у каждой кнопка «Возврат» ... </table>
    <!-- ЛР 10: таблица неоплаченных штрафов с кнопкой «Отметить оплату» -->
</div>
```

- `<form hx-post>` — у формы триггер по умолчанию `submit`. HTMX перехватывает отправку, собирает поля `cardNumber` и `isbn` и отправляет их `POST`-ом без перезагрузки.
- Внутри фрагмента `table` есть `<div id="loan-message" hx-swap-oob="true">`. Получив ответ, HTMX **сначала вынимает из него все элементы с `hx-swap-oob`** и ставит каждый на место элемента с таким же `id` на странице. Остальное вставляет в `hx-target` как обычно.

### Контроллер

```java
@PostMapping("/loans")
public String issue(@RequestParam String cardNumber, @RequestParam String isbn, Model model) {
    try {
        Loan loan = library.issueBook(cardNumber.trim(), new Isbn(isbn), LocalDate.now(clock));
        model.addAttribute("notice", "Книга «" + loan.getBook().getTitle() + "» выдана читателю ...");
    } catch (LibraryException | IllegalArgumentException e) {
        model.addAttribute("error", e.getMessage());   // лимит, просрочка, нет экземпляров, штрафы (ЛР 10)
    }
    addRows(model);                                    // свежий список активных выдач
    return TABLE;                                      // "loans/list :: table"
}
```

### По шагам: выдача, когда у читателя неоплаченный штраф (ЛР 10)

```http
POST /loans HTTP/1.1
HX-Request: true
X-CSRF-TOKEN: 4f1c...
Content-Type: application/x-www-form-urlencoded

cardNumber=R-00001&isbn=978-5-4461-0914-9
```

1. `issueBook` проверяет правила выдачи; шестое правило (ЛР 10) — нет неоплаченных штрафов. Бросается исключение.
2. Контроллер ловит его, кладёт текст в `error`, собирает таблицу.
3. Ответ:

```html
<div id="loans-table">
    <div id="loan-message" hx-swap-oob="true">
        <div class="alert error">У читателя R-00001 есть неоплаченные штрафы — выдача невозможна до оплаты</div>
    </div>
    <table> ... </table>
</div>
```

4. HTMX вынимает `#loan-message` и ставит его на место пустого `<div id="loan-message">` над формой. Остальное (`#loans-table`) заменяет таблицу.
5. Форма не тронута: номер билета и ISBN остались в полях, можно исправить и отправить снова.

Возврат (`hx-post="/loans/{id}/return"`) и «Отметить оплату» штрафа (`hx-post="/loans/fines/{id}/pay"` + `hx-confirm`, ЛР 10) работают точно так же: ответ — тот же фрагмент `table` с сообщением out-of-band.

---

## 11. CSRF: зачем токен и как HTMX его отправляет

### Что такое CSRF-атака

Веб-страницы используют вход через форму и **сессию**: после входа браузер хранит cookie `JSESSIONID` и **сам** прикладывает её к каждому запросу на наш сайт. Опасность в том, что злой сайт `evil.com` может содержать скрытую форму `<form action="http://наш-сайт/loans/5/return" method="post">` и отправить её от имени вошедшего библиотекаря: браузер приложит cookie, и сервер решит, что запрос от него. Это **Cross-Site Request Forgery** — подделка межсайтового запроса.

### Защита

Spring Security в веб-цепочке требует у каждого `POST`/`PUT`/`DELETE` **секретный токен**, который знает только наша страница (`evil.com` прочитать его не может). Нет токена или он неверный — `403`.

В API-цепочке (`/api/**`) CSRF выключен: там вход по JWT в заголовке `Authorization`, браузер сам его не прикладывает, такая атака невозможна.

### Как токен попадает в запросы HTMX

`web/PageModelAdvice.java` добавляет во все страницы атрибут:

```java
@ModelAttribute("csrfHeaders")
public String csrfHeaders(CsrfToken token) {
    return token == null ? null : "{\"" + token.getHeaderName() + "\": \"" + token.getToken() + "\"}";
}
```

Получается JSON-строка `{"X-CSRF-TOKEN": "4f1c..."}`. Каждая страница пишет её на `<body>`:

```html
<body th:hx-headers="${csrfHeaders}">
```

Благодаря **наследованию** атрибутов HTMX (раздел 5) этот заголовок уходит со **всеми** HTMX-запросами страницы: `hx-post`, `hx-delete`. Без этой строки удаление и выдача возвращали бы `403`.

Ещё токен лежит в `<meta name="_csrf">` в `layout.html`. Его берёт JavaScript STOMP-клиента при подключении к WebSocket (раздел 13). Обычные формы с `th:action` получают скрытое поле с токеном от Thymeleaf автоматически.

---

## 12. Ошибки и истёкшая сессия: события HTMX

HTMX сообщает о каждом шаге событиями браузера (`htmx:beforeRequest`, `htmx:beforeSwap`, `htmx:afterSwap`, `htmx:responseError` и др.). На них можно подписаться обычным JavaScript. В проекте это сделано в `src/main/resources/static/js/app.js` для двух случаев.

### Ответ 4xx/5xx

HTMX такой ответ **не вставляет**, и без обработки кнопка «молча» ничего бы не сделала. Поэтому:

```js
document.addEventListener('htmx:responseError', event => {
    const status = event.detail.xhr.status;
    toastBox();
    toast(status === 403 ? 'Нет прав или устарела страница — обновите её'
                         : 'Ошибка ' + status + ': операция не выполнена');
});
```

Пользователь видит всплывающее сообщение в углу.

### Истекла сессия

Сессия закончилась, а библиотекарь нажал «Возврат». Spring Security перенаправляет запрос на `/login`, и HTMX получил бы **страницу входа** и вставил бы её **внутрь таблицы**. Чтобы этого не было:

```js
document.addEventListener('htmx:beforeSwap', event => {
    if (event.detail.xhr.responseURL && new URL(event.detail.xhr.responseURL).pathname === '/login') {
        event.detail.shouldSwap = false;   // не вставлять
        location.href = '/login';          // перейти на страницу входа целиком
    }
});
```

Кроме того, в `SecurityConfig.webSecurityFilterChain` запросы с заголовком `HX-Request` не запоминаются как «куда вернуть после входа». Иначе после входа пользователь попал бы на голый фрагмент таблицы без макета.

---

## 13. WebSocket + HTMX: таблица обновляется у всех

Задание 7 ЛР 8: открыты две вкладки «Выдачи» (или работают два библиотекаря). Один выдал книгу — у второго таблица обновилась сама.

HTMX сам по себе работает по схеме «запрос → ответ» и не узнает, что кто-то **другой** что-то изменил. Для этого нужен **WebSocket** — постоянное соединение, по которому сервер сам присылает сообщения.

Цепочка:

```
Библиотекарь A: POST /loans (HTMX)
   → LibraryService.issueBook(...)
       → events.publishEvent(new LoanEvent(ISSUED, ...))        // событие Spring внутри транзакции
   → транзакция закоммичена
   → LoanEventNotifier: @TransactionalEventListener(phase = AFTER_COMMIT)
       → messaging.convertAndSend("/topic/loans", event)        // STOMP-сообщение всем подписчикам
Браузер библиотекаря B (static/js/app.js):
   client.subscribe('/topic/loans', () =>
       htmx.ajax('GET', '/loans/table', {target: '#loans-table', swap: 'outerHTML'}));
   → GET /loans/table (HX-Request: true) → фрагмент таблицы → вставлен
```

- `AFTER_COMMIT` — сообщение уходит **только после успешной записи в БД**. Если транзакция откатилась, никто не получит ложное «выдано».
- В сообщении WebSocket нет HTML, это просто сигнал «что-то поменялось». Браузер в ответ вызывает `htmx.ajax(...)` (тот же запрос, что сделал бы атрибут `hx-get`, только из JavaScript) и получает свежую таблицу обычным путём, с проверкой прав.
- `GET /loans/table` в `LoansPageController` всегда возвращает только фрагмент.

Личные уведомления читателя (доп. задание ЛР 8, закрепление брони в ЛР 10) идут в `/user/queue/notifications` и показываются всплывающим окном через `toast(...)`, без HTMX.

---

## 14. Работает и без JavaScript

Посмотрите ещё раз на поиск и пагинацию:

```html
<form id="search" th:action="@{/books}" method="get"> ... <button type="submit">Найти</button></form>
<a th:href="@{/books(page=...)}" th:hx-get="@{/books(page=...)}" ...>Вперёд →</a>
```

У формы есть обычные `action` и кнопка «Найти», у ссылок — обычный `href`. Если JavaScript выключен или HTMX не загрузился, всё работает как классический сайт: форма и ссылки делают обычный переход, а контроллер без заголовка `HX-Request` отдаёт всю страницу. С HTMX то же самое работает быстрее и без перезагрузки. Это называется **прогрессивное улучшение** (progressive enhancement).

---

## 15. Как HTMX подключён к проекту

Не через CDN из интернета, а как **WebJar** — JavaScript-библиотека, упакованная в обычную Maven-зависимость (`pom.xml`):

```xml
<dependency>
    <groupId>org.webjars.npm</groupId>
    <artifactId>htmx.org</artifactId>
    <version>2.0.11</version>
</dependency>
<dependency>
    <groupId>org.webjars</groupId>
    <artifactId>webjars-locator-lite</artifactId>   <!-- пути без номера версии -->
</dependency>
```

Spring Boot отдаёт файлы WebJar-ов по адресу `/webjars/...`. В `templates/fragments/layout.html`:

```html
<script th:src="@{/webjars/htmx.org/dist/htmx.min.js}" defer></script>
```

Плюсы: версия зафиксирована в `pom.xml`, страница работает без интернета, в Docker-образ библиотека попадает вместе с приложением. Путь `/webjars/**` открыт в веб-цепочке безопасности для всех.

Так же подключён STOMP-клиент (`org.webjars.npm:stomp__stompjs:7.3.0`). Своего JavaScript в проекте один файл — `static/js/app.js` (около 75 строк: WebSocket и обработка ошибок HTMX).

---

## 16. Как проверить руками и какими тестами покрыто

### В браузере (DevTools)

1. Запустить проект (`docker compose up --build` или из IDEA), открыть `http://localhost:8080/books`.
2. F12 → вкладка **Network** (Сеть) → фильтр **Fetch/XHR**.
3. Напечатать что-нибудь в поле «Название». Через 300 мс появится **один** запрос `books?title=...`.
4. Нажать на него:
   - **Headers** → Request Headers: `HX-Request: true`, `HX-Target: books-table`;
   - **Response**: только `<div id="books-table">...</div>`, без `<html>`.
5. Посмотреть адресную строку — в ней параметры поиска (`hx-push-url`).
6. Войти библиотекарем, удалить книгу без выдач: запрос `DELETE`, в заголовках `X-CSRF-TOKEN`, ответ пустой, строка исчезла.
7. Открыть `/loans` в двух вкладках, выдать книгу в одной — во второй таблица обновится сама (в Network второй вкладки появится `loans/table`). Во вкладке **WS** видны STOMP-кадры.

### Через curl: один адрес — два ответа

Полная страница (как обычный браузер):

```bash
curl -s 'http://localhost:8080/books?title=a' | head -5
```

Начинается с `<!DOCTYPE html>`.

Фрагмент (как HTMX):

```bash
curl -s -H 'HX-Request: true' 'http://localhost:8080/books?title=a' | head -5
```

Начинается сразу с `<div id="books-table">`.

### Тесты

`src/test/java/kg/course/library/web/WebPagesIntegrationTest.java` (MockMvc):

| Тест | Что проверяет |
|---|---|
| `htmxRequest_returnsOnlyTableFragment` | с `HX-Request` приходит только фрагмент таблицы |
| `searchParams_keptInPagerLinks` | параметры поиска сохраняются в ссылках страниц |
| `searchByTitleAndAuthorFragment` | поиск по названию и автору |
| `staff_seesDeleteButtonWithConfirm` | библиотекарь видит кнопку удаления с `hx-confirm` |
| `htmxDelete_removesBook_rowDisappears` | `hx-delete` удаляет книгу, ответ пустой |
| `htmxDelete_withActiveLoan_keepsRowWithError` | книгу с выдачей не удалить, строка с ошибкой |
| `delete_withoutCsrf_orAsReader_forbidden` | без CSRF-токена или от читателя — `403` |
| `htmxIssue_success_returnsTableWithNewRowAndOobNotice` | выдача: новая строка + сообщение out-of-band |
| `htmxIssue_businessRuleViolation_errorAboveForm_noLoan` | нарушение правила: ошибка над формой, выдачи нет |
| `htmxReturn_rowDisappears` | возврат убирает строку из таблицы |

`WebSecurityIntegrationTest` проверяет, что HTMX-запрос без входа на `/loans/table` перенаправляется на вход (`302`). `WebSocketIntegrationTest` проверяет рассылку в `/topic/loans` после выдачи.

---

## 17. HTMX или React: сравнение

| | Thymeleaf + HTMX (наш проект) | React |
|---|---|---|
| Где собирается HTML | на сервере (Java) | в браузере (JavaScript) |
| Что присылает сервер | HTML (страница или фрагмент) | JSON |
| Сколько приложений | одно Spring Boot | два: бэкенд + фронтенд (npm, Vite) |
| Свой JavaScript | один файл `app.js` (~75 строк) | весь интерфейс |
| Вход | форма `/login`, сессия, CSRF | JWT на клиенте, refresh-токен, CORS |
| Права в интерфейсе | `sec:authorize`: лишних кнопок нет в HTML | проверку ролей дублируют в JS |
| Логика отображения | в шаблонах рядом с сервисами | отдельно, на клиенте |
| Когда лучше | формы, таблицы, CRUD, админки — наш случай | сложный интерактив: редакторы, офлайн, мобильное приложение |

**Почему в проекте HTMX:** так требует методичка ЛР 8 (Thymeleaf + HTMX 2). И для библиотеки это рационально: интерфейс — таблицы, формы и кнопки; вся логика и проверка прав уже на сервере; второе приложение не нужно. При этом REST API `/api/**` никуда не делся: если понадобится React или мобильное приложение, оно подключится к нему без изменений бэкенда.

---

## 18. Вопросы на защите и ответы

**Что такое HTMX?**
JavaScript-библиотека, которая через атрибуты `hx-*` позволяет любому элементу отправить AJAX-запрос и вставить HTML из ответа в любую часть страницы. Свой JavaScript писать не нужно.

**Чем HTMX отличается от обычного AJAX/fetch?**
С `fetch` нужно самому написать код: поймать событие, отправить запрос, разобрать JSON, построить HTML, вставить его. В HTMX это описывается атрибутами, а сервер сразу присылает готовый HTML.

**Чем отличается от React?**
React строит HTML в браузере из JSON, HTMX вставляет готовый HTML с сервера. С HTMX интерфейс и логика остаются в одном Spring Boot-приложении.

**Как сервер понимает, что запрос от HTMX?**
HTMX добавляет заголовок `HX-Request: true`. `CatalogPageController.list` читает его через `@RequestHeader`: есть — возвращает `"books/list :: table"`, нет — `"books/list"`.

**Что такое `books/list :: table`?**
Фрагмент шаблона: из файла `templates/books/list.html` рендерится только элемент с `th:fragment="table"`.

**Что значит `hx-trigger="keyup changed delay:300ms"`?**
Отправить запрос, когда отпустили клавишу, только если значение изменилось, и только через 300 мс тишины после последнего нажатия (debounce). Так на слово уходит один запрос, а не по запросу на букву.

**Чем `outerHTML` отличается от `innerHTML`?**
`innerHTML` заменяет содержимое цели, `outerHTML` — саму цель целиком. Наш фрагмент сам начинается с `<div id="books-table">`, поэтому нужен `outerHTML`, иначе получится `div` внутри `div` с одинаковым `id`.

**Зачем `hx-include="#search"`?**
Чтобы при вводе в одно поле отправлялись оба (название и автор). В GET-запрос HTMX сам не добавляет остальные поля формы.

**Зачем `hx-push-url`?**
Чтобы адрес в браузере отражал поиск и страницу: работают F5, «Назад» и копирование ссылки.

**Как удаляется строка таблицы?**
`hx-delete` на кнопке, `hx-target="closest tr"`, `hx-swap="outerHTML"`. Сервер отвечает `200` с пустым телом, и строка заменяется пустотой.

**Почему ошибка удаления приходит с кодом 200?**
HTMX по умолчанию не вставляет ответы 4xx/5xx. Ошибка бизнес-правила — сообщение пользователю, поэтому сервер присылает строку с текстом ошибки как обычный HTML. В REST API та же ситуация — `409` с ProblemDetail.

**Что такое `hx-swap-oob`?**
Out-of-band swap: элемент ответа с этим атрибутом вставляется не в `hx-target`, а на место элемента с тем же `id`. Так одним ответом обновляются и таблица выдач, и сообщение над формой, а форма с введёнными данными остаётся.

**Как HTMX проходит CSRF-защиту?**
`PageModelAdvice` кладёт в модель JSON `{"X-CSRF-TOKEN": "..."}`, на `<body>` стоит `th:hx-headers="${csrfHeaders}"`. Атрибуты HTMX наследуются, поэтому заголовок уходит со всеми запросами страницы.

**Почему в API CSRF выключен, а в вебе включён?**
В вебе вход через сессию: браузер сам прикладывает cookie, и чужой сайт может отправить запрос от имени пользователя. В API JWT передаётся в заголовке `Authorization`, браузер сам его не добавит.

**Как таблица выдач обновляется у другого библиотекаря?**
Сервис публикует `LoanEvent`; `LoanEventNotifier` с `@TransactionalEventListener(AFTER_COMMIT)` после коммита отправляет сообщение в `/topic/loans`; STOMP-клиент в `app.js` получает его и вызывает `htmx.ajax('GET', '/loans/table', ...)`.

**Почему AFTER_COMMIT?**
Чтобы не сообщать о выдаче, которая потом откатится. Сообщение уходит только после успешной записи в БД.

**Что будет, если отключить JavaScript?**
Поиск и пагинация работают как обычный сайт: у формы есть `action` и кнопка «Найти», у ссылок — `href`. Контроллер без `HX-Request` отдаёт всю страницу.

**Кнопок «Удалить» не видно читателю — это только скрытие?**
Нет. `sec:authorize` убирает кнопку из HTML на сервере. А если отправить `DELETE /books/...` вручную, веб-цепочка Spring Security вернёт `403`: изменения `/books/**` доступны только LIBRARIAN и ADMIN.

**Откуда берётся HTMX, из интернета?**
Нет, из WebJar-зависимости `org.webjars.npm:htmx.org:2.0.11` в `pom.xml`. Приложение само отдаёт файл по `/webjars/htmx.org/dist/htmx.min.js`.

---

## 19. Шпаргалка на одну страницу

```
HTMX = атрибуты hx-* → AJAX-запрос → сервер отдаёт КУСОК HTML → HTMX вставляет его

Четыре вопроса:
  что и куда?    hx-get / hx-post / hx-delete = "/адрес"
  когда?         hx-trigger = "keyup changed delay:300ms"   (по умолчанию click / submit / change)
  куда вставить? hx-target  = "#id" | "closest tr"          (по умолчанию сам элемент)
  как вставить?  hx-swap    = "outerHTML"                   (по умолчанию innerHTML)

Дополнительно:
  hx-include="#search"   добавить поля другой формы
  hx-push-url="true"     обновить адресную строку
  hx-confirm="..."       спросить подтверждение
  hx-headers='{...}'     заголовки (CSRF на <body>, наследуется)
  hx-swap-oob="true"     вставить кусок ответа в элемент с тем же id

Сервер:
  @RequestHeader("HX-Request") есть  → "books/list :: table"   (фрагмент)
  нет                                → "books/list"            (вся страница)

Где в проекте:
  поиск, пагинация, удаление    templates/books/list.html + web/CatalogPageController.java
  выдача, возврат, штрафы       templates/loans/list.html + web/LoansPageController.java
  CSRF для HTMX                 web/PageModelAdvice.java (csrfHeaders) + <body th:hx-headers>
  подключение HTMX              templates/fragments/layout.html, pom.xml (WebJar)
  ошибки, WebSocket             static/js/app.js, service/LoanEventNotifier.java
  безопасность веба             config/SecurityConfig.java (webSecurityFilterChain, @Order(2))
```
