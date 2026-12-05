package kg.course.library.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ЛР 8, задание 7: настоящий STOMP-клиент поверх WebSocket к запущенному Tomcat — как вторая
 * вкладка браузера. Выдача, сделанная в другом месте (REST API), приходит подписчику
 * {@code /topic/loans}; откатившаяся выдача — не приходит; без входа /ws недоступен.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketIntegrationTest {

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

    @LocalServerPort
    private int port;

    private WebSocketStompClient stompClient() {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new JacksonJsonMessageConverter());
        return client;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private kg.course.library.service.DueSoonNotifier dueSoonNotifier;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private StompSession connectAsAdmin(String destination, BlockingQueue<Map<String, Object>> received) throws Exception {
        return connect(System.getenv("ADMIN_USERNAME"), System.getenv("ADMIN_PASSWORD"), destination, received);
    }

    /** Подключение с cookie сессии пользователя, вошедшего через форму, и подписка на назначение. */
    private StompSession connect(String username, String password, String destination,
                                 BlockingQueue<Map<String, Object>> received) throws Exception {
        BrowserSession browser = new BrowserSession(port);
        browser.login(username, password);
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add(HttpHeaders.COOKIE, browser.cookieHeader());
        // @EnableWebSocketSecurity: CSRF-токен сессии в кадре CONNECT (браузер берёт его из <meta>)
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("X-CSRF-TOKEN", BrowserSession.csrfFromMeta(browser.get("/books").body()));

        StompSession session = stompClient()
                .connectAsync(java.net.URI.create("ws://localhost:" + port + "/ws"), handshake, connectHeaders,
                        new StompSessionHandlerAdapter() { })
                .get(5, TimeUnit.SECONDS);
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<String, Object>) payload);
            }
        });
        Thread.sleep(300); // подписка регистрируется брокером асинхронно
        return session;
    }

    private String adminToken(RestClient http) {
        String body = http.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .body("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(
                        System.getenv("ADMIN_USERNAME"), System.getenv("ADMIN_PASSWORD")))
                .retrieve().body(String.class);
        return JsonPath.read(body, "$.accessToken");
    }

    @Test
    void issueAndReturn_elsewhere_arriveToSubscriber_afterCommit() throws Exception {
        BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
        StompSession session = connectAsAdmin("/topic/loans", received);
        RestClient http = RestClient.create("http://localhost:" + port);
        String token = adminToken(http);

        String issued = http.post().uri("/api/loans").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"cardNumber\":\"R-00003\",\"isbn\":\"9785446111012\"}")
                .retrieve().body(String.class);
        Number loanId = JsonPath.read(issued, "$.id");

        Map<String, Object> event = received.poll(5, TimeUnit.SECONDS);
        assertThat(event).isNotNull()
                .containsEntry("type", "ISSUED")
                .containsEntry("isbn", "9785446111012")
                .containsEntry("cardNumber", "R-00003");
        assertThat(((Number) event.get("loanId")).longValue()).isEqualTo(loanId.longValue());

        http.post().uri("/api/loans/" + loanId + "/return").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve().toBodilessEntity();
        assertThat(received.poll(5, TimeUnit.SECONDS)).containsEntry("type", "RETURNED");

        // нарушение правила выдачи (R-00002 — GUEST, нет такой книги) — транзакция откатывается, сообщения нет
        http.post().uri("/api/loans").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"cardNumber\":\"R-00002\",\"isbn\":\"9780134685991\"}")
                .exchange((request, response) -> response.getStatusCode());
        assertThat(received.poll(1, TimeUnit.SECONDS)).isNull();
        session.disconnect();
    }

    /** Регистрирует читателя через REST API; возвращает {имя, номер билета}. */
    private String[] registerReader(RestClient http) {
        String username = "n" + java.util.UUID.randomUUID().toString().substring(0, 10);
        String body = http.post().uri("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .body("{\"username\":\"%s\",\"password\":\"Reader2026\",\"fullName\":\"Читатель WS\",\"category\":\"STUDENT\"}"
                        .formatted(username))
                .retrieve().body(String.class);
        return new String[]{username, JsonPath.read(body, "$.cardNumber")};
    }

    /** Доп. задание: напоминание за 2 дня приходит только владельцу выдачи. */
    @Test
    void dueSoonNotification_onlyToOwner() throws Exception {
        RestClient http = RestClient.create("http://localhost:" + port);
        String[] owner = registerReader(http);
        String[] other = registerReader(http);
        BlockingQueue<Map<String, Object>> ownerQueue = new LinkedBlockingQueue<>();
        BlockingQueue<Map<String, Object>> otherQueue = new LinkedBlockingQueue<>();
        StompSession ownerSession = connect(owner[0], "Reader2026", "/user/queue/notifications", ownerQueue);
        StompSession otherSession = connect(other[0], "Reader2026", "/user/queue/notifications", otherQueue);
        // срок — по часам JVM, как считает DueSoonNotifier (а не CURRENT_DATE базы)
        java.time.LocalDate due = java.time.LocalDate.now().plusDays(2);
        jdbc.update("INSERT INTO loans (book_isbn, card_number, issued_on, due_on) VALUES ('9785446109606', ?, ?, ?)",
                owner[1], due.minusDays(14), due);
        try {
            assertThat(dueSoonNotifier.notifyDueSoon()).isGreaterThanOrEqualTo(1);

            Map<String, Object> note = ownerQueue.poll(5, TimeUnit.SECONDS);
            assertThat(note).isNotNull();
            assertThat((String) note.get("text")).contains("Через 2 дня").contains("Чистый код");
            assertThat(otherQueue.poll(1, TimeUnit.SECONDS)).isNull();
        } finally {
            jdbc.update("DELETE FROM loans WHERE card_number = ?", owner[1]);
            ownerSession.disconnect();
            otherSession.disconnect();
        }
    }

    /** /topic/loans — данные всех выдач, читателю подписка запрещена (WebSocketSecurityConfig). */
    @Test
    void reader_cannotSubscribeToLoansTopic() throws Exception {
        RestClient http = RestClient.create("http://localhost:" + port);
        String[] reader = registerReader(http);
        BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
        connect(reader[0], "Reader2026", "/topic/loans", received);

        http.post().uri("/api/loans").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken(http))
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"cardNumber\":\"R-00003\",\"isbn\":\"9785446109149\"}")
                .retrieve().toBodilessEntity();
        assertThat(received.poll(2, TimeUnit.SECONDS)).isNull();
    }

    @Test
    void anonymousHandshake_rejected() {
        assertThatThrownBy(() -> stompClient()
                .connectAsync("ws://localhost:" + port + "/ws", new StompSessionHandlerAdapter() { })
                .get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class);
    }
}
