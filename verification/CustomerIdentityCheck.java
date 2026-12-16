import com.voipbird.omnicrm.model.CustomerProfile;
import com.voipbird.omnicrm.util.*;
import com.voipbird.omnicrm.exception.ApiException;

import java.util.*;

public class CustomerIdentityCheck {
    static int checks = 0;

    static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("Check " + checks);
    }

    static void reject(Runnable r) {
        checks++;
        try {
            r.run();
            throw new AssertionError("Expected conflict " + checks);
        } catch (ApiException expected) {
        }
    }

    public static void main(String[] args) {
        UUID id = UUID.randomUUID(), department = UUID.randomUUID();
        var p = new CustomerProfile(id, department, null, null, null, null, null, null, 0);
        String phone = PhoneNormalizer.normalize("050 123 4567"), second = PhoneNormalizer.normalize("00971501234568");
        check(phone.equals("+971501234567"));
        check(second.equals("+971501234568"));
        var call = CustomerIdentity.observed(p, phone, null, false);
        check(call.phone1().equals(phone));
        check(call.whatsapp1() == null);
        check(call.email() == null);
        var wa = CustomerIdentity.observed(call, phone, null, true);
        check(wa.phone1().equals(phone));
        check(wa.whatsapp1().equals(phone));
        check(CustomerIdentity.identifiers(wa).size() == 1);
        var linked = CustomerIdentity.observed(wa, second, CustomerIdentity.email(" Example@Example.COM "), true);
        check(linked.phone2().equals(second));
        check(linked.whatsapp2().equals(second));
        check(linked.email().equals("example@example.com"));
        check(CustomerIdentity.identifiers(linked).size() == 3);
        var full = new CustomerProfile(id, department, "Customer", "example@example.com", phone, second, "+971501234569", "+971501234570", 3);
        var aliases = CustomerIdentity.identifiers(full);
        check(aliases.size() == 5);
        for (String number : List.of(phone, second, "+971501234569", "+971501234570"))
            check(aliases.contains(new CustomerIdentity.Identifier("PHONE", number)));
        check(aliases.contains(new CustomerIdentity.Identifier("EMAIL", "example@example.com")));
        check(CustomerIdentity.match(id, null).equals(id));
        check(CustomerIdentity.match(null, id).equals(id));
        check(CustomerIdentity.match(id, id).equals(id));
        check(CustomerIdentity.match(null, null) == null);
        reject(() -> CustomerIdentity.match(id, UUID.randomUUID()));
        check(CustomerIdentity.observed(full, "+971501234571", "new@example.com", true).equals(full));
        var email = CustomerIdentity.observed(p, null, "test@example.com", false);
        check(email.phone1() == null);
        check(CustomerIdentity.identifiers(email).size() == 1);
        check(CustomerIdentity.observed(email, phone, null, false).phone1().equals(phone));
        check(CustomerIdentity.email("  ") == null);
        check(CustomerIdentity.text("   ") == null);
        reject(() -> PhoneNormalizer.normalize("123"));
        System.out.println("Customer identity policy: " + checks + " checks passed");
    }
}
