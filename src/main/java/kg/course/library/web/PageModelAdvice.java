package kg.course.library.web;

import kg.course.library.LibraryService;
import org.springframework.beans.factory.ObjectProvider;
import kg.course.library.service.AuthService;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * ЛР 8, задание 5: общие данные всех страниц.
 * {@code csrfHeaders} — JSON для атрибута {@code hx-headers} на {@code <body>}: HTMX добавляет
 * CSRF-заголовок к каждому своему запросу (POST, DELETE), иначе веб-цепочка ответит 403.
 */
@ControllerAdvice
public class PageModelAdvice {

    // ObjectProvider: совет действует и в срезах @WebMvcTest, где сервисов может не быть
    private final ObjectProvider<AuthService> accounts;
    private final ObjectProvider<LibraryService> library;
    private final ObjectProvider<Clock> clock;

    public PageModelAdvice(ObjectProvider<AuthService> accounts, ObjectProvider<LibraryService> library,
                           ObjectProvider<Clock> clock) {
        this.accounts = accounts;
        this.library = library;
        this.clock = clock;
    }

    /**
     * ЛР 8, доп. задание (после /critique): напоминания показываются и при открытии страницы —
     * личная очередь WebSocket доставляет их только тем, у кого страница была открыта в момент
     * рассылки. Только для читателя, вошедшего через форму (у запросов API с JWT — пусто).
     */
    @ModelAttribute("dueSoon")
    public List<String> dueSoon(Authentication authentication) {
        AuthService accountService = accounts.getIfAvailable();
        LibraryService libraryService = library.getIfAvailable();
        Clock clockBean = clock.getIfAvailable();
        if (accountService == null || libraryService == null || clockBean == null
                || !(authentication instanceof UsernamePasswordAuthenticationToken)
                || authentication.getAuthorities().stream().noneMatch(a -> "ROLE_READER".equals(a.getAuthority()))) {
            return List.of();
        }
        LocalDate today = LocalDate.now(clockBean);
        return accountService.cardNumberOf(authentication.getName())
                .map(card -> libraryService.activeLoans(card).stream()
                        .filter(loan -> !loan.getDueOn().isBefore(today) && !loan.getDueOn().isAfter(today.plusDays(2)))
                        .map(loan -> "Вернуть до " + loan.getDueOn() + ": «" + loan.getBook().getTitle() + "»")
                        .toList())
                .orElse(List.of());
    }

    @ModelAttribute("csrfHeaders")
    public String csrfHeaders(CsrfToken token) {
        // в API-цепочке CSRF выключен — токена нет, атрибут просто не выводится
        return token == null ? null : "{\"" + token.getHeaderName() + "\": \"" + token.getToken() + "\"}";
    }
}
