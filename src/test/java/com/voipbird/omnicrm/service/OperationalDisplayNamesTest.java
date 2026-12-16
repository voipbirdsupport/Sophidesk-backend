package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.model.Department;
import com.voipbird.omnicrm.model.Ticket;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.security.CustomUserDetails;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.impl.TicketServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OperationalDisplayNamesTest {
    private final DepartmentRepository departments = mock(DepartmentRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketAccess access = mock(TicketAccess.class);
    private final CustomerProfileRepository customers = mock(CustomerProfileRepository.class);
    private final TicketServiceImpl service = new TicketServiceImpl(tickets,
            mock(CommunicationEventRepository.class), mock(CommunicationIngestRepository.class),
            mock(CommunicationIngestService.class), access, mock(AuditService.class), departments,
            mock(TicketAssignmentRepository.class), customers);

    private void authenticate(Set<UUID> departmentIds, String authority) {
        var p = new CustomUserDetails(UUID.randomUUID(), UUID.randomUUID(), "agent", "Agent", null, true, 0,
                Set.of(new SimpleGrantedAuthority(authority)), departmentIds);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, p.getAuthorities()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void agentDepartmentOptionsUseOnlyPrincipalMembership() {
        var id = UUID.randomUUID();
        var allowed = Set.of(id);
        authenticate(allowed, "TICKETS:READ");
        var d = mock(Department.class);
        when(d.getId()).thenReturn(id);
        when(d.getName()).thenReturn("Development");
        when(d.isActive()).thenReturn(true);
        when(departments.findByIdInAndActiveTrue(eq(allowed), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(d)));
        var result = service.departmentOptions(0, 25);
        assertEquals(1, result.content().size());
        assertEquals(id, result.content().getFirst().id());
        assertEquals("Development", result.content().getFirst().name());
        verify(departments, never()).findAll(any(Pageable.class));
    }

    @Test
    void agentWithoutMembershipGetsNoDepartmentOptions() {
        authenticate(Set.of(), "TICKETS:READ");
        assertTrue(service.departmentOptions(0, 25).content().isEmpty());
        verifyNoInteractions(departments);
    }

    @Test
    void adminCanResolveAllDepartments() {
        authenticate(Set.of(), "ROLE_SUPER_ADMIN");
        when(departments.findAll(any(Pageable.class))).thenReturn(Page.empty());
        assertTrue(service.departmentOptions(0, 25).content().isEmpty());
        verify(departments).findAll(any(Pageable.class));
    }

    @Test
    void ticketNamesAreReturnedAfterExistingTicketAccessCheck() {
        var id = UUID.randomUUID();
        var department = mock(Department.class);
        var owner = mock(AppUser.class);
        when(department.getId()).thenReturn(UUID.randomUUID());
        when(department.getName()).thenReturn("Development");
        when(owner.getId()).thenReturn(UUID.randomUUID());
        when(owner.getDisplayName()).thenReturn("Agent Zin");
        var ticket = mock(Ticket.class);
        when(ticket.getId()).thenReturn(id);
        when(ticket.getDepartment()).thenReturn(department);
        when(ticket.getAssignedUser()).thenReturn(owner);
        when(tickets.findById(id)).thenReturn(Optional.of(ticket));
        var view = service.get(id);
        verify(access).ticket(ticket);
        assertEquals("Development", view.departmentName());
        assertEquals("Agent Zin", view.assignedUserName());
        assertEquals(owner.getId(), view.assignedUserId());
        when(ticket.getAssignedUser()).thenReturn(null);
        var unassigned = service.get(id);
        assertNull(unassigned.assignedUserId());
        assertNull(unassigned.assignedUserName());
    }
}
