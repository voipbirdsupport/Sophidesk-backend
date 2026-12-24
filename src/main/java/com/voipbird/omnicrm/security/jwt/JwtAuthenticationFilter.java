package com.voipbird.omnicrm.security.jwt;
import com.voipbird.omnicrm.repository.AuthSessionRepository;
import com.voipbird.omnicrm.security.*;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.time.Clock;
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwt; private final CustomUserDetailsService users; private final AuthSessionRepository sessions;
    private final Clock clock; private final AuthenticationEntryPoint entryPoint;
    @Override protected boolean shouldNotFilter(HttpServletRequest r){
        String p=r.getServletPath();return p.equals("/api/v1/auth/login-key")||p.equals("/api/v1/auth/login")||p.equals("/api/v1/auth/refresh")||p.equals("/actuator/health")||p.matches("/api/v1/webhooks/(3cx/[^/]+/calls|relay/[^/]+/messages)");
    }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
        String header=request.getHeader("Authorization");
        boolean cookieAuth = header == null;
        if (cookieAuth) {
            String access = SessionCookies.read(request, SessionCookies.ACCESS);
            if (access == null || !request.getServletPath().startsWith("/api/v1/")
                    || request.getServletPath().startsWith("/api/v1/webhooks/")
                    || request.getServletPath().equals(com.voipbird.omnicrm.integration.email.GraphMailPolicy.CALLBACK)) {
                chain.doFilter(request,response);
                return;
            }
            header = "Bearer " + access;
        }
        try{
            if(!header.startsWith("Bearer ")||header.length()>8192)throw new BadCredentialsException("Invalid access token");
            var c=jwt.parse(header.substring(7));
            // Bind cookie requests to the initiating browser session, including across tabs.
            if (cookieAuth && !c.sessionId().toString().equals(request.getHeader(SessionCookies.SESSION_HEADER)))
                throw new BadCredentialsException("Invalid session");
            var u=users.loadById(c.userId());
            if(!u.isEnabled()||u.tokenVersion()!=c.tokenVersion()||sessions.countValid(c.sessionId(),c.userId(),c.tokenVersion(),clock.instant())!=1)throw new BadCredentialsException("Invalid session");
            var principal=u.authenticated(c.sessionId());
            var authentication=UsernamePasswordAuthenticationToken.authenticated(principal,null,principal.getAuthorities());
            var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(authentication);SecurityContextHolder.setContext(context);
        }catch(JwtException|IllegalArgumentException|BadCredentialsException|UsernameNotFoundException e){
            SecurityContextHolder.clearContext();entryPoint.commence(request,response,new BadCredentialsException("Invalid access token"));return;
        }
        chain.doFilter(request,response);
    }
}
