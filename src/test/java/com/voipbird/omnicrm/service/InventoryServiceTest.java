package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.InventoryDtos.CreateItem;
import com.voipbird.omnicrm.model.InventoryItem;
import com.voipbird.omnicrm.repository.InventoryItemRepository;
import jakarta.validation.Validation;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryServiceTest {
    @ParameterizedTest
    @ValueSource(strings = {"AED", "USD", "PKR"})
    void createsAndAuditsEachCurrency(String currency) {
        var repo = mock(InventoryItemRepository.class);
        var audit = mock(AuditService.class);
        var service = new InventoryService(repo, audit);
        var result = service.create(new CreateItem("  IP Phone  ", currency, new BigDecimal("145.5")));
        assertEquals("IP Phone", result.product());
        assertEquals(currency, result.currency().name());
        assertEquals("145.50", result.rate());
        verify(repo).saveAndFlush(any(InventoryItem.class));
        verify(audit).record("CREATE", "INVENTORY_ITEM", result.id());
    }

    @Test void validatesInputBeforeSaving() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new CreateItem("Cable", "AED", BigDecimal.ZERO)).isEmpty());
            assertEquals(3, validator.validate(new CreateItem(" ", "GBP", BigDecimal.ONE.negate())).size());
            for (String invalid : new String[]{"1.001", "1000000000000"}) {
                assertFalse(validator.validate(new CreateItem("Cable", "USD", new BigDecimal(invalid))).isEmpty());
            }
        }
    }
}
