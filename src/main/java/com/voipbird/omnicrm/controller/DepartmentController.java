package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.IdentityDtos.CatalogCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogView;
import com.voipbird.omnicrm.dto.IdentityDtos.UserView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.DepartmentService;
import com.voipbird.omnicrm.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/departments")
@RequiredArgsConstructor
public class DepartmentController {
    private final DepartmentService service;
    private final UserService users;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogView create(@Valid @RequestBody CatalogCreate r) {
        return service.create(r);
    }

    @GetMapping("/{id}")
    public CatalogView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public PageResponse<CatalogView> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(page, size);
    }

    @PutMapping("/{id}")
    public CatalogView update(@PathVariable UUID id, @Valid @RequestBody CatalogUpdate r) {
        return service.update(id, r);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @PutMapping("/{id}/users/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addUser(@PathVariable UUID id, @PathVariable UUID userId) {
        users.setDepartment(userId, id, true);
    }

    @DeleteMapping("/{id}/users/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeUser(@PathVariable UUID id, @PathVariable UUID userId) {
        users.setDepartment(userId, id, false);
    }

    @GetMapping("/{id}/users")
    public PageResponse<UserView> members(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return users.departmentMembers(id, page, size);
    }

}
