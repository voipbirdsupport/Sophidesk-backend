package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.sales.SalesData.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class SalesDataTest {
    private final JsonMapper mapper=JsonMapper.builder().build();
    private final String draft="""
        {"customerId":"00000000-0000-0000-0000-000000000001","date":"2026-12-23","currency":"AED","inclusive":false,
        "lines":[{"product":"Phone","quantity":"2","rate":"230","discount":"0","tax":"5"},
                 {"product":"Cable","quantity":"1","rate":"100","discount":"10","tax":"5"}]}
        """;

    @Test void pricesAndDatesRoundTrip() {
        var estimate=mapper.readValue(draft,Estimate.class);
        assertEquals(new BigDecimal("577.50"),estimate.total());
        assertTrue(mapper.writeValueAsString(estimate).contains("2026-12-23"));
        var inclusive=mapper.readValue(draft.replace("false","true"),Estimate.class);
        assertEquals(new BigDecimal("550.00"),inclusive.total());
    }

    @Test void expiryCannotPrecedeIssue() {
        var estimate=mapper.readValue(draft.replace("\"lines\"","\"expiry\":\"2026-01-01\",\"lines\""),Estimate.class);
        assertThrows(ApiException.class,estimate::total);
    }

    @Test void privateFieldsStayOffDocuments() {
        var customer=mapper.readValue("""
            {"name":"Example","fields":{"remarks":"internal","bill_city":"Dubai","ship_city":"Other"}}
            """,Customer.class);
        assertEquals("Dubai",customer.billing().get("bill_city"));
        assertFalse(customer.billing().containsKey("remarks"));
        assertFalse(customer.billing().containsKey("ship_city"));
    }

    @Test void rejectsExternalOrInvalidLogo() {
        for(var logo:List.of("https://example.org/image","data:image/png;base64,AAAA")) {
            var company=mapper.readValue("{\"logo\":\""+logo+"\"}",Company.class);
            assertThrows(ApiException.class,company::validateLogo);
        }
    }

    @Test void invoiceUsesEstimatePricingAndChecksDueDate() {
        var estimate=mapper.readValue(draft,Estimate.class);
        var invoice=new Invoice(estimate,estimate.date(),"Cash");
        assertEquals(new BigDecimal("577.50"), invoice.total());
        assertThrows(ApiException.class,()->new Invoice(estimate,estimate.date().minusDays(1),"").total());
        var free=mapper.readValue(draft.replace("230","0").replace("100","0"),Estimate.class);
        assertThrows(ApiException.class,()->new Invoice(free,free.date(),"").total());
    }

    @Test void paymentRequiresPositiveAmountAndTwoDecimalPrecision(){
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var validator=factory.getValidator();
            for(String invalid:List.of("0","-1","0.001")){
                assertFalse(validator.validate(new Payment(new BigDecimal(invalid),java.time.LocalDate.now(),"Cash","")).isEmpty());
            }
        }
    }
}
