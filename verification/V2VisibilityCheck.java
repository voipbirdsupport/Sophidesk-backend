import com.voipbird.omnicrm.model.*;
import com.voipbird.omnicrm.security.*;
import com.voipbird.omnicrm.exception.ApiException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.*;

class V2VisibilityCheck {
    static void id(BaseEntity e, UUID id) throws Exception {
        var f = BaseEntity.class.getDeclaredField("id");
        f.setAccessible(true);
        f.set(e, id);
    }

    static void auth(UUID who, UUID dept, boolean admin) {
        var p = new CustomUserDetails(who, UUID.randomUUID(), "test", "Test", null, true, 0, Set.of(new SimpleGrantedAuthority(admin ? "ROLE_SUPER_ADMIN" : "TICKETS:READ")), Set.of(dept));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p, null, p.getAuthorities()));
    }

    static void denied(Runnable r) {
        try {
            r.run();
            throw new AssertionError("Access should be denied");
        } catch (ApiException expected) {
        }
    }

    public static void main(String[] args) throws Exception {
        var zakir = UUID.randomUUID();
        var waqas = UUID.randomUUID();
        var dept = UUID.randomUUID();
        var d = new Department();
        id(d, dept);
        d.setActive(true);
        var u = new AppUser();
        id(u, zakir);
        var t = new Ticket();
        id(t, UUID.randomUUID());
        t.setDepartment(d);
        var access = new TicketAccess(null, null);
        auth(zakir, dept, false);
        denied(() -> access.ticket(t));
        t.setAssignedUser(u);
        access.ticket(t);
        auth(waqas, dept, false);
        denied(() -> access.ticket(t));
        auth(zakir, UUID.randomUUID(), false);
        denied(() -> access.ticket(t));
        auth(waqas, dept, true);
        access.ticket(t);
        t.setAssignedUser(null);
        access.ticket(t);
        SecurityContextHolder.clearContext();
        System.out.println("V2 access: 6 checks passed");
    }
}
