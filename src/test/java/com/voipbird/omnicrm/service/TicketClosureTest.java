package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.TicketDtos.CloseTicket;
import com.voipbird.omnicrm.enums.*;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.*;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.security.*;
import com.voipbird.omnicrm.service.impl.TicketServiceImpl;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class TicketClosureTest {
    final UUID id=UUID.randomUUID(), agent=UUID.randomUUID(), dept=UUID.randomUUID();
    final Ticket ticket=new Ticket();
    final CommunicationEventRepository events=mock(CommunicationEventRepository.class);
    final TicketRepository tickets=mock(TicketRepository.class);
    final TicketAssignmentRepository assignments=mock(TicketAssignmentRepository.class);
    final TicketServiceImpl service=new TicketServiceImpl(tickets,events,null,null,
        new TicketAccess(null,null),mock(AuditService.class),null,assignments,mock(CustomerProfileRepository.class));

    @BeforeEach void setup(){
        var user=new CustomUserDetails(agent,UUID.randomUUID(),"agent","Agent",null,true,0,
            Set.of(new SimpleGrantedAuthority("TICKETS:READ")),Set.of(dept));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null,user.getAuthorities()));
        var department=mock(Department.class);
        when(department.getId()).thenReturn(dept);
        when(department.isActive()).thenReturn(true);
        var owner=mock(AppUser.class);
        when(owner.getId()).thenReturn(agent);
        ticket.setDepartment(department);
        ticket.setAssignedUser(owner);
        ticket.setStatus(TicketStatus.OPEN);
        ticket.setChannel(Channel.WHATSAPP);
        when(tickets.lockById(id)).thenReturn(Optional.of(ticket));
        when(assignments.departmentOf(id)).thenReturn(dept);
    }
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
    @Test void ownerCanCloseAndCreditIsPreserved(){
        service.close(id,new CloseTicket(0L,"  Reset router  "));
        assertEquals(TicketStatus.CLOSED,ticket.getStatus());
        verify(events).save(argThat(n->agent.equals(n.getAgentUserId()) && "Agent".equals(n.getFromAddress())
            && "Reset router".equals(n.getMessageBody()) && "RESOLUTION_NOTE".equals(n.getEventType())));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings="   ")
    void rejectMissingNotesOnBothPaths(String notes){
        var request=new CloseTicket(0L,notes);
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            assertFalse(factory.getValidator().validate(request).isEmpty());
        }
        assertThrows(ApiException.class,()->service.close(id,request));
        for(var status:List.of(TicketStatus.CLOSED,TicketStatus.RESOLVED)){
            var edit=new com.voipbird.omnicrm.dto.TicketDtos.Update("Issue",Priority.NORMAL,status,agent,0L,notes);
            assertThrows(ApiException.class,()->service.update(id,edit));
        }
        assertEquals(TicketStatus.OPEN,ticket.getStatus());
        verifyNoInteractions(events);
    }
    @Test void otherOwnerAndStaleVersionsCannotClose(){
        assertThrows(ApiException.class,()->service.close(id,new CloseTicket(1L,"Stale")));
        var other=mock(AppUser.class);
        when(other.getId()).thenReturn(UUID.randomUUID());
        ticket.setAssignedUser(other);
        assertThrows(ApiException.class,()->service.close(id,new CloseTicket(0L,"Other")));
        assertEquals(TicketStatus.OPEN,ticket.getStatus());
        verifyNoInteractions(events);
    }
}
