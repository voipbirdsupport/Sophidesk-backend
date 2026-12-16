package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.CustomerProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CustomerIdentityTest {
    private CustomerProfile empty() {
        return new CustomerProfile(UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, null, 0);
    }

    @Test
    void incomingCallPrefillsPrimaryPhone() {
        var p = CustomerIdentity.observed(empty(), PhoneNormalizer.normalize("0501234567"), null, false);
        assertEquals("+971501234567", p.phone1());
        assertNull(p.whatsapp1());
    }

    @Test
    void whatsappAndCallShareSameIdentifier() {
        var p = CustomerIdentity.observed(empty(), "+971501234567", null, true);
        assertEquals(p.phone1(), p.whatsapp1());
        assertEquals(1, CustomerIdentity.identifiers(p).size());
    }

    @Test
    void allFourNumbersAndEmailResolveThroughUnifiedIdentifierSet() {
        var p = new CustomerProfile(UUID.randomUUID(), UUID.randomUUID(), "Name", "name@example.com", "+971501234567", "+971501234568", "+971501234569", "+971501234570", 0);
        assertEquals(5, CustomerIdentity.identifiers(p).size());
        for (String n : List.of(p.phone1(), p.phone2(), p.whatsapp1(), p.whatsapp2()))
            assertTrue(CustomerIdentity.identifiers(p).contains(new CustomerIdentity.Identifier("PHONE", n)));
    }

    @Test
    void emailIsNormalizedAndOptionalPhonesStayEmpty() {
        var p = CustomerIdentity.observed(empty(), null, CustomerIdentity.email(" USER@EXAMPLE.COM "), false);
        assertEquals("user@example.com", p.email());
        assertNull(p.phone1());
        assertNull(p.phone2());
    }

    @Test
    void conflictingProfilesAreNeverSilentlyMerged() {
        assertThrows(ApiException.class, () -> CustomerIdentity.match(UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    void observedDataDoesNotOverwritePopulatedSlots() {
        var p = new CustomerProfile(UUID.randomUUID(), UUID.randomUUID(), "Name", "name@example.com", "+971501234567", "+971501234568", "+971501234569", "+971501234570", 0);
        assertEquals(p, CustomerIdentity.observed(p, "+971501234571", "new@example.com", true));
    }
}
