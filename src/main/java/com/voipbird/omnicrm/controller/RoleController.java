package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.IdentityDtos.RoleCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.RoleUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.RoleView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
public class RoleController {
    private final RoleService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoleView create(@Valid @RequestBody RoleCreate r) {
        return service.create(r);
    }

    @GetMapping("/{id}")
    public RoleView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public PageResponse<RoleView> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(page, size);
    }

    @PutMapping("/{id}")
    public RoleView update(@PathVariable UUID id, @Valid @RequestBody RoleUpdate r) {
        return service.update(id, r);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
