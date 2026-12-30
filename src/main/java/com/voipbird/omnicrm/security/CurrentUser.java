package com.voipbird.omnicrm.security;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
public final class CurrentUser {
    private CurrentUser(){}
    public static CustomUserDetails require(){var a=SecurityContextHolder.getContext().getAuthentication();if(a==null||!(a.getPrincipal() instanceof CustomUserDetails u))throw new AuthenticationCredentialsNotFoundException("Authentication required");return u;}
    public static boolean canOverseeTickets(CustomUserDetails u){
        return isSuperAdmin(u)||u.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_ADMIN"));
    }
    public static boolean isSuperAdmin(CustomUserDetails u){return u.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_SUPER_ADMIN"));}
}
