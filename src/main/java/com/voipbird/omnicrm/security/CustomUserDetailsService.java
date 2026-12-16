package com.voipbird.omnicrm.security;

import com.voipbird.omnicrm.model.AppRole;
import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.model.Department;
import com.voipbird.omnicrm.model.RoleGrant;
import com.voipbird.omnicrm.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {
    private final UserRepository users;

    @Override
    @Transactional(readOnly = true)
    public CustomUserDetails loadUserByUsername(String username) {
        return map(users.findByUsernameAndDeletedAtIsNull(username.trim().toLowerCase(Locale.ROOT)).orElseThrow(() -> new UsernameNotFoundException("Unknown account")));
    }

    @Transactional(readOnly = true)
    public CustomUserDetails loadById(UUID id) {
        return map(users.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new UsernameNotFoundException("Unknown account")));
    }

    private CustomUserDetails map(AppUser user) {
        Set<GrantedAuthority> auth = new HashSet<>();
        if (user.isSystemAdmin()) auth.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
        for (AppRole role : user.getRoles())
            if (role.isActive()) for (RoleGrant g : role.getGrants())
                if (g.getModule().isActive()) {
                    String p = g.getModule().getCode() + ":";
                    if (g.isCanRead()) auth.add(new SimpleGrantedAuthority(p + "READ"));
                    if (g.isCanCreate()) auth.add(new SimpleGrantedAuthority(p + "CREATE"));
                    if (g.isCanUpdate()) auth.add(new SimpleGrantedAuthority(p + "UPDATE"));
                    if (g.isCanDelete()) auth.add(new SimpleGrantedAuthority(p + "DELETE"));
                }
        Set<UUID> depts = user.getDepartments().stream().filter(Department::isActive).map(Department::getId).collect(Collectors.toUnmodifiableSet());
        return new CustomUserDetails(user.getId(), null, user.getUsername(), user.getDisplayName(), user.getPasswordHash(), user.isActive() && user.getDeletedAt() == null, user.getTokenVersion(), auth, depts);
    }
}
