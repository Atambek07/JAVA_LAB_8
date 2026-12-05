package kg.course.library.service;

import kg.course.library.LibraryService;
import kg.course.library.entity.Loan;
import kg.course.library.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

/**
 * ЛР 8, доп. задание: ежедневно находит выдачи, которые нужно вернуть через 2 дня, и шлёт
 * читателю личное уведомление {@code /user/queue/notifications}.
 * <p>
 * {@code convertAndSendToUser(username, ...)} доставляет сообщение только WebSocket-сессиям
 * этого пользователя (имя — из аутентификации при рукопожатии /ws). В отличие от темы
 * {@code /topic/...}, другие читатели его не получат, даже если подписаны на ту же очередь.
 * </p>
 */
@Service
public class DueSoonNotifier {

    public static final String QUEUE = "/queue/notifications";
    static final int DAYS_BEFORE_DUE = 2;
    private static final Logger log = LoggerFactory.getLogger(DueSoonNotifier.class);

    /** Тело уведомления; страница выводит {@code text} во всплывающем сообщении. */
    public record Notification(String text, String isbn, LocalDate dueOn) {
    }

    private final LibraryService library;
    private final UserRepository users;
    private final SimpMessagingTemplate messaging;
    private final Clock clock;

    public DueSoonNotifier(LibraryService library, UserRepository users, SimpMessagingTemplate messaging, Clock clock) {
        this.library = library;
        this.users = users;
        this.messaging = messaging;
        this.clock = clock;
    }

    /** Возвращает число попыток доставки — читателей с учётной записью (для журнала и тестов). */
    @Scheduled(cron = "${app.notifications.due-soon-cron}")
    public int notifyDueSoon() {
        LocalDate dueOn = LocalDate.now(clock).plusDays(DAYS_BEFORE_DUE);
        int sent = 0;
        for (Loan loan : library.loansDueOn(dueOn)) {
            // у читателя, заведённого библиотекарем через /api/readers, учётной записи может не быть
            var user = users.findByReaderCardNumber(loan.getReader().getCardNumber());
            if (user.isEmpty()) {
                continue;
            }
            String text = "Через " + DAYS_BEFORE_DUE + " дня, " + dueOn + ", нужно вернуть книгу «"
                    + loan.getBook().getTitle() + "»";
            messaging.convertAndSendToUser(user.get().getUsername(), QUEUE,
                    new Notification(text, loan.getBook().getIsbn().value(), dueOn));
            sent++;
        }
        // брокер доставит только в открытые WebSocket-сессии; офлайн-читатель увидит напоминание
        // при открытии страницы (PageModelAdvice.dueSoon)
        log.info("Напоминания о сроке {}: попыток доставки {}", dueOn, sent);
        return sent;
    }
}
