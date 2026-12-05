package kg.course.library.web;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ЛР 8 (тесты): «браузер» для настоящего Tomcat — хранит cookie сессии, не следует
 * переадресациям (их проверяют тесты), достаёт CSRF-токен из скрытого поля формы.
 */
final class BrowserSession {

    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");
    private static final Pattern META_CSRF = Pattern.compile("<meta name=\"_csrf\" content=\"([^\"]+)\"");

    private final String base;
    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(cookies)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    BrowserSession(int port) {
        this.base = "http://localhost:" + port;
    }

    /** Как браузер: просит HTML — тогда Spring Boot отдаёт страницы ошибок, а не JSON. */
    private static final String ACCEPT_HTML = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8";

    HttpResponse<String> get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).header("Accept", ACCEPT_HTML).GET().build());
    }

    HttpResponse<String> get(String path, String headerName, String headerValue) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).header(headerName, headerValue).GET().build());
    }

    /** POST формы (application/x-www-form-urlencoded). */
    HttpResponse<String> postForm(String path, Map<String, String> fields) {
        String body = fields.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Accept", ACCEPT_HTML)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    /** Запрос как от HTMX: заголовки HX-Request и CSRF (их ставит hx-headers на body). */
    HttpResponse<String> htmx(String method, String path, String csrf, Map<String, String> fields) {
        String body = fields.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Accept", ACCEPT_HTML)
                .header("HX-Request", "true")
                .header("X-CSRF-TOKEN", csrf)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build());
    }

    /** Вход через форму /login; возвращает ответ на POST (302). */
    HttpResponse<String> login(String username, String password) {
        String csrf = csrfFromForm(get("/login").body());
        return postForm("/login", Map.of("username", username, "password", password, "_csrf", csrf));
    }

    /** Cookie сессии для рукопожатия WebSocket (как отправил бы браузер). */
    String cookieHeader() {
        return cookies.getCookieStore().getCookies().stream()
                .map(c -> c.getName() + "=" + c.getValue())
                .collect(Collectors.joining("; "));
    }

    /** CSRF-токен текущей сессии из любой страницы с формой th:action. */
    static String csrfFromForm(String html) {
        Matcher m = CSRF.matcher(html);
        if (!m.find()) {
            throw new IllegalStateException("На странице нет поля _csrf");
        }
        return m.group(1);
    }

    /** CSRF-токен из {@code <meta name="_csrf">} макета. */
    static String csrfFromMeta(String html) {
        Matcher m = META_CSRF.matcher(html);
        if (!m.find()) {
            throw new IllegalStateException("На странице нет meta _csrf");
        }
        return m.group(1);
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
