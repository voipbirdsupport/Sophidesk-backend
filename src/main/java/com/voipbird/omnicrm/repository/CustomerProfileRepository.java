package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.CustomerProfile;
import com.voipbird.omnicrm.util.CustomerIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class CustomerProfileRepository {
    private static final RowMapper<CustomerProfile> ROW = (rs, n) -> new CustomerProfile(rs.getObject("id", UUID.class), rs.getObject("department_id", UUID.class), rs.getString("name"), rs.getString("email"), rs.getString("phone1"), rs.getString("phone2"), rs.getString("whatsapp1"), rs.getString("whatsapp2"), rs.getLong("version"));
    private final JdbcTemplate jdbc;

    public CustomerProfile get(UUID id) {
        return id == null ? null : jdbc.query("SELECT * FROM customer_profiles WHERE id=?", ROW, id).stream().findFirst().orElse(null);
    }

    public UUID find(UUID dept, String kind, String value) {
        if (value == null) return null;
        return jdbc.query("SELECT customer_id FROM customer_identifiers WHERE department_id=? AND kind=? AND value=?", (rs, n) -> rs.getObject(1, UUID.class), dept, kind, value).stream().findFirst().orElse(null);
    }

    /**
     * Caller holds the department routing lock. All alias writes are transactional.
     */
    public CustomerProfile resolve(UUID dept, String phone, String rawEmail, boolean whatsapp) {
        String email = CustomerIdentity.email(rawEmail);
        UUID id = CustomerIdentity.match(find(dept, "PHONE", phone), find(dept, "EMAIL", email));
        if (id == null && phone == null && email == null) return null;
        if (id == null) {
            var fresh = new CustomerProfile(UUID.randomUUID(), dept, null, null, null, null, null, null, 0);
            return create(CustomerIdentity.observed(fresh, phone, email, whatsapp));
        }
        var current = get(id);
        var next = CustomerIdentity.observed(current, phone, email, whatsapp);
        return current.equals(next) ? current : replace(next);
    }

    public CustomerProfile create(CustomerProfile p) {
        checkAliases(p);
        jdbc.update("INSERT INTO customer_profiles(id,department_id,name,email,phone1,phone2,whatsapp1,whatsapp2) VALUES (?,?,?,?,?,?,?,?)", p.id(), p.departmentId(), p.name(), p.email(), p.phone1(), p.phone2(), p.whatsapp1(), p.whatsapp2());
        writeAliases(p);
        return get(p.id());
    }

    public CustomerProfile replace(CustomerProfile p) {
        checkAliases(p);
        if (jdbc.update("UPDATE customer_profiles SET name=?,email=?,phone1=?,phone2=?,whatsapp1=?,whatsapp2=?,version=version+1,updated_at=now() WHERE id=? AND department_id=? AND version=?", p.name(), p.email(), p.phone1(), p.phone2(), p.whatsapp1(), p.whatsapp2(), p.id(), p.departmentId(), p.version()) != 1)
            throw ApiException.conflict("Customer details changed; reload before saving");
        jdbc.update("DELETE FROM customer_identifiers WHERE customer_id=?", p.id());
        writeAliases(p);
        return get(p.id());
    }

    private void checkAliases(CustomerProfile p) {
        for (var a : CustomerIdentity.identifiers(p)) {
            UUID owner = find(p.departmentId(), a.kind(), a.value());
            if (owner != null && !owner.equals(p.id()))
                throw ApiException.conflict("A phone number or email already belongs to another customer in this department. Review the existing customer; no records were merged.");
        }
    }

    private void writeAliases(CustomerProfile p) {
        for (var a : CustomerIdentity.identifiers(p))
            jdbc.update("INSERT INTO customer_identifiers(department_id,customer_id,kind,value) VALUES (?,?,?,?)", p.departmentId(), p.id(), a.kind(), a.value());
    }

    /**
     * Trusted classification may fill missing details, never overwrite manually saved details.
     */
    public boolean canLinkPhone(UUID profile, UUID dept, String phone) {
        if (phone == null) return true;
        UUID owner = find(dept, "PHONE", phone);
        if (owner != null) return owner.equals(profile);
        var p = get(profile);
        return p == null || p.phone1() == null || p.phone2() == null;
    }

    public CustomerProfile enrich(UUID id, String phone, String name) {
        var p = get(id);
        if (p == null) return null;
        String allowed = canLinkPhone(id, p.departmentId(), phone) ? phone : null;
        var q = CustomerIdentity.observed(p, allowed, null, false);
        if (q.name() == null && CustomerIdentity.text(name) != null)
            q = new CustomerProfile(q.id(), q.departmentId(), name, q.email(), q.phone1(), q.phone2(), q.whatsapp1(), q.whatsapp2(), q.version());
        return q.equals(p) ? p : replace(q);
    }

    /**
     * Transfer is explicit, admin-only. Existing destination profile wins; conflicts are not merged.
     */
    public CustomerProfile transfer(UUID id, UUID dept) {
        var p = get(id);
        if (p == null) return null;
        Set<UUID> owners = new HashSet<>();
        for (var a : CustomerIdentity.identifiers(p)) {
            UUID owner = find(dept, a.kind(), a.value());
            if (owner != null) owners.add(owner);
        }
        if (owners.size() > 1)
            throw ApiException.conflict("Destination has conflicting customer profiles; review before transfer");
        if (!owners.isEmpty()) return get(owners.iterator().next());
        return create(new CustomerProfile(UUID.randomUUID(), dept, p.name(), p.email(), p.phone1(), p.phone2(), p.whatsapp1(), p.whatsapp2(), 0));
    }
}
