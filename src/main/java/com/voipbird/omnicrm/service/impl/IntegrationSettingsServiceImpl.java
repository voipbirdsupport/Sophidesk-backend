package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.IntegrationDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.email.MailAccountPolicy;
import com.voipbird.omnicrm.model.Department;
import com.voipbird.omnicrm.model.IntegrationConfig;
import com.voipbird.omnicrm.repository.DepartmentRepository;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.IntegrationSettingsService;
import com.voipbird.omnicrm.util.CredentialCipher;
import com.voipbird.omnicrm.util.Hashing;
import com.voipbird.omnicrm.util.IntegrationSettingsPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class IntegrationSettingsServiceImpl implements IntegrationSettingsService {
    private final IntegrationConfigRepository repository;
    private final DepartmentRepository departments;
    private final CredentialCipher cipher;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional
    public Created create(Create r) {
        IntegrationSettingsPolicy.validate(r.provider(), r.settings(), r.credentials(), Set.of());
        var x = new IntegrationConfig();
        x.setProvider(r.provider());
        x.setName(r.name().trim());
        x.setDepartment(department(r.provider(), r.departmentId()));
        x.setActive(false);
        String raw = null;
        if (r.provider().channel() != null) {
            raw = Hashing.randomToken();
            x.setWebhookKeyHash(Hashing.sha256(raw));
        }
        x.getSettings().putAll(r.settings());
        repository.saveAndFlush(x);
        encrypt(x, r.credentials());
        repository.flush();
        audit.record("CREATE", "INTEGRATION", x.getId());
        return new Created(view(x), raw);
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        return view(require(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<View> list(int page, int size) {
        return PageResponse.from(repository.findAll(PageRequest.of(page, size, Sort.by("name", "id"))).map(this::view));
    }

    @Transactional
    public View update(UUID id, Update r) {
        jdbc.execute("select pg_advisory_xact_lock(740212002)");
        var x = requireLocked(id);
        if (x.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        IntegrationSettingsPolicy.validate(x.getProvider(), r.settings(), r.credentials(), r.removeCredentials());
        UUID oldDept = x.getDepartment() == null ? null : x.getDepartment().getId();
        // Keep the routing identity stable once an integration exists; create a new configuration to reroute.
        if (!Objects.equals(oldDept, r.departmentId()))
            throw ApiException.conflict("Create a new integration to change its department");
        if (r.active()) department(x.getProvider(), r.departmentId());
        if (x.getProvider() == IntegrationProvider.EMAIL_SMTP_IMAP) {
            if (MailAccountPolicy.authIdentityChanged(x.getSettings(), r.settings())) x.getCredentials().clear();
            x.getCredentials().keySet().retainAll(MailAccountPolicy.allowedSecrets(r.settings()));
        }
        x.setName(r.name().trim());
        x.setActive(r.active());
        x.getSettings().clear();
        x.getSettings().putAll(r.settings());
        r.removeCredentials().forEach(x.getCredentials()::remove);
        encrypt(x, r.credentials());
        if (x.isActive()) {
            IntegrationSettingsPolicy.validateReady(x.getProvider(), x.getSettings(), x.getCredentials().keySet());
            String accountKey = IntegrationSettingsPolicy.accountKey(x.getProvider());
            if (accountKey != null) {
                String account = x.getSettings().get(accountKey);
                if (repository.findByProviderAndActiveTrue(x.getProvider()).stream().anyMatch(other -> !other.getId().equals(id) && account.equalsIgnoreCase(other.getSettings().get(accountKey))))
                    throw ApiException.conflict("Account is already connected to another active integration");
            }
        }
        x.touch();
        repository.flush();
        audit.record("UPDATE", "INTEGRATION", id);
        return view(x);
    }

    @Transactional
    public Rotated rotate(UUID id, Rotate r) {
        var x = requireLocked(id);
        if (x.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        if (x.getProvider().channel() == null) throw ApiException.bad("This integration has no inbound webhook key");
        String key = Hashing.randomToken();
        x.setWebhookKeyHash(Hashing.sha256(key));
        x.touch();
        repository.flush();
        audit.record("ROTATE_WEBHOOK_KEY", "INTEGRATION", id);
        return new Rotated(id, key, x.getVersion());
    }

    // Disable and erase credentials rather than destroy the integration identity or its historical source key.
    @Transactional
    public void delete(UUID id) {
        var x = requireLocked(id);
        x.setActive(false);
        x.getCredentials().clear();
        x.getSettings().clear();
        if (x.getProvider().channel() != null) x.setWebhookKeyHash(Hashing.sha256(Hashing.randomToken()));
        x.touch();
        repository.flush();
        audit.record("DEACTIVATE_AND_CLEAR", "INTEGRATION", id);
    }

    private void encrypt(IntegrationConfig x, Map<String, String> values) {
        values.forEach((k, v) -> x.getCredentials().put(k, cipher.encrypt(v, x.getId() + ":" + k)));
    }

    private IntegrationConfig requireLocked(UUID id) {
        return repository.findLockedById(id).orElseThrow(() -> ApiException.notFound("Integration"));
    }

    private IntegrationConfig require(UUID id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("Integration"));
    }

    private Department department(IntegrationProvider p, UUID id) {
        if (p.channel() == null) {
            if (id != null) throw ApiException.bad("Global Ali & Sons configuration must not have a department");
            return null;
        }
        if (id == null) throw ApiException.bad("Department is required");
        var d = departments.findById(id).orElseThrow(() -> ApiException.notFound("Department"));
        if (!d.isActive()) throw ApiException.bad("Department is disabled");
        return d;
    }

    private View view(IntegrationConfig x) {
        return new View(x.getId(), x.getProvider(), x.getName(), x.isActive(), x.getDepartment() == null ? null : x.getDepartment().getId(), Map.copyOf(x.getSettings()), Set.copyOf(x.getCredentials().keySet()), x.getWebhookKeyHash() != null, x.getVersion());
    }
}
