package com.voipbird.omnicrm.service.impl;
import com.voipbird.omnicrm.dto.TicketDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.*;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.*;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.security.*;
import com.voipbird.omnicrm.service.*;
import com.voipbird.omnicrm.util.PhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Service @RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {
    private final TicketRepository tickets;private final CommunicationEventRepository events;private final CommunicationIngestRepository ingestRepository;
    private final CommunicationIngestService ingest;private final TicketAccess access;private final AuditService audit;
    private final DepartmentRepository departments;private final TicketAssignmentRepository assignments;private final CustomerProfileRepository customers;
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:CREATE')") public IngestResult create(Create r){
        access.department(r.departmentId());var result=ingest.ingest(new IncomingCommunication("MANUAL:"+CurrentUser.require().id(),r.eventId().toString(),r.departmentId(),r.channel(),r.subject().trim(),r.phone(),r.email(),r.contactHandle(),r.eventType(),r.fromAddress(),r.toAddress(),r.messageBody(),r.agentExtension(),r.durationSeconds(),r.recordingRef(),r.occurredAt()));
        require(result.ticketId());return result;
    }
    @Transactional(readOnly=true) @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')") public View get(UUID id){return view(require(id));}
    @Transactional(readOnly=true) @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public PageResponse<View> list(Priority priority,TicketStatus status,String statusGroup,UUID departmentId,UUID assignedUserId,boolean unassigned,boolean priorityFirst,int page,int size){
        var actor=CurrentUser.require();boolean admin=CurrentUser.canOverseeTickets(actor);
        if(departmentId!=null&&!admin)access.department(departmentId);
        if(statusGroup!=null&&!Set.of("ACTIVE","FINISHED").contains(statusGroup))throw ApiException.bad("Invalid ticket status group");
        if(unassigned&&assignedUserId!=null)throw ApiException.bad("Choose either an assignee or unassigned");
        Specification<Ticket> spec=(root,query,cb)->{
            var conditions=new ArrayList<Predicate>();conditions.add(com.voipbird.omnicrm.util.OperationalDates.predicate(root,"createdAt",cb));
            if(!admin){conditions.add(cb.isTrue(root.get("department").get("active")));conditions.add(TicketVisibility.predicate(root,query,cb,actor.id()));}
            if(departmentId!=null)conditions.add(cb.equal(root.get("department").get("id"),departmentId));
            if(priority!=null)conditions.add(cb.equal(root.get("priority"),priority));
            if(status!=null)conditions.add(cb.equal(root.get("status"),status));
            if("ACTIVE".equals(statusGroup))conditions.add(root.get("status").in(TicketStatus.OPEN,TicketStatus.IN_PROGRESS));
            if("FINISHED".equals(statusGroup))conditions.add(root.get("status").in(TicketStatus.RESOLVED,TicketStatus.CLOSED));
            if(assignedUserId!=null)conditions.add(cb.equal(root.get("assignedUser").get("id"),assignedUserId));
            if(unassigned)conditions.add(cb.isNull(root.get("assignedUser")));
            if(priorityFirst&&query!=null&&query.getResultType()!=Long.class&&query.getResultType()!=long.class){
                var rank=cb.<Integer>selectCase().when(cb.equal(root.get("priority"),Priority.URGENT),0)
                    .when(cb.equal(root.get("priority"),Priority.HIGH),1).when(cb.equal(root.get("priority"),Priority.NORMAL),2).otherwise(3);
                query.orderBy(cb.asc(rank),cb.desc(root.get("createdAt")),cb.desc(root.get("id")));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
        var pr=PageRequest.of(page,size,priorityFirst?Sort.unsorted():Sort.by(Sort.Order.desc("createdAt"),Sort.Order.desc("id")));
        return PageResponse.from(tickets.findAll(spec,pr).map(this::view));
    }
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(UUID id,long version){
        var t=lockedForRouting(id,version);
        if(assignments.hasPendingReplies(id))throw ApiException.conflict("Wait until queued or sending replies finish before deleting");
        t.setDeletedAt(java.time.Instant.now());t.setDeletedBy(CurrentUser.require().id());t.touch();tickets.flush();audit.record("DELETE","TICKET",id);
    }
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:UPDATE')")
    public View priority(UUID id,PriorityUpdate r){
        var t=locked(id,r.version());
        if(t.getPriority()!=r.priority()){t.setPriority(r.priority());tickets.flush();audit.record("CHANGE_PRIORITY","TICKET",id);}
        return view(t);
    }
    @Transactional(readOnly=true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAnyAuthority('TICKETS:READ','TICKETS:CREATE','TICKETS:UPDATE')")
    public PageResponse<DepartmentOption> departmentOptions(int page,int size){
        var actor=CurrentUser.require();
        var request=PageRequest.of(page,size,Sort.by("name","id"));
        Page<Department> visible=CurrentUser.canOverseeTickets(actor)?departments.findAll(request)
            :actor.departmentIds().isEmpty()?Page.empty(request)
            :departments.findByIdInAndActiveTrue(actor.departmentIds(),request);
        return PageResponse.from(visible.map(d->new DepartmentOption(d.getId(),d.getName(),d.isActive())));
    }
    @Transactional(readOnly=true) @PreAuthorize("hasRole('SUPER_ADMIN') or (hasRole('ADMIN') and hasAuthority('TICKETS:UPDATE'))")
    public PageResponse<AssignmentOption> assignmentOptions(UUID departmentId,boolean allUsers,int page,int size){
        if(!CurrentUser.canOverseeTickets(CurrentUser.require()))access.department(departmentId);
        if(!departments.findById(departmentId).filter(Department::isActive).isPresent())throw ApiException.notFound("Active department");
        return assignments.options(departmentId,allUsers,page,size);
    }
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or (hasRole('ADMIN') and hasAuthority('TICKETS:UPDATE'))")
    public View assign(UUID id,AssignmentUpdate r){
        UUID source=assignments.departmentOf(id);
        boolean transfer=!source.equals(r.departmentId());
        if(transfer&&!CurrentUser.isSuperAdmin(CurrentUser.require()))throw ApiException.forbidden();
        assignments.lockDepartments(source,r.departmentId());
        var t=locked(id,r.version());
        if(!source.equals(t.getDepartment().getId()))throw ApiException.conflict("Department changed; reload before updating");
        if(t.getStatus()!=TicketStatus.OPEN&&t.getStatus()!=TicketStatus.IN_PROGRESS)throw ApiException.conflict("Only active tickets can be assigned");
        var destination=departments.findById(r.departmentId()).filter(Department::isActive).orElseThrow(()->ApiException.bad("Destination department is disabled or missing"));
        if(transfer){
            if(assignments.hasPendingReplies(id))throw ApiException.conflict("Wait until queued or sending replies finish before transfer");
            if(assignments.hasActiveDuplicate(id,destination.getId()))throw ApiException.conflict("Destination already has an active ticket for this identity");
        }
        var assignee=access.ticketAssignee(r.assignedUserId());
        if(transfer&&t.getCustomerProfileId()!=null){
            var moved=customers.transfer(t.getCustomerProfileId(),destination.getId());
            if(moved!=null&&assignments.hasActiveCustomer(id,destination.getId(),moved.id()))throw ApiException.conflict("Destination already has an active ticket for this customer");
            t.setCustomerProfileId(moved==null?null:moved.id());
        }
        t.setDepartment(destination);t.setAssignedUser(assignee);t.touch();tickets.flush();
        assignments.markManualEmailAssignment(id);
        // V16 synchronizes active tasks and pipeline atomically on owner/department changes.
        audit.record(transfer?"TRANSFER_DEPARTMENT":"ASSIGN_TICKET","TICKET",id);
        return view(t);
    }
    // TicketAccess limits ordinary staff to their own active department and assigned tickets.
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public View close(UUID id,CloseTicket request){
        var t=lockedForRouting(id,request.version());
        if(t.getStatus()==TicketStatus.CLOSED)throw ApiException.conflict("Ticket is already closed");
        requireResolution(request.notes());
        t.setStatus(TicketStatus.CLOSED);
        t.touch();
        tickets.flush();
        saveResolution(t,request.notes());
        audit.record("UPDATE","TICKET",id);
        audit.record(t.getCustomerType()==CustomerType.LEAD?"CLOSE_LEAD_TICKET":"CLOSE_TICKET","TICKET",id);
        return view(t);
    }

    private static void requireResolution(String text){
        if(text==null||text.isBlank())throw ApiException.bad("Enter resolution notes describing what you fixed.");
    }

    private void saveResolution(Ticket ticket,String text){
        if(text==null||text.isBlank())return;
        var note=new CommunicationEvent();
        note.setTicket(ticket);
        note.setChannel(ticket.getChannel());
        note.setEventType("RESOLUTION_NOTE");
        var actor=CurrentUser.require();
        note.setAgentUserId(actor.id());
        note.setFromAddress(actor.displayName());
        note.setMessageBody(text.strip());
        note.setOccurredAt(java.time.Instant.now());
        events.save(note);
    }
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:UPDATE')") public View update(UUID id,Update r){
        var t=lockedForRouting(id,r.version());if(t.getStatus()==TicketStatus.CLOSED&&r.status()!=TicketStatus.CLOSED&&!CurrentUser.isSuperAdmin(CurrentUser.require()))throw ApiException.conflict("Only the system administrator can reopen closed tickets");
        boolean resolving=active(t.getStatus()) && r.status()==TicketStatus.RESOLVED;
        boolean closing=t.getStatus()!=TicketStatus.CLOSED&&r.status()==TicketStatus.CLOSED;
        if(t.getStatus()!=r.status()&&!active(r.status()))requireResolution(r.notes());
        boolean leadClosing=closing&&t.getCustomerType()==CustomerType.LEAD;
        boolean reopening=!active(t.getStatus())&&active(r.status());
        if(reopening&&assignments.hasActiveDuplicate(id,t.getDepartment().getId()))throw ApiException.conflict("An active ticket for this identity already exists");
        boolean priorityChanged=t.getPriority()!=r.priority();boolean ownerChanged=!Objects.equals(t.getAssignedUser()==null?null:t.getAssignedUser().getId(),r.assignedUserId());
        if(ownerChanged&&!CurrentUser.isSuperAdmin(CurrentUser.require()))throw ApiException.forbidden();
        t.setSubject(r.subject().trim());t.setPriority(r.priority());t.setStatus(r.status());t.setAssignedUser(access.assignee(r.assignedUserId(),t.getDepartment().getId()));t.touch();tickets.flush();audit.record("UPDATE","TICKET",id);
        if(!reopening && !active(r.status())){
            saveResolution(t,r.notes());
        }
        if(resolving)audit.record("RESOLVE_TICKET","TICKET",id);
        if(closing)audit.record(leadClosing?"CLOSE_LEAD_TICKET":"CLOSE_TICKET","TICKET",id);
        if(reopening)assignments.clearInvalidOpenWork(id,t.getDepartment().getId());
        if(priorityChanged)audit.record("CHANGE_PRIORITY","TICKET",id);if(ownerChanged){assignments.markManualEmailAssignment(id);audit.record("ASSIGN_TICKET","TICKET",id);}return view(t);
    }
    @Transactional @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:UPDATE')") public View linkPhone(UUID id,LinkPhone r){
        var t=lockedForRouting(id,r.version());if(t.getClassificationState()!=ClassificationState.AWAITING_PHONE)throw ApiException.conflict("Phone can only be linked to a ticket awaiting identification");
        String phone=PhoneNormalizer.normalize(r.phone());
        if(!customers.canLinkPhone(t.getCustomerProfileId(),t.getDepartment().getId(),phone))throw ApiException.conflict("Phone belongs to another customer profile or both phone slots are filled; review customer details");
        if(t.getCustomerProfileId()==null){var p=customers.resolve(t.getDepartment().getId(),phone,t.getEmail(),false);t.setCustomerProfileId(p.id());}
        else customers.enrich(t.getCustomerProfileId(),phone,null);
        t.setPhone(phone);t.setClassificationState(ClassificationState.PENDING);tickets.flush();if(active(t.getStatus())&&assignments.hasActiveDuplicate(id,t.getDepartment().getId()))throw ApiException.conflict("An active ticket for this phone already exists");ingestRepository.enqueue(id);audit.record("LINK_PHONE","TICKET",id);return view(t);
    }
    @Transactional(readOnly=true) @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')") public PageResponse<EventView> events(UUID id,int page,int size){
        var ticket=require(id);
        return PageResponse.from(events.findAll((root,query,cb)->cb.and(
            cb.or(cb.notEqual(root.get("channel"),Channel.EMAIL),cb.equal(root.get("eventType"),"RESOLUTION_NOTE"),
                cb.and(cb.equal(root.get("eventType"),"EMAIL_INBOUND"),cb.equal(cb.lower(root.get("fromAddress")),Objects.toString(ticket.getEmail(),"").toLowerCase(Locale.ROOT))),
                cb.and(cb.like(root.get("eventType"),"%OUTBOUND%"),cb.equal(cb.lower(root.get("toAddress")),Objects.toString(ticket.getEmail(),"").toLowerCase(Locale.ROOT))),
                cb.and(cb.notLike(root.get("eventType"),"%EMAIL%"),cb.notLike(root.get("eventType"),"%OUTBOUND%"))),
            cb.equal(root.get("ticket").get("id"),id),com.voipbird.omnicrm.util.OperationalDates.predicate(root,"occurredAt",cb)),PageRequest.of(page,size,Sort.by(Sort.Order.desc("occurredAt"),Sort.Order.desc("id")))).map(e->new EventView(e.getId(),e.getChannel(),e.getEventType(),e.getFromAddress(),e.getToAddress(),e.getMessageBody(),e.getAgentExtension(),e.getDurationSeconds(),e.getRecordingRef(),e.getOccurredAt(),e.getParentEventId(),e.getThreadKey(),e.getMailSubject())));
    }
    private Ticket require(UUID id){var t=tickets.findById(id).orElseThrow(()->ApiException.notFound("Ticket"));access.ticket(t);return t;}
    private static boolean active(TicketStatus status){return status==TicketStatus.OPEN||status==TicketStatus.IN_PROGRESS;}
    private Ticket lockedForRouting(UUID id,long version){
        UUID department=assignments.departmentOf(id);access.department(department);assignments.lockDepartments(department,department);
        var ticket=locked(id,version);if(!department.equals(ticket.getDepartment().getId()))throw ApiException.conflict("Department changed; reload before updating");return ticket;
    }
    private Ticket locked(UUID id,long version){var t=tickets.lockById(id).orElseThrow(()->ApiException.notFound("Ticket"));access.ticket(t);if(t.getVersion()!=version)throw ApiException.conflict("Record changed; reload before updating");return t;}
    private View view(Ticket t){var profile=customers.get(t.getCustomerProfileId());return new View(t.getId(),t.getSubject(),t.getChannel(),t.getPhone(),t.getEmail(),t.getContactHandle(),t.getCustomerType(),t.getClassificationState(),t.getCustomerExternalId(),profile!=null&&profile.name()!=null?profile.name():t.getCustomerName(),t.getCustomerOwnerExtension(),t.getStatus(),t.getPriority(),t.getDepartment().getId(),t.getAssignedUser()==null?null:t.getAssignedUser().getId(),t.getCreatedAt(),t.getUpdatedAt(),t.getVersion(),profile,t.getDepartment().getName(),t.getAssignedUser()==null?null:t.getAssignedUser().getDisplayName());}
}
