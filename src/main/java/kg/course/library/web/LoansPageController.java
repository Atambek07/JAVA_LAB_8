package kg.course.library.web;

import kg.course.library.Isbn;
import kg.course.library.LibraryException;
import kg.course.library.LibraryService;
import kg.course.library.entity.Loan;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * ЛР 8, задание 6: страница выдач библиотекаря. Выдача и возврат — запросы HTMX; в ответ
 * приходит только таблица ({@code loans/list :: table}), а сообщение над формой — тем же
 * ответом через out-of-band фрагмент ({@code hx-swap-oob}): форма с введёнными данными не
 * перерисовывается. Бизнес-ошибки (лимит, просрочка, нет экземпляров) не исключение для
 * страницы — это сообщение пользователю.
 */
@Controller
public class LoansPageController {

    static final String TABLE = "loans/list :: table";

    /** Строка таблицы: выдача и признак просрочки на сегодня. */
    public record LoanRow(Loan loan, boolean overdue) {
    }

    private final LibraryService library;
    private final Clock clock;

    public LoansPageController(LibraryService library, Clock clock) {
        this.library = library;
        this.clock = clock;
    }

    @GetMapping("/loans")
    public String page(Model model) {
        addRows(model);
        return "loans/list";
    }

    /** Только таблица — для обновления по сообщению WebSocket (задание 7). */
    @GetMapping("/loans/table")
    public String table(Model model) {
        addRows(model);
        return TABLE;
    }

    @PostMapping("/loans")
    public String issue(@RequestParam String cardNumber, @RequestParam String isbn, Model model) {
        try {
            Loan loan = library.issueBook(cardNumber.trim(), new Isbn(isbn), LocalDate.now(clock));
            model.addAttribute("notice", "Книга «" + loan.getBook().getTitle() + "» выдана читателю "
                    + loan.getReader().getCardNumber() + " до " + loan.getDueOn());
        } catch (LibraryException | IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        addRows(model);
        return TABLE;
    }

    @PostMapping("/loans/{id}/return")
    public String returnBook(@PathVariable long id, Model model) {
        try {
            Loan loan = library.returnBook(id, LocalDate.now(clock));
            model.addAttribute("notice", "Книга «" + loan.getBook().getTitle() + "» возвращена");
        } catch (LibraryException | IllegalStateException e) {
            model.addAttribute("error", e.getMessage());
        }
        addRows(model);
        return TABLE;
    }

    private void addRows(Model model) {
        LocalDate today = LocalDate.now(clock);
        List<LoanRow> rows = library.allActiveLoans().stream()
                .map(loan -> new LoanRow(loan, loan.isOverdue(today)))
                .toList();
        model.addAttribute("rows", rows);
    }
}
