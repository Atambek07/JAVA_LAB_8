package kg.course.library.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * ЛР 8, задание 5: своя страница входа (formLogin обрабатывает POST /login сам)
 * и корень сайта.
 */
@Controller
public class LoginPageController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/books";
    }
}
