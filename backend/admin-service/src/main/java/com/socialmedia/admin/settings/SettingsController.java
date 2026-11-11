package com.socialmedia.admin.settings;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/settings")
@PreAuthorize("hasAuthority('PERM_settings.manage')")
public class SettingsController {
    private final SettingsService service;
    public SettingsController(SettingsService service) { this.service = service; }

    public record Change(@NotNull Integer value, @NotBlank @Size(min = 3, max = 500) String reason) {}

    @GetMapping
    public List<Map<String, Object>> list() { return service.list(); }

    @PutMapping("/{key}")
    public List<Map<String, Object>> set(@PathVariable String key, @Valid @RequestBody Change c, @AuthenticationPrincipal AdminPrincipal a) {
        service.set(key, c.value(), c.reason(), a);
        return service.list();
    }
}
