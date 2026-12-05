package kg.course.library.service;

/**
 * ЛР 8, задание 7: событие приложения «книга выдана / возвращена». Публикуется внутри
 * транзакции LibraryService, рассылается подписчикам {@code /topic/loans} после фиксации.
 */
public record LoanEvent(Type type, Long loanId, String isbn, String title, String cardNumber) {

    public enum Type {
        ISSUED,
        RETURNED
    }
}
