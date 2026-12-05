package kg.course.library.web;

import kg.course.library.LibraryService;
import kg.course.library.NotFoundException;
import kg.course.library.service.AuthService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.Clock;
import java.time.LocalDate;

/**
 * ЛР 8, задание 6: «Мои книги» — выдачи текущего читателя. Номер билета берётся из учётной
 * записи вошедшего пользователя, а не из параметра: чужие выдачи открыть нельзя.
 */
@Controller
public class ReaderPageController {

    private final LibraryService library;
    private final AuthService accounts;
    private final Clock clock;

    public ReaderPageController(LibraryService library, AuthService accounts, Clock clock) {
        this.library = library;
        this.accounts = accounts;
        this.clock = clock;
    }

    @GetMapping("/me/loans")
    public String myLoans(Authentication authentication, Model model) {
        String card = accounts.cardNumberOf(authentication.getName())
                .orElseThrow(() -> new NotFoundException("У пользователя нет читательского билета"));
        LocalDate today = LocalDate.now(clock);
        model.addAttribute("reader", library.getReader(card));
        model.addAttribute("rows", library.loansOfReader(card).stream()
                .map(loan -> new LoansPageController.LoanRow(loan, loan.isOverdue(today)))
                .toList());
        return "me/loans";
    }
}
