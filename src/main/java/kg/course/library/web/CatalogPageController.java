package kg.course.library.web;

import kg.course.library.Isbn;
import kg.course.library.LibraryService;
import kg.course.library.entity.Author;
import kg.course.library.entity.Book;
import kg.course.library.service.CoverService;
import kg.course.library.service.ViewCounter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * ЛР 8, задания 2 и 4: страницы каталога. Работают через сервисный слой, не через REST API.
 * Запрос от HTMX (заголовок {@code HX-Request}) получает только фрагмент таблицы.
 */
@Controller
public class CatalogPageController {

    static final int PAGE_SIZE = 10;

    /** Строка таблицы каталога: книга, авторы через запятую и свободные экземпляры. */
    public record BookRow(Book book, String authors, int available) {
    }

    private final LibraryService library;
    private final CoverService covers;
    private final ViewCounter viewCounter;

    public CatalogPageController(LibraryService library, CoverService covers, ViewCounter viewCounter) {
        this.library = library;
        this.covers = covers;
        this.viewCounter = viewCounter;
    }

    /** Каталог: 10 книг на странице, поиск по названию и автору; параметры поиска идут в ссылки страниц. */
    @GetMapping("/books")
    public String list(@RequestParam(required = false) String title,
                       @RequestParam(required = false) String author,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestHeader(value = "HX-Request", required = false) String htmx,
                       Model model) {
        Page<Book> books = library.searchCatalog(title, author,
                PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("title")));
        model.addAttribute("rows", books.getContent().stream().map(this::row).toList());
        model.addAttribute("page", books);
        model.addAttribute("title", title == null ? "" : title);
        model.addAttribute("author", author == null ? "" : author);
        // задание 4: HTMX заменяет только блок таблицы — отдаём фрагмент без макета
        return htmx != null ? "books/list :: table" : "books/list";
    }

    /** Карточка книги; просмотр учитывается так же, как GET /api/books/{isbn} (ЛР 7). */
    @GetMapping("/books/{isbn}")
    public String view(@PathVariable String isbn, Model model) {
        Book book = library.getBook(new Isbn(isbn));
        viewCounter.increment(book.getIsbn().value());
        model.addAttribute("row", row(book));
        model.addAttribute("hasCover", covers.find(book.getIsbn()).isPresent());
        return "books/view";
    }

    /**
     * Задание 4: удаление из таблицы кнопкой с hx-delete. Успех — пустой ответ 200: HTMX заменяет
     * строку пустотой, и она исчезает. Нельзя удалить (активные выдачи) — та же строка с текстом ошибки.
     */
    @DeleteMapping("/books/{isbn}")
    public Object delete(@PathVariable String isbn, Model model) {
        Isbn id = new Isbn(isbn);
        try {
            library.removeBook(id);
            covers.deleteFilesOf(id);
            return ResponseEntity.ok("");
        } catch (IllegalStateException e) {
            model.addAttribute("r", row(library.getBook(id)));
            model.addAttribute("rowError", e.getMessage());
            return "books/list :: row";
        }
    }

    private BookRow row(Book book) {
        List<String> names = book.getAuthors().stream().map(Author::getName).sorted().toList();
        return new BookRow(book, String.join(", ", names), library.availableCopies(book.getIsbn()));
    }
}
