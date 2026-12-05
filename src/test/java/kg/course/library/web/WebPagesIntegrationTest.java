package kg.course.library.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ЛР 8, задания 2–4, 6: страницы веб-интерфейса на PostgreSQL (Testcontainers), рендер Thymeleaf
 * через MockMvc. Пользователь задаётся постпроцессором {@code user()} — как после входа через форму.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WebPagesIntegrationTest {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    static final RequestPostProcessor LIBRARIAN = user("lib").roles("LIBRARIAN");
    static final RequestPostProcessor READER = user("reader").roles("READER");

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JdbcTemplate jdbc;

    /** 12 дополнительных книг «Тестовая книга NN» автора «Тестов Автор» — чтобы было 2 страницы по 10. */
    @BeforeEach
    void addBooks() {
        jdbc.update("INSERT INTO authors (name) VALUES ('Тестов Автор') ON CONFLICT DO NOTHING");
        for (int i = 10; i < 22; i++) {
            String isbn = "97899000000" + i;
            jdbc.update("INSERT INTO books (isbn, title, year, copies, version) VALUES (?, ?, 2020, 1, 0)",
                    isbn, "Тестовая книга " + i);
            jdbc.update("INSERT INTO book_authors (book_isbn, author_id) SELECT ?, id FROM authors WHERE name = 'Тестов Автор'", isbn);
        }
    }

    @AfterEach
    void removeBooks() {
        jdbc.update("DELETE FROM users WHERE username = 'web-reader'");
        jdbc.update("DELETE FROM loans WHERE book_isbn LIKE '978990%'");
        jdbc.update("DELETE FROM book_authors WHERE book_isbn LIKE '978990%'");
        jdbc.update("DELETE FROM books WHERE isbn LIKE '978990%'");
    }

    // ------------------------------------------------------------------
    // Задание 2: каталог и карточка
    // ------------------------------------------------------------------

    @Test
    void catalog_anonymous_firstPageOf10_noStaffButtons() throws Exception {
        String html = mockMvc.perform(get("/books"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<h1>Каталог</h1>").contains("Страница 1 из 2")
                .doesNotContain("Добавить книгу").doesNotContain("hx-delete");
        assertThat(html.split("<tr id=\"book-").length - 1).isEqualTo(10);
    }

    @Test
    void searchParams_keptInPagerLinks() throws Exception {
        mockMvc.perform(get("/books").param("author", "тестов"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Тестовая книга 10"),
                        not(containsString("Война и мир")),
                        containsString("/books?page=1&amp;title=&amp;author=%D1%82%D0%B5%D1%81%D1%82%D0%BE%D0%B2"))));
    }

    @Test
    void searchByTitleAndAuthorFragment() throws Exception {
        mockMvc.perform(get("/books").param("title", "java").param("author", "БЛОХ"))
                .andExpect(content().string(allOf(
                        containsString("Java. Эффективное программирование"),
                        not(containsString("Java. Библиотека профессионала")))));
    }

    @Test
    void card_showsBookDetails_andCountsView() throws Exception {
        Integer before = viewsOf("9785446109149");
        mockMvc.perform(get("/books/978-5-4461-0914-9"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<h1>Java. Эффективное программирование</h1>"),
                        containsString("Джошуа Блох"), containsString("2019"),
                        containsString("2 из 2"), containsString("Нет обложки"),
                        not(containsString("Изменить")))));
        assertThat(viewsOf("9785446109149")).isEqualTo(before + 1);
    }

    @Test
    void card_unknownBook_404() throws Exception {
        mockMvc.perform(get("/books/9780134685991")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------
    // Задание 4: HTMX
    // ------------------------------------------------------------------

    @Test
    void htmxRequest_returnsOnlyTableFragment() throws Exception {
        mockMvc.perform(get("/books").param("page", "1").header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<div id=\"books-table\">"),
                        containsString("Страница 2 из 2"),
                        not(containsString("<html")), not(containsString("<header")))));
    }

    @Test
    void staff_seesDeleteButtonWithConfirm() throws Exception {
        mockMvc.perform(get("/books").with(LIBRARIAN))
                .andExpect(content().string(allOf(
                        containsString("Добавить книгу"),
                        containsString("hx-delete=\"/books/9789900000010\""),
                        containsString("hx-confirm=\"Удалить книгу «Тестовая книга 10»?\""),
                        containsString("hx-target=\"closest tr\""))));
    }

    @Test
    void htmxDelete_removesBook_rowDisappears() throws Exception {
        mockMvc.perform(delete("/books/9789900000011").header("HX-Request", "true").with(LIBRARIAN).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM books WHERE isbn = '9789900000011'", Integer.class)).isZero();
    }

    @Test
    void htmxDelete_withActiveLoan_keepsRowWithError() throws Exception {
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES ('9789900000012', 'R-00001', CURRENT_DATE, CURRENT_DATE + 14)");

        mockMvc.perform(delete("/books/9789900000012").header("HX-Request", "true").with(LIBRARIAN).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<tr id=\"book-9789900000012\">"),
                        containsString("есть активные выдачи"), not(containsString("<html")))));
    }

    @Test
    void delete_withoutCsrf_orAsReader_forbidden() throws Exception {
        mockMvc.perform(delete("/books/9789900000013").with(LIBRARIAN)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/books/9789900000013").with(READER).with(csrf())).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM books WHERE isbn = '9789900000013'", Integer.class)).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // Задание 3: формы
    // ------------------------------------------------------------------

    @Test
    void newForm_staffOnly() throws Exception {
        mockMvc.perform(get("/books/new").with(LIBRARIAN))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("<h1>Новая книга</h1>"),
                        containsString("name=\"isbn\""), containsString("name=\"_csrf\""))));
        mockMvc.perform(get("/books/new").with(READER)).andExpect(status().isForbidden());
        mockMvc.perform(get("/books/new")).andExpect(status().isFound())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void create_invalid_showsErrorsUnderFields_keepsValues() throws Exception {
        mockMvc.perform(post("/books/new").with(LIBRARIAN).with(csrf())
                        .param("isbn", "978-0-13-468599-1").param("title", "").param("authors", "Joshua Bloch")
                        .param("year", "1000").param("copies", "0"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("Укажите название"), containsString("Год не раньше 1450"),
                        containsString("Не меньше одного экземпляра"),
                        containsString("value=\"978-0-13-468599-1\""), containsString("value=\"Joshua Bloch\""))));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM books WHERE isbn = '9780134685991'", Integer.class)).isZero();
    }

    @Test
    void create_valid_redirectsToCard_flashShownOnce() throws Exception {
        try {
            var result = mockMvc.perform(post("/books/new").with(LIBRARIAN).with(csrf())
                            .param("isbn", "978-0-13-468599-1").param("title", "Effective Java")
                            .param("authors", "Joshua Bloch, Second Author").param("year", "2018").param("copies", "2"))
                    .andExpect(status().isFound())
                    .andExpect(redirectedUrl("/books/9780134685991"))
                    .andExpect(flash().attribute("message", "Книга «Effective Java» добавлена"))
                    .andReturn();

            // после перенаправления сообщение видно один раз (flash), при повторном открытии — нет
            mockMvc.perform(get("/books/9780134685991").flashAttrs(result.getFlashMap()))
                    .andExpect(content().string(allOf(containsString("Книга «Effective Java» добавлена"),
                            containsString("Joshua Bloch, Second Author"))));
            mockMvc.perform(get("/books/9780134685991"))
                    .andExpect(content().string(not(containsString("добавлена"))));
        } finally {
            jdbc.update("DELETE FROM book_authors WHERE book_isbn = '9780134685991'");
            jdbc.update("DELETE FROM books WHERE isbn = '9780134685991'");
        }
    }

    @Test
    void create_duplicateIsbn_errorUnderIsbn() throws Exception {
        mockMvc.perform(post("/books/new").with(LIBRARIAN).with(csrf())
                        .param("isbn", "9789900000010").param("title", "Дубль").param("authors", "А")
                        .param("year", "2020").param("copies", "1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Книга с таким ISBN уже есть в каталоге")));
    }

    @Test
    void edit_valid_savesAndRedirects() throws Exception {
        mockMvc.perform(get("/books/9789900000014/edit").with(LIBRARIAN))
                .andExpect(content().string(allOf(containsString("<h1>Изменение книги</h1>"),
                        containsString("readonly"), containsString("name=\"version\" value=\"0\""))));

        mockMvc.perform(post("/books/9789900000014/edit").with(LIBRARIAN).with(csrf())
                        .param("title", "Новое название").param("authors", "Тестов Автор")
                        .param("year", "2021").param("copies", "3").param("version", "0"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/books/9789900000014"))
                .andExpect(flash().attribute("message", "Изменения сохранены"));
        assertThat(jdbc.queryForObject("SELECT title FROM books WHERE isbn = '9789900000014'", String.class))
                .isEqualTo("Новое название");
    }

    @Test
    void edit_staleVersion_showsConflictWithReloadLink() throws Exception {
        jdbc.update("UPDATE books SET version = 5 WHERE isbn = '9789900000015'");   // кто-то уже сохранил

        mockMvc.perform(post("/books/9789900000015/edit").with(LIBRARIAN).with(csrf())
                        .param("title", "Моя правка").param("authors", "Тестов Автор")
                        .param("year", "2020").param("copies", "1").param("version", "0"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Книгу уже изменил другой пользователь"),
                        containsString("Обновить страницу"), containsString("value=\"Моя правка\""))));
        assertThat(jdbc.queryForObject("SELECT title FROM books WHERE isbn = '9789900000015'", String.class))
                .isEqualTo("Тестовая книга 15");
    }

    @Test
    void edit_copiesBelowActiveLoans_errorUnderCopies() throws Exception {
        jdbc.update("UPDATE books SET copies = 2 WHERE isbn = '9789900000016'");
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES "
                + "('9789900000016', 'R-00001', CURRENT_DATE, CURRENT_DATE + 14), ('9789900000016', 'R-00003', CURRENT_DATE, CURRENT_DATE + 30)");

        mockMvc.perform(post("/books/9789900000016/edit").with(LIBRARIAN).with(csrf())
                        .param("title", "Тестовая книга 16").param("authors", "Тестов Автор")
                        .param("year", "2020").param("copies", "1").param("version", "0"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("сейчас на руках 2")));
    }

    // ------------------------------------------------------------------
    // Задание 6: выдачи, «Мои книги», отчёты
    // ------------------------------------------------------------------

    @Test
    void loansPage_staffOnly_marksOverdue() throws Exception {
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES "
                + "('9789900000017', 'R-00003', CURRENT_DATE - 40, CURRENT_DATE - 10)");

        mockMvc.perform(get("/loans").with(LIBRARIAN))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("<h1>Выдачи</h1>"),
                        containsString("hx-post=\"/loans\""), containsString("Тестовая книга 17"),
                        containsString("class=\"overdue\""), containsString("просрочена"))));
        mockMvc.perform(get("/loans").with(READER)).andExpect(status().isForbidden());
    }

    @Test
    void htmxIssue_success_returnsTableWithNewRowAndOobNotice() throws Exception {
        mockMvc.perform(post("/loans").header("HX-Request", "true").with(LIBRARIAN).with(csrf())
                        .param("cardNumber", "R-00003").param("isbn", "9789900000018"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<div id=\"loans-table\">"), containsString("Тестовая книга 18"),
                        containsString("id=\"loan-message\" hx-swap-oob=\"true\""),
                        containsString("выдана читателю R-00003"), not(containsString("<html")))));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loans WHERE book_isbn = '9789900000018' AND returned_on IS NULL",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void htmxIssue_businessRuleViolation_errorAboveForm_noLoan() throws Exception {
        // R-00002 — GUEST, лимит 1 книга
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES "
                + "('9789900000019', 'R-00002', CURRENT_DATE, CURRENT_DATE + 7)");

        mockMvc.perform(post("/loans").header("HX-Request", "true").with(LIBRARIAN).with(csrf())
                        .param("cardNumber", "R-00002").param("isbn", "9789900000020"))
                .andExpect(content().string(allOf(containsString("alert error"), containsString("Превышен лимит"))));
        mockMvc.perform(post("/loans").header("HX-Request", "true").with(LIBRARIAN).with(csrf())
                        .param("cardNumber", "R-77777").param("isbn", "9789900000020"))
                .andExpect(content().string(containsString("не зарегистрирован")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loans WHERE book_isbn = '9789900000020'", Integer.class)).isZero();
    }

    @Test
    void htmxReturn_rowDisappears() throws Exception {
        Long id = jdbc.queryForObject("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES "
                + "('9789900000021', 'R-00003', CURRENT_DATE, CURRENT_DATE + 30) RETURNING id", Long.class);

        mockMvc.perform(post("/loans/" + id + "/return").header("HX-Request", "true").with(LIBRARIAN).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("возвращена"),
                        not(containsString("id=\"loan-" + id + "\"")))));
        mockMvc.perform(post("/loans/" + id + "/return").header("HX-Request", "true").with(LIBRARIAN).with(csrf()))
                .andExpect(content().string(containsString("уже возвращена")));
    }

    @Test
    void myLoans_readerSeesOwnLoansByAccountCard() throws Exception {
        jdbc.update("INSERT INTO users (username, password_hash, role, card_number) VALUES ('web-reader', 'x', 'READER', 'R-00001')");
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES "
                + "('9789900000010', 'R-00001', CURRENT_DATE, CURRENT_DATE + 14), "
                + "('9789900000011', 'R-00003', CURRENT_DATE, CURRENT_DATE + 14)");

        mockMvc.perform(get("/me/loans").with(user("web-reader").roles("READER")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("<h1>Мои книги</h1>"),
                        containsString("Билет R-00001"), containsString("Тестовая книга 10"),
                        not(containsString("Тестовая книга 11")), containsString("на руках"))));
        mockMvc.perform(get("/me/loans").with(LIBRARIAN)).andExpect(status().isForbidden());
    }

    /** Доп. задание: читатель, не бывший в сети при рассылке, видит напоминание при открытии страницы. */
    @Test
    void reader_seesDueSoonReminderOnPageLoad() throws Exception {
        jdbc.update("INSERT INTO users (username, password_hash, role, card_number) VALUES ('web-reader', 'x', 'READER', 'R-00001')");
        java.time.LocalDate due = java.time.LocalDate.now().plusDays(1);
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES ('9789900000012', 'R-00001', ?, ?)",
                due.minusDays(14), due);

        mockMvc.perform(get("/books").with(user("web-reader").roles("READER")))
                .andExpect(content().string(containsString("Вернуть до " + due + ": «Тестовая книга 12»")));
        mockMvc.perform(get("/books").with(LIBRARIAN))
                .andExpect(content().string(not(containsString("Вернуть до"))));
    }

    @Test
    void reportsPage_staffOnly() throws Exception {
        mockMvc.perform(get("/reports").with(LIBRARIAN))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Популярные книги"),
                        containsString("Выдачи по категориям"), containsString("Отчёты о просрочках"))));
        mockMvc.perform(get("/reports").with(READER)).andExpect(status().isForbidden());
        mockMvc.perform(get("/reports/files/overdue-1999-01-01.csv").with(LIBRARIAN)).andExpect(status().isNotFound());
    }

    private Integer viewsOf(String isbn) throws Exception {
        String json = mockMvc.perform(get("/api/reports/views").with(
                        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andReturn().getResponse().getContentAsString();
        var m = java.util.regex.Pattern.compile("\"" + isbn + "\":(\\d+)").matcher(json);
        return m.find() ? Integer.valueOf(m.group(1)) : 0;
    }
}
