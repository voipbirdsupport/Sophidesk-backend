package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.InventoryDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.InventoryItem;
import com.voipbird.omnicrm.repository.InventoryItemRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final InventoryItemRepository items;
    private final AuditService audit;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('INVENTORY:READ')")
    public PageResponse<ItemView> list(String search, int page, int size) {
        var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var results = search.isBlank() ? items.findAll(request)
            : items.findByProductContainingIgnoreCase(search.strip(), request);
        return PageResponse.from(results.map(ItemView::from));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('INVENTORY:READ') and hasAuthority('INVENTORY:CREATE'))")
    public ItemView create(CreateItem input) {
        var item = new InventoryItem(input.product(), InventoryItem.Currency.valueOf(input.currency()), input.rate());
        return save(item, "CREATE");
    }

    private InventoryItem require(UUID id, long version) {
        var item = items.findById(id).orElseThrow(() -> ApiException.notFound("Item"));
        if (item.getVersion() != version) throw ApiException.conflict("Item changed. Refresh inventory and try again.");
        return item;
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('INVENTORY:READ') and hasAuthority('INVENTORY:UPDATE'))")
    public ItemView update(UUID id, long version, CreateItem input) {
        var item = require(id, version);
        item.revise(input.product(), InventoryItem.Currency.valueOf(input.currency()), input.rate());
        return save(item, "UPDATE");
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('INVENTORY:READ') and hasAuthority('INVENTORY:DELETE'))")
    public void delete(UUID id, long version) {
        items.delete(require(id, version));
        items.flush();
        audit.record("DELETE", "INVENTORY_ITEM", id);
    }

    private ItemView save(InventoryItem item, String action) {
        try {
            items.saveAndFlush(item);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof org.hibernate.exception.ConstraintViolationException violation
                && "uq_inventory_product_currency".equals(violation.getConstraintName())) {
                throw ApiException.conflict("This product already has a rate in " + item.getCurrency() + ".");
            }
            throw ex;
        }
        audit.record(action, "INVENTORY_ITEM", item.getId());
        return ItemView.from(item);
    }
}
