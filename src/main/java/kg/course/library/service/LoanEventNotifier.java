package kg.course.library.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * ЛР 8, задание 7: рассылка событий выдачи в тему {@code /topic/loans}.
 * {@code AFTER_COMMIT}: сообщение уходит только после фиксации транзакции. Отправь мы его
 * сразу — клиент запросил бы таблицу раньше, чем данные видны другим транзакциям, а при
 * откате (нарушено правило выдачи) получил бы сообщение о выдаче, которой нет.
 */
@Component
public class LoanEventNotifier {

    public static final String TOPIC = "/topic/loans";
    private static final Logger log = LoggerFactory.getLogger(LoanEventNotifier.class);

    private final SimpMessagingTemplate messaging;

    public LoanEventNotifier(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLoanEvent(LoanEvent event) {
        log.debug("WebSocket {}: {}", TOPIC, event);
        messaging.convertAndSend(TOPIC, event);
    }
}
