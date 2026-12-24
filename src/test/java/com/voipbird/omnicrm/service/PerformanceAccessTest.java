package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.PerformanceRepository;
import com.voipbird.omnicrm.security.CustomUserDetails;
import com.voipbird.omnicrm.service.impl.PerformanceServiceImpl;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class PerformanceAccessTest {
    final UUID actor=UUID.randomUUID();
    final PerformanceRepository repo=mock(PerformanceRepository.class);
    final PerformanceService service=new PerformanceServiceImpl(repo,null,Clock.systemUTC());
    void login(String permission){
        var p=new CustomUserDetails(actor,UUID.randomUUID(),"staff","Staff",null,true,0,
            Set.of(new SimpleGrantedAuthority(permission)),Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,p.getAuthorities()));
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void staffCanOnlyRequestOwnReport(){
        login("AGENT_PERFORMANCE:READ");
        assertThrows(ApiException.class,()->service.report(null,null,null,UUID.randomUUID()));
        verifyNoInteractions(repo);
        service.report(null,null,null,null);
        verify(repo).snapshot(actor,false,null,actor);
        verify(repo).activity(eq(actor),eq(false),isNull(),eq(actor),any(),any());
    }
    @Test void superAdminCanCompareOrFilter(){
        login("ROLE_SUPER_ADMIN");
        UUID other=UUID.randomUUID();
        service.report(null,null,null,null);
        service.report(null,null,null,other);
        verify(repo).activity(eq(actor),eq(true),isNull(),isNull(),any(),any());
        verify(repo).activity(eq(actor),eq(true),isNull(),eq(other),any(),any());
    }
}
