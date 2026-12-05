package kg.course.library.service;

import kg.course.library.InvalidRefreshTokenException;
import kg.course.library.ReaderCategory;
import kg.course.library.entity.Reader;
import kg.course.library.entity.RefreshToken;
import kg.course.library.entity.Role;
import kg.course.library.entity.User;
import kg.course.library.repository.ReaderRepository;
import kg.course.library.repository.RefreshTokenRepository;
import kg.course.library.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Регистрация, вход и токены обновления (ЛР 6, задания 2–3 и доп. задание).
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final ReaderRepository readerRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final Duration refreshTtl;

    public AuthService(UserRepository userRepository,
                       ReaderRepository readerRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService,
                       @Value("${app.jwt.refresh-ttl}") Duration refreshTtl) {
        this.userRepository = userRepository;
        this.readerRepository = readerRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.refreshTtl = refreshTtl;
    }

    /**
     * Задание 2: читатель с автономером билета + пользователь READER в одной транзакции.
     * Ошибка на любом шаге откатывает обе вставки. Занятое имя — 409.
     */
    @Transactional
    public User registerReader(String username, String password, String fullName, ReaderCategory category) {
        requireFreeUsername(username);
        // saveAndFlush: INSERT сразу, чтобы дубликат номера (гонка с POST /api/readers) упал здесь же → 409
        Reader reader = readerRepository.saveAndFlush(new Reader(nextFreeCardNumber(), fullName, category));
        return userRepository.save(new User(username, passwordEncoder.encode(password), Role.READER, reader));
    }

    /** Задание 2: библиотекаря создаёт только администратор (URL-правило + защита метода). */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public User createLibrarian(String username, String password) {
        requireFreeUsername(username);
        return userRepository.save(new User(username, passwordEncoder.encode(password), Role.LIBRARIAN, null));
    }

    /**
     * Задание 3: проверка через AuthenticationManager. Неверное имя и неверный пароль
     * дают одно и то же BadCredentialsException → одинаковый ответ 401.
     */
    @Transactional
    public TokenPair login(String username, String password) {
        // BCrypt бросает IllegalArgumentException (→ 400) на паролях длиннее 72 байт;
        // такой пароль заведомо не совпадёт ни с одним хешем — отвечаем как на неверный пароль (401)
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadCredentialsException("Неверное имя пользователя или пароль");
        }
        authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("Неверное имя пользователя или пароль"));
        return issueTokens(user);
    }

    /** Доп. задание: новая пара токенов; использованный refresh-токен удаляется (одноразовый). */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public TokenPair refresh(String rawRefreshToken) {
        RefreshToken stored = refreshTokenRepository.findByTokenHash(sha256(rawRefreshToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        refreshTokenRepository.delete(stored);
        if (stored.isExpired(Instant.now()) || !stored.getUser().isEnabled()) {
            throw new InvalidRefreshTokenException();
        }
        return issueTokens(stored.getUser());
    }

    /** Доп. задание: отзыв всех refresh-токенов пользователя. Возвращает число отозванных. */
    @Transactional
    public int logout(String username) {
        return userRepository.findByUsername(username)
                .map(user -> refreshTokenRepository.deleteAllByUserId(user.getId()))
                .orElse(0);
    }

    private TokenPair issueTokens(User user) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String rawRefresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokenRepository.save(new RefreshToken(user, sha256(rawRefresh), Instant.now().plus(refreshTtl)));
        return new TokenPair(jwtService.issueAccessToken(user), "Bearer", jwtService.accessTtlSeconds(),
                rawRefresh, refreshTtl.toSeconds());
    }

    /** ЛР 8: номер билета читателя по имени пользователя веб-сессии (у LIBRARIAN/ADMIN — пусто). */
    @Transactional(readOnly = true)
    public java.util.Optional<String> cardNumberOf(String username) {
        return userRepository.findByUsername(username).map(User::getCardNumber);
    }

    private void requireFreeUsername(String username) {
        if (userRepository.existsByUsername(username)) {
            throw new IllegalStateException("Имя пользователя " + username + " уже занято");
        }
    }

    /** Номер билета R-00001…R-99999 из последовательности; занятые вручную номера пропускаются. */
    private String nextFreeCardNumber() {
        while (true) {
            long next = readerRepository.nextCardSequence();
            if (next > 99_999) {
                throw new IllegalStateException("Закончились номера читательских билетов");
            }
            String cardNumber = "R-%05d".formatted(next);
            if (!readerRepository.existsById(cardNumber)) {
                return cardNumber;
            }
        }
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 недоступен в JVM", e);
        }
    }
}
