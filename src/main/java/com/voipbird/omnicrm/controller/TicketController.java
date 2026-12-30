package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.dto.TicketDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.Priority;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.service.TicketService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.net.URI;
@RestController @RequestMapping("/api/v1/tickets") @RequiredArgsConstructor
public class TicketController {
    private final TicketService service;
    @PostMapping public ResponseEntity<IngestResult> create(@Valid @RequestBody Create r){var x=service.create(r);return x.created()?ResponseEntity.created(URI.create("/api/v1/tickets/"+x.ticketId())).body(x):ResponseEntity.ok(x);}
    @GetMapping("/{id}") public View get(@PathVariable UUID id){return service.get(id);}
    @GetMapping public PageResponse<View> list(@RequestParam(required=false) Priority priority,@RequestParam(required=false) TicketStatus status,
        @RequestParam(required=false) String statusGroup,@RequestParam(required=false) UUID departmentId,@RequestParam(required=false) UUID assignedUserId,
        @RequestParam(defaultValue="false") boolean unassigned,@RequestParam(defaultValue="false") boolean priorityFirst,
        @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){
        return service.list(priority,status,statusGroup,departmentId,assignedUserId,unassigned,priorityFirst,page,size);
    }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID id,@RequestParam @Min(0) long version){service.delete(id,version);}
    @PatchMapping("/{id}/priority") public View priority(@PathVariable UUID id,@Valid @RequestBody PriorityUpdate r){return service.priority(id,r);}
    @PatchMapping("/{id}/assignment") public View assign(@PathVariable UUID id,@Valid @RequestBody AssignmentUpdate r){return service.assign(id,r);}
    @GetMapping("/department-options") public PageResponse<DepartmentOption> departmentOptions(
        @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){return service.departmentOptions(page,size);}
    @GetMapping("/assignment-options") public PageResponse<AssignmentOption> assignmentOptions(@RequestParam UUID departmentId,
        @RequestParam(defaultValue="false") boolean allUsers,
        @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){return service.assignmentOptions(departmentId,allUsers,page,size);}
    @PostMapping("/{id}/close")
    public View close(@PathVariable UUID id,@Valid @RequestBody CloseTicket request){
        return service.close(id,request);
    }
    @PutMapping("/{id}") public View update(@PathVariable UUID id,@Valid @RequestBody Update r){return service.update(id,r);}
    @PatchMapping("/{id}/phone") public View phone(@PathVariable UUID id,@Valid @RequestBody LinkPhone r){return service.linkPhone(id,r);}
    @GetMapping("/{id}/events") public PageResponse<EventView> events(@PathVariable UUID id,@RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){return service.events(id,page,size);}
}
