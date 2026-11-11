package com.socialmedia.admin.search;

import com.socialmedia.admin.security.AdminPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Any signed-in admin may search; which groups come back is decided per permission inside the service. */
@RestController
@RequestMapping("/search")
public class SearchController {
    private final SearchService service;
    public SearchController(SearchService service) { this.service = service; }

    @GetMapping
    public Map<String, Object> search(@RequestParam String q, @AuthenticationPrincipal AdminPrincipal actor) { return service.search(q, actor); }
}
