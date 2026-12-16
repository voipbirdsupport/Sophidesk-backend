package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.IdentityDtos.PasswordReset;
import com.voipbird.omnicrm.dto.IdentityDtos.UserCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {
    private final UserService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserView create(@Valid @RequestBody UserCreate r) {
        return service.create(r);
    }

    @GetMapping("/{id}")
    public UserView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public PageResponse<UserView> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(page, size);
    }

    @PutMapping("/{id}")
    public UserView update(@PathVariable UUID id, @Valid @RequestBody UserUpdate r) {
        return service.update(id, r);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @PostMapping("/{id}/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable UUID id, @Valid @RequestBody PasswordReset r) {
        service.resetPassword(id, r);
    }
}
