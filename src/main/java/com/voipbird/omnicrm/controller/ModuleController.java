package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.dto.IdentityDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/modules") @RequiredArgsConstructor
public class ModuleController {
    private final ModuleService service;
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public CatalogView create(@Valid @RequestBody CatalogCreate r){return service.create(r);}
    @GetMapping("/{id}") public CatalogView get(@PathVariable UUID id){return service.get(id);}
    @GetMapping public PageResponse<CatalogView> list(@RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){return service.list(page,size);}
    @PutMapping("/{id}") public CatalogView update(@PathVariable UUID id,@Valid @RequestBody CatalogUpdate r){return service.update(id,r);}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID id){service.delete(id);}

}
