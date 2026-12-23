package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.model.InventoryItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, UUID> {
    Page<InventoryItem> findByProductContainingIgnoreCase(String product, Pageable pageable);
}
