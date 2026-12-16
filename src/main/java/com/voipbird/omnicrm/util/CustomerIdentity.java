package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.CustomerProfile;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class CustomerIdentity {
    private CustomerIdentity() {
    }

    public static String text(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    public static String email(String s) {
        String v = text(s);
        return v == null ? null : v.toLowerCase(Locale.ROOT);
    }

    public static Set<Identifier> identifiers(CustomerProfile p) {
        Set<Identifier> out = new LinkedHashSet<>();
        for (String s : new String[]{p.phone1(), p.phone2(), p.whatsapp1(), p.whatsapp2()})
            if (s != null) out.add(new Identifier("PHONE", s));
        if (p.email() != null) out.add(new Identifier("EMAIL", p.email()));
        return out;
    }

    public static UUID match(UUID phone, UUID email) {
        if (phone != null && email != null && !phone.equals(email))
            throw ApiException.conflict("Phone and email belong to different customer profiles; review before linking");
        return phone == null ? email : phone;
    }

    public static CustomerProfile observed(CustomerProfile p, String phone, String email, boolean whatsapp) {
        String p1 = p.phone1(), p2 = p.phone2(), w1 = p.whatsapp1(), w2 = p.whatsapp2();
        if (phone != null) {
            if (p1 == null) p1 = phone;
            else if (!phone.equals(p1) && p2 == null && !phone.equals(w1) && !phone.equals(w2)) p2 = phone;
            if (whatsapp && !phone.equals(w1) && !phone.equals(w2)) {
                if (w1 == null) w1 = phone;
                else if (w2 == null) w2 = phone;
            }
        }
        return new CustomerProfile(p.id(), p.departmentId(), p.name(), p.email() == null ? email : p.email(), p1, p2, w1, w2, p.version());
    }

    public record Identifier(String kind, String value) {
    }
}
