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

    /** Подключение с cookie сессии вошедшего администратора и подписка на тему. */
    private StompSession connectAsAdmin(String destination, BlockingQueue<Map<String, Object>> received) throws Exception {
        BrowserSession browser = new BrowserSession(port);
        browser.login(System.getenv("ADMIN_USERNAME"), System.getenv("ADMIN_PASSWORD"));
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add(HttpHeaders.COOKIE, browser.cookieHeader());

        StompSession session = stompClient()
                .connectAsync("ws://localhost:" + port + "/ws", handshake, new StompSessionHandlerAdapter() { })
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

    @Test
    void anonymousHandshake_rejected() {
        assertThatThrownBy(() -> stompClient()
                .connectAsync("ws://localhost:" + port + "/ws", new StompSessionHandlerAdapter() { })
                .get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class);
    }
}
