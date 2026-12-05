package kg.course.library.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Arrays;
import java.util.List;

/**
 * ЛР 8, задание 3: объект HTML-формы книги (th:object / th:field). Обычный JavaBean с
 * геттерами и сеттерами: Thymeleaf и привязка данных Spring читают и пишут свойства через них.
 * Авторы вводятся одной строкой через запятую.
 */
public class BookForm {

    @NotBlank(message = "Укажите ISBN")
    private String isbn;

    @NotBlank(message = "Укажите название")
    @Size(max = 255, message = "Название не длиннее 255 символов")
    private String title;

    @NotBlank(message = "Укажите хотя бы одного автора")
    private String authors;

    @NotNull(message = "Укажите год")
    @Min(value = 1450, message = "Год не раньше 1450")
    @Max(value = 2100, message = "Год не позже 2100")
    private Integer year;

    @NotNull(message = "Укажите количество экземпляров")
    @Min(value = 1, message = "Не меньше одного экземпляра")
    private Integer copies = 1;

    /** Версия книги на момент открытия формы — для оптимистической блокировки (ЛР 5). */
    private Integer version;

    public List<String> authorList() {
        return Arrays.stream(authors == null ? new String[0] : authors.split(","))
                .map(String::trim).filter(a -> !a.isEmpty()).toList();
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAuthors() {
        return authors;
    }

    public void setAuthors(String authors) {
        this.authors = authors;
    }

    public Integer getYear() {
        return year;
    }

    public void setYear(Integer year) {
        this.year = year;
    }

    public Integer getCopies() {
        return copies;
    }

    public void setCopies(Integer copies) {
        this.copies = copies;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
