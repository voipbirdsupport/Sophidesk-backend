package com.voipbird.omnicrm.model;

import jakarta.persistence.*;
import lombok.Getter;
import java.math.BigDecimal;

@Entity
@Table(name = "inventory_items")
@Getter
public class InventoryItem extends BaseEntity {
    public enum Currency { AED, USD, INR, PKR }

    @Column(nullable = false, length = 160)
    private String product;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal rate;

    protected InventoryItem() {}

    public InventoryItem(String product, Currency currency, BigDecimal rate) {
        revise(product,currency,rate);
    }

    public void revise(String product, Currency currency, BigDecimal rate) {
        this.product = product.strip();
        this.currency = currency;
        this.rate = rate.setScale(2);
    }
}
