package kg.course.library.web;

import jakarta.validation.Valid;
import kg.course.library.BookUnavailableException;
import kg.course.library.Isbn;
import kg.course.library.LibraryService;
import kg.course.library.entity.Author;
import kg.course.library.entity.Book;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.stream.Collectors;

/**
 * ЛР 8, задание 3: формы добавления и редактирования книги (LIBRARIAN, ADMIN — веб-цепочка
 * и @PreAuthorize в LibraryService). Ошибки — под полями (th:errors), введённые значения
 * сохраняются; успех — Post/Redirect/Get на карточку с одноразовым flash-сообщением.
 */
@Controller
public class BookFormPageController {

    static final String FORM = "books/form";

    private final LibraryService library;

    public BookFormPageController(LibraryService library) {
        this.library = library;
    }

    @GetMapping("/books/new")
    public String newForm(Model model) {
        model.addAttribute("form", new BookForm());
        model.addAttribute("editing", false);
        return FORM;
    }

    @PostMapping("/books/new")
    public String create(@Valid @ModelAttribute("form") BookForm form, BindingResult errors,
                         Model model, RedirectAttributes redirect) {
        model.addAttribute("editing", false);
        Isbn isbn = parseIsbn(form, errors);
        if (isbn != null && library.findBook(isbn).isPresent()) {
            errors.rejectValue("isbn", "duplicate", "Книга с таким ISBN уже есть в каталоге");
        }
        if (errors.hasErrors()) {
            return FORM;
        }
        try {
            library.addBook(new Book(isbn, form.getTitle().trim(), form.authorList(), form.getYear(), form.getCopies()));
        } catch (IllegalArgumentException e) {
            errors.reject("invalid", e.getMessage());
            return FORM;
        }
        redirect.addFlashAttribute("message", "Книга «" + form.getTitle().trim() + "» добавлена");
        return "redirect:/books/" + isbn.value();
    }

    @GetMapping("/books/{isbn}/edit")
    public String editForm(@PathVariable String isbn, Model model) {
        Book book = library.getBook(new Isbn(isbn));
        BookForm form = new BookForm();
        form.setIsbn(book.getIsbn().value());
        form.setTitle(book.getTitle());
        form.setAuthors(book.getAuthors().stream().map(Author::getName).sorted().collect(Collectors.joining(", ")));
        form.setYear(book.getYear());
        form.setCopies(book.getCopies());
        form.setVersion(book.getVersion());
        model.addAttribute("form", form);
        model.addAttribute("editing", true);
        return FORM;
    }

    /**
     * Изменяются название, год и экземпляры (как PUT /api/books/{isbn}); ISBN и авторы — только
     * для чтения. Версия устарела (книгу уже изменили) — сообщение на форме с предложением обновить.
     */
    @PostMapping("/books/{isbn}/edit")
    public String update(@PathVariable String isbn, @Valid @ModelAttribute("form") BookForm form,
                         BindingResult errors, Model model, RedirectAttributes redirect) {
        model.addAttribute("editing", true);
        Isbn id = new Isbn(isbn);
        form.setIsbn(id.value());
        if (errors.hasErrors()) {
            return FORM;
        }
        try {
            library.updateBook(id, form.getTitle().trim(), form.getYear(), form.getCopies(), form.getVersion());
        } catch (ObjectOptimisticLockingFailureException e) {
            errors.reject("conflict", "Книгу уже изменил другой пользователь. Обновите страницу, "
                    + "чтобы загрузить актуальные данные, и внесите изменения заново.");
            return FORM;
        } catch (BookUnavailableException e) {
            errors.rejectValue("copies", "belowActive", e.getMessage());
            return FORM;
        }
        redirect.addFlashAttribute("message", "Изменения сохранены");
        return "redirect:/books/" + id.value();
    }

    private static Isbn parseIsbn(BookForm form, BindingResult errors) {
        if (errors.hasFieldErrors("isbn")) {
            return null;
        }
        try {
            return new Isbn(form.getIsbn());
        } catch (IllegalArgumentException e) {
            errors.rejectValue("isbn", "format", "ISBN должен состоять из 10 или 13 цифр (дефисы допускаются)");
            return null;
        }
    }
}
