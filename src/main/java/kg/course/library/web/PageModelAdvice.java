package kg.course.library.web;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * ЛР 8, задание 5: общие данные всех страниц.
 * {@code csrfHeaders} — JSON для атрибута {@code hx-headers} на {@code <body>}: HTMX добавляет
 * CSRF-заголовок к каждому своему запросу (POST, DELETE), иначе веб-цепочка ответит 403.
 */
@ControllerAdvice
public class PageModelAdvice {

    @ModelAttribute("csrfHeaders")
    public String csrfHeaders(CsrfToken token) {
        // в API-цепочке CSRF выключен — токена нет, атрибут просто не выводится
        return token == null ? null : "{\"" + token.getHeaderName() + "\": \"" + token.getToken() + "\"}";
    }
}
