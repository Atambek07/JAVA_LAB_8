package kg.course.library.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ЛР 8, задания 1 и 5: веб-цепочка безопасности на настоящем Tomcat — вход через форму,
 * сессия, CSRF, страницы ошибок, видимость пунктов меню по роли, независимость API-цепочки.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSecurityIntegrationTest {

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

    static final String ADMIN = System.getenv("ADMIN_USERNAME");
    static final String ADMIN_PASSWORD = System.getenv("ADMIN_PASSWORD");

    @LocalServerPort
    private int port;

    private BrowserSession browser() {
        return new BrowserSession(port);
    }

    /** Регистрирует читателя через REST API и возвращает его имя (пароль Reader2026). */
    private String registerReader() {
        String username = "r" + UUID.randomUUID().toString().substring(0, 10);
        RestClient.create("http://localhost:" + port).post().uri("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"username\":\"%s\",\"password\":\"Reader2026\",\"fullName\":\"Веб Читатель\",\"category\":\"STUDENT\"}"
                        .formatted(username))
                .retrieve().toBodilessEntity();
        return username;
    }

    @Test
    void loginPage_isPublic_andHasCsrfField() {
        HttpResponse<String> page = browser().get("/login");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("<h1>Вход</h1>").contains("name=\"_csrf\"");
    }

    @Test
    void protectedPage_anonymous_redirectsToLogin() {
        HttpResponse<String> response = browser().get("/loans");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login"));
    }

    @Test
    void formLogin_success_redirectsToCatalog_andSessionIsKept() {
        BrowserSession admin = browser();
        HttpResponse<String> login = admin.login(ADMIN, ADMIN_PASSWORD);

        assertThat(login.statusCode()).isEqualTo(302);
        assertThat(login.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/books"));
        // та же сессия: несуществующая страница — 404 (а не перенаправление на вход)
        HttpResponse<String> missing = admin.get("/no-such-page");
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(missing.body()).contains("Страница не найдена").contains(ADMIN);
    }

    /** После /critique: запрос HTMX без сессии не становится «страницей после входа». */
    @Test
    void htmxRequestWithoutSession_notSavedAsTargetAfterLogin() {
        BrowserSession browser = browser();
        assertThat(browser.get("/loans/table", "HX-Request", "true").statusCode()).isEqualTo(302);

        HttpResponse<String> login = browser.login(ADMIN, ADMIN_PASSWORD);
        assertThat(login.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/books"));
    }

    @Test
    void formLogin_wrongPassword_backToLoginWithError() {
        HttpResponse<String> login = browser().login(ADMIN, "Wrong12345");

        assertThat(login.statusCode()).isEqualTo(302);
        assertThat(login.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login?error"));
    }

    @Test
    void reader_forbiddenPage_shows403_andMenuMatchesRole() {
        BrowserSession reader = browser();
        reader.login(registerReader(), "Reader2026");

        HttpResponse<String> loans = reader.get("/loans");
        assertThat(loans.statusCode()).isEqualTo(403);
        assertThat(loans.body()).contains("Доступ запрещён")
                .contains("Мои книги")
                .doesNotContain(">Выдачи<").doesNotContain(">Отчёты<");
    }

    @Test
    void staffMenu_showsLoansAndReports_notMyBooks() {
        BrowserSession admin = browser();
        admin.login(ADMIN, ADMIN_PASSWORD);

        String page = admin.get("/no-such-page").body();
        assertThat(page).contains(">Выдачи<").contains(">Отчёты<").doesNotContain(">Мои книги<");
        // hx-headers на body: HTMX будет слать CSRF-заголовок
        assertThat(page).contains("hx-headers=\"{&quot;X-CSRF-TOKEN&quot;: &quot;");
    }

    @Test
    void logout_requiresCsrf() {
        BrowserSession admin = browser();
        admin.login(ADMIN, ADMIN_PASSWORD);

        assertThat(admin.postForm("/logout", Map.of()).statusCode()).isEqualTo(403);

        String csrf = BrowserSession.csrfFromForm(admin.get("/no-such-page").body());
        HttpResponse<String> logout = admin.postForm("/logout", Map.of("_csrf", csrf));
        assertThat(logout.statusCode()).isEqualTo(302);
        assertThat(logout.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login?logout"));
        assertThat(admin.get("/loans").statusCode()).isEqualTo(302);
    }

    @Test
    void apiChain_ignoresWebSession() {
        BrowserSession admin = browser();
        admin.login(ADMIN, ADMIN_PASSWORD);

        // API-цепочка без сессий: cookie веб-входа не даёт доступа к /api — нужен JWT
        HttpResponse<String> api = admin.get("/api/readers");
        assertThat(api.statusCode()).isEqualTo(401);
        assertThat(api.headers().firstValue("Content-Type")).hasValueSatisfying(
                t -> assertThat(t).startsWith("application/problem+json"));
    }
}
