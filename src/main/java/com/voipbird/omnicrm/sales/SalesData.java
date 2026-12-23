package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.exception.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

public final class SalesData {
    private SalesData() {}
    public record Customer(
        @NotBlank @Size(max=160) String name, @NotNull @Pattern(regexp="Business|Individual") String type,
        @Size(max=160) String company, @Email @Size(max=254) String email, @Size(max=40) String phone,
        @NotNull @Pattern(regexp="AED|USD|INR|PKR") String currency,
        @NotNull @Digits(integer=12,fraction=2) BigDecimal balance,
        @NotNull @Size(max=80) Map<@NotBlank @Size(max=50) String,@NotNull @Size(max=2000) String> fields,
        @NotNull @Size(max=30) List<@NotNull @Size(max=10) Map<@NotBlank @Size(max=40) String,@NotNull @Size(max=254) String>> contacts
    ) {
        public Map<String,String> billing() {
            var result = new LinkedHashMap<String,String>();
            result.put("name",name);
            result.put("company",company);
            result.put("email",email);
            result.put("phone",phone);
            fields.forEach((key,value)->{
                if(key.startsWith("bill_") || key.equals("arabic") || key.equals("tin")) result.put(key,value);
            });
            return result;
        }
    }

    public record Company(
        @NotBlank @Size(max=160) String name, @Size(max=800) String address,
        @Size(max=60) String trn, @Size(max=254) @Email String email, @Size(max=50) String phone,
        @Size(max=150) String bank, @Size(max=160) String beneficiary, @Size(max=80) String account,
        @Size(max=50) String iban, @Size(max=30) String swift, @Pattern(regexp="AED|USD|INR|PKR") String currency,
        @Size(max=3000) String terms, @Size(max=350000) String logo
    ) {
        public void validateLogo() {
            if(logo==null || logo.isEmpty()) return;
            if(!logo.startsWith("data:image/png;base64,")) throw ApiException.bad("Use a PNG logo");
            try {
                var bytes=Base64.getDecoder().decode(logo.substring(22));
                try(var stream=new javax.imageio.stream.MemoryCacheImageInputStream(new java.io.ByteArrayInputStream(bytes))){
                    var reader=javax.imageio.ImageIO.getImageReadersByFormatName("png").next();
                    try {
                        reader.setInput(stream);
                        if(reader.getWidth(0)>1600 || reader.getHeight(0)>1600) throw ApiException.bad("Logo exceeds 1600 pixels");
                        reader.read(0);
                    } finally {reader.dispose();}
                }
            } catch(java.io.IOException | IllegalArgumentException ex) {throw ApiException.bad("Invalid PNG logo");}
        }
    }

    public record Line(
        @NotBlank @Size(max=160) String product, @Size(max=2000) String description,
        @NotNull @Positive @Digits(integer=6,fraction=2) BigDecimal quantity,
        @NotNull @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal rate,
        @NotNull @PositiveOrZero @Max(100) @Digits(integer=3,fraction=2) BigDecimal discount,
        @NotNull @PositiveOrZero @Max(100) @Digits(integer=3,fraction=2) BigDecimal tax
    ) {
        BigDecimal amount(boolean inclusive) {
            var net=quantity.multiply(rate).multiply(BigDecimal.ONE.subtract(discount.movePointLeft(2)))
                .setScale(2,RoundingMode.HALF_UP);
            return inclusive?net:net.add(net.multiply(tax.movePointLeft(2)).setScale(2,RoundingMode.HALF_UP));
        }
    }

    public record Estimate(
        @NotNull UUID customerId, @NotNull LocalDate date, LocalDate expiry,
        @Size(max=100) String reference, @Size(max=160) String salesperson, @Size(max=160) String project,
        @Size(max=400) String subject, @Size(max=3000) String notes, @Size(max=3000) String terms,
        @NotNull @Pattern(regexp="AED|USD|INR|PKR") String currency, boolean inclusive,
        @NotEmpty @Size(max=100) List<@NotNull @Valid Line> lines
    ) {
        public BigDecimal total() {
            if(expiry!=null && expiry.isBefore(date)) throw ApiException.bad("Expiry must be on or after the estimate date");
            return lines.stream().map(line->line.amount(inclusive)).reduce(BigDecimal.ZERO,BigDecimal::add);
        }
    }

    public record Invoice(@NotNull @Valid Estimate document, @NotNull LocalDate due,
                          @NotNull @Size(max=60) String mode) {
        public BigDecimal total() {
            if(due.isBefore(document.date())) throw ApiException.bad("Due date cannot precede the invoice date.");
            var total=document.total();
            if(total.signum()<=0) throw ApiException.bad("Invoice total must be positive.");
            return total;
        }
    }

    public record Payment(@NotNull @Positive @Digits(integer=24,fraction=2) BigDecimal amount,
                          @NotNull LocalDate date, @NotBlank @Size(max=60) String method,
                          @Size(max=120) String reference) {}
}
