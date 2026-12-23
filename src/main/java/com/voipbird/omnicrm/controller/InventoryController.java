package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.InventoryDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.InventoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/items")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService inventory;

    @GetMapping
    public PageResponse<ItemView> list(@RequestParam(defaultValue = "") @Size(max = 160) String search,
                                       @RequestParam(defaultValue = "0") @Min(0) int page,
                                       @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return inventory.list(search, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ItemView create(@Valid @RequestBody CreateItem input) {
        return inventory.create(input);
    }
}
