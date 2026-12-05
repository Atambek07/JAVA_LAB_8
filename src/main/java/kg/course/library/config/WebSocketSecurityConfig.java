package kg.course.library.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.socket.EnableWebSocketSecurity;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;

/**
 * ЛР 8, задание 7 (после /critique): права на STOMP-сообщения. Проверка рукопожатия /ws
 * (веб-цепочка) говорит только «пользователь вошёл»; без этих правил читатель мог бы
 * подписаться на /topic/loans (чужие номера билетов и книги) и отправлять сообщения прямо в
 * /topic/** или в чужие /user/.../queue/** (поддельные уведомления).
 * <ul>
 *   <li>/topic/loans — только LIBRARIAN и ADMIN (как данные выдач в правилах ЛР 6);</li>
 *   <li>/user/queue/notifications — только READER (каждому — свои сообщения);</li>
 *   <li>SEND от клиента и всё прочее — запрещено: писать в темы может только сервер.</li>
 * </ul>
 * {@code @EnableWebSocketSecurity} также требует CSRF-токен в кадре CONNECT
 * (браузер берёт его из {@code <meta name="_csrf">} макета).
 */
@Configuration
@EnableWebSocketSecurity
public class WebSocketSecurityConfig {

    @Bean
    public AuthorizationManager<Message<?>> messageAuthorizationManager(
            MessageMatcherDelegatingAuthorizationManager.Builder messages) {
        messages
                // CONNECT, DISCONNECT, HEARTBEAT, UNSUBSCRIBE — без адреса назначения
                .nullDestMatcher().authenticated()
                .simpSubscribeDestMatchers("/topic/loans").hasAnyRole("LIBRARIAN", "ADMIN")
                .simpSubscribeDestMatchers("/user/queue/notifications").hasRole("READER")
                .anyMessage().denyAll();
        return messages.build();
    }
}
