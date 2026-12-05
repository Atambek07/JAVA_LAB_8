package kg.course.library.web;

import kg.course.library.repository.ReportRepository;
import kg.course.library.service.OverdueReportService;
import kg.course.library.service.ViewCounter;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * ЛР 8: страница «Отчёты» (LIBRARIAN, ADMIN) — готовые отчёты ЛР 4–7 (решение пользователя).
 * Скачивание CSV — свой адрес страницы: /api/reports/files требует JWT, а у браузера только сессия.
 * Защита от обхода каталогов та же — {@link OverdueReportService#resolveFile}.
 */
@Controller
public class ReportsPageController {

    private final ReportRepository reports;
    private final ViewCounter viewCounter;
    private final OverdueReportService overdueReports;

    public ReportsPageController(ReportRepository reports, ViewCounter viewCounter,
                                 OverdueReportService overdueReports) {
        this.reports = reports;
        this.viewCounter = viewCounter;
        this.overdueReports = overdueReports;
    }

    @GetMapping("/reports")
    public String page(Model model) {
        model.addAttribute("top", reports.topBooks(5));
        model.addAttribute("byCategory", reports.loansByCategory());
        model.addAttribute("views", viewCounter.snapshot());
        model.addAttribute("files", overdueReports.listFiles());
        return "reports/index";
    }

    @GetMapping("/reports/files/{name}")
    public ResponseEntity<Resource> download(@PathVariable String name) {
        Path file = overdueReports.resolveFile(name);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.getFileName().toString(), StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(file));
    }
}
