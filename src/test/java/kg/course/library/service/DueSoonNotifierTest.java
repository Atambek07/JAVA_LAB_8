package kg.course.library.service;

import kg.course.library.Isbn;
import kg.course.library.LibraryService;
import kg.course.library.ReaderCategory;
import kg.course.library.entity.Book;
import kg.course.library.entity.Loan;
import kg.course.library.entity.Reader;
import kg.course.library.entity.Role;
import kg.course.library.entity.User;
import kg.course.library.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ЛР 8, доп. задание: напоминание за 2 дня — только читателю-владельцу с учётной записью. */
class DueSoonNotifierTest {

    static final LocalDate TODAY = LocalDate.of(2026, 3, 20);

    private final LibraryService library = mock(LibraryService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final SimpMessagingTemplate messaging = mock(SimpMessagingTemplate.class);
    private final DueSoonNotifier notifier = new DueSoonNotifier(library, users, messaging,
            Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault()));

    @Test
    void sendsOnlyToOwnersWithAccounts() {
        Reader withAccount = new Reader("R-00001", "Алиса", ReaderCategory.STUDENT);
        Reader withoutAccount = new Reader("R-00002", "Борис", ReaderCategory.GUEST);
        Book book = new Book(new Isbn("9785446109149"), "Java", List.of("Блох"), 2019, 2);
        LocalDate due = TODAY.plusDays(2);
        when(library.loansDueOn(due)).thenReturn(List.of(
                new Loan(book, withAccount, TODAY.minusDays(12), due, null),
                new Loan(book, withoutAccount, TODAY.minusDays(5), due, null)));
        when(users.findByReaderCardNumber("R-00001"))
                .thenReturn(Optional.of(new User("alice", "$2a$10$x", Role.READER, withAccount)));
        when(users.findByReaderCardNumber("R-00002")).thenReturn(Optional.empty());

        assertThat(notifier.notifyDueSoon()).isEqualTo(1);

        verify(messaging).convertAndSendToUser(eq("alice"), eq("/queue/notifications"),
                eq(new DueSoonNotifier.Notification("Через 2 дня, 2026-03-22, нужно вернуть книгу «Java»",
                        "9785446109149", due)));
        verify(messaging, times(1)).convertAndSendToUser(anyString(), anyString(), any(Object.class));
    }
}
