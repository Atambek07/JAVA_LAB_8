package kg.course.library.repository;

import kg.course.library.entity.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Репозиторий учётных записей (ЛР 6, таблица {@code users}).
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /** Учётная запись по имени пользователя (вместе с читателем — нужен номер билета для JWT). */
    @EntityGraph(attributePaths = "reader")
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    /** ЛР 8, доп. задание: учётная запись читателя по номеру билета — кому слать личное уведомление. */
    Optional<User> findByReaderCardNumber(String cardNumber);
}
