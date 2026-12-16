package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.IdentityDtos.PasswordReset;
import com.voipbird.omnicrm.dto.IdentityDtos.UserCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.AppRole;
import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.model.Department;
import com.voipbird.omnicrm.repository.DepartmentRepository;
import com.voipbird.omnicrm.repository.RoleRepository;
import com.voipbird.omnicrm.repository.TicketAssignmentRepository;
import com.voipbird.omnicrm.repository.UserRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.UserService;
import com.voipbird.omnicrm.util.PasswordPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final DepartmentRepository departments;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final Clock clock;
    private final TicketAssignmentRepository assignments;

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public UserView create(UserCreate r) {
        PasswordPolicy.validate(r.password());
        var u = new AppUser();
        u.setUsername(r.username().trim().toLowerCase(Locale.ROOT));
        u.setEmail(r.email().trim().toLowerCase(Locale.ROOT));
        u.setDisplayName(r.displayName().trim());
        u.setExtension(r.extension());
        u.setPasswordHash(encoder.encode(r.password()));
        assign(u, r.roleIds(), r.departmentIds());
        users.saveAndFlush(u);
        audit.record("CREATE", "USER", u.getId());
        return view(u);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('USERS:READ')")
    public UserView get(UUID id) {
        return view(users.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> ApiException.notFound("User")));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('USERS:READ')")
    public PageResponse<UserView> list(int page, int size) {
        return PageResponse.from(users.findByDeletedAtIsNull(PageRequest.of(page, size, Sort.by("username"))).map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public UserView update(UUID id, UserUpdate r) {
        var u = modifiable(id);
        if (u.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        if (!r.active() && u.isActive()) ensureNoActiveAssignments(id, null);
        for (var d : u.getDepartments())
            if (!r.departmentIds().contains(d.getId())) ensureNoActiveAssignments(id, d.getId());
        if (u.isActive() != r.active()) u.setTokenVersion(u.getTokenVersion() + 1);
        u.setEmail(r.email().trim().toLowerCase(Locale.ROOT));
        u.setDisplayName(r.displayName().trim());
        u.setExtension(r.extension());
        u.setActive(r.active());
        assign(u, r.roleIds(), r.departmentIds());
        u.touch();
        users.flush();
        audit.record("UPDATE", "USER", id);
        return view(u);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(UUID id) {
        var u = modifiable(id);
        ensureNoActiveAssignments(id, null);
        u.setActive(false);
        u.setDeletedAt(clock.instant());
        u.setTokenVersion(u.getTokenVersion() + 1);
        u.setExtension(null);
        u.getRoles().clear();
        u.getDepartments().clear();
        users.flush();
        audit.record("DELETE", "USER", id);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void resetPassword(UUID id, PasswordReset r) {
        var u = modifiable(id);
        PasswordPolicy.validate(r.password());
        u.setPasswordHash(encoder.encode(r.password()));
        u.setTokenVersion(u.getTokenVersion() + 1);
        audit.record("ADMIN_RESET_PASSWORD", "USER", id);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void setDepartment(UUID userId, UUID departmentId, boolean add) {
        var u = modifiable(userId);
        var d = departments.findById(departmentId).orElseThrow(() -> ApiException.notFound("Department"));
        if (add && !d.isActive()) throw ApiException.bad("Department is disabled");
        if (!add) ensureNoActiveAssignments(userId, departmentId);
        boolean changed = add ? u.getDepartments().add(d) : u.getDepartments().removeIf(x -> x.getId().equals(departmentId));
        if (changed) {
            u.touch();
            audit.record(add ? "ADD_DEPARTMENT_MEMBER" : "REMOVE_DEPARTMENT_MEMBER", "USER", userId);
        }
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PageResponse<UserView> departmentMembers(UUID id, int page, int size) {
        if (!departments.existsById(id)) throw ApiException.notFound("Department");
        return PageResponse.from(users.findByDepartments_IdAndDeletedAtIsNull(id, PageRequest.of(page, size, Sort.by("username"))).map(this::view));
    }

    private void ensureNoActiveAssignments(UUID userId, UUID departmentId) {
        if (assignments.hasActiveAssignments(userId, departmentId))
            throw ApiException.conflict("Reassign or complete active tickets, tasks and opportunities before removing access");
    }

    private AppUser modifiable(UUID id) {
        var u = users.lockById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.isSystemAdmin()) throw ApiException.conflict("The system administrator is protected");
        return u;
    }

    private void assign(AppUser u, Set<UUID> roleIds, Set<UUID> departmentIds) {
        var rs = roles.findAllById(roleIds);
        var ds = departments.findAllById(departmentIds);
        if (rs.size() != roleIds.size() || rs.stream().anyMatch(r -> !r.isActive()))
            throw ApiException.bad("Unknown or disabled role");
        if (ds.size() != departmentIds.size() || ds.stream().anyMatch(d -> !d.isActive()))
            throw ApiException.bad("Unknown or disabled department");
        u.getRoles().clear();
        u.getRoles().addAll(rs);
        u.getDepartments().clear();
        u.getDepartments().addAll(ds);
    }

    private UserView view(AppUser u) {
        return new UserView(u.getId(), u.getUsername(), u.getEmail(), u.getDisplayName(), u.getExtension(), u.isActive(), u.isSystemAdmin(), u.getRoles().stream().map(AppRole::getId).collect(Collectors.toSet()), u.getDepartments().stream().map(Department::getId).collect(Collectors.toSet()), u.getCreatedAt(), u.getVersion());
    }
}
