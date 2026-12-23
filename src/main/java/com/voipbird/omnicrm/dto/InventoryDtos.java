package com.voipbird.omnicrm.dto;

import com.voipbird.omnicrm.model.InventoryItem;
import com.voipbird.omnicrm.model.InventoryItem.Currency;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public final class InventoryDtos {
    private InventoryDtos() {}

    public record CreateItem(
        @NotBlank @Size(max = 160) String product,
        @NotNull @Pattern(regexp = "AED|USD|INR|PKR") String currency,
        @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal rate
    ) {}

    public record ItemView(UUID id, String product, Currency currency, String rate, long version) {
        public static ItemView from(InventoryItem item) {
            return new ItemView(item.getId(), item.getProduct(), item.getCurrency(), item.getRate().toPlainString(), item.getVersion());
        }
    }
}
