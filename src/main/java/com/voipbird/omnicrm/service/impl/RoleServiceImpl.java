package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.IdentityDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.AppModule;
import com.voipbird.omnicrm.model.AppRole;
import com.voipbird.omnicrm.model.RoleGrant;
import com.voipbird.omnicrm.repository.ModuleRepository;
import com.voipbird.omnicrm.repository.RoleRepository;
import com.voipbird.omnicrm.repository.UserRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.RoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoleServiceImpl implements RoleService {
    private final RoleRepository roles;
    private final ModuleRepository modules;
    private final UserRepository users;
    private final AuditService audit;

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public RoleView create(RoleCreate r) {
        if (r.code().equals("SUPER_ADMIN")) throw ApiException.bad("Reserved role code");
        var role = new AppRole();
        role.setCode(r.code());
        role.setName(r.name().trim());
        role.setDescription(r.description());
        apply(role, r.grants());
        roles.saveAndFlush(role);
        audit.record("CREATE", "ROLE", role.getId());
        return view(role);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('ROLES:READ')")
    public RoleView get(UUID id) {
        return view(require(id));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('ROLES:READ')")
    public PageResponse<RoleView> list(int page, int size) {
        return PageResponse.from(roles.findAll(PageRequest.of(page, size, Sort.by("code"))).map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public RoleView update(UUID id, RoleUpdate r) {
        var role = require(id);
        if (role.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        role.setName(r.name().trim());
        role.setDescription(r.description());
        role.setActive(r.active());
        apply(role, r.grants());
        role.touch();
        roles.flush();
        audit.record("UPDATE", "ROLE", id);
        return view(role);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(UUID id) {
        var role = require(id);
        if (users.existsByRoles_Id(id)) throw ApiException.conflict("Remove this role from users first");
        roles.delete(role);
        roles.flush();
        audit.record("DELETE", "ROLE", id);
    }

    private void apply(AppRole role, List<GrantRequest> grants) {
        var requested = new HashSet<UUID>();
        for (var g : grants) {
            if (!requested.add(g.moduleId())) throw ApiException.bad("Duplicate module grant");
            if (!g.read()) throw ApiException.bad("Every grant must include READ; omit empty grants");
        }
        Map<UUID, AppModule> valid = modules.findAllById(requested).stream().collect(Collectors.toMap(AppModule::getId, Function.identity()));
        if (valid.size() != requested.size() || valid.values().stream().anyMatch(m -> !m.isActive()))
            throw ApiException.bad("Unknown or disabled module");
        role.getGrants().removeIf(g -> !requested.contains(g.getModule().getId()));
        var existing = role.getGrants().stream().collect(Collectors.toMap(g -> g.getModule().getId(), Function.identity()));
        for (var r : grants) {
            var g = existing.get(r.moduleId());
            if (g == null) {
                g = new RoleGrant();
                g.setRole(role);
                g.setModule(valid.get(r.moduleId()));
                role.getGrants().add(g);
            }
            g.setCanRead(r.read());
            g.setCanCreate(r.create());
            g.setCanUpdate(r.update());
            g.setCanDelete(r.delete());
        }
    }

    private AppRole require(UUID id) {
        return roles.findById(id).orElseThrow(() -> ApiException.notFound("Role"));
    }

    private RoleView view(AppRole r) {
        return new RoleView(r.getId(), r.getCode(), r.getName(), r.getDescription(), r.isActive(), r.getGrants().stream().map(g -> new GrantView(g.getModule().getId(), g.getModule().getCode(), g.isCanRead(), g.isCanCreate(), g.isCanUpdate(), g.isCanDelete())).sorted(Comparator.comparing(GrantView::moduleCode)).toList(), r.getVersion());
    }
}
