package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/attendance")
@RequiredArgsConstructor
public class AttendanceController {
    private static final ZoneId OFFICE_ZONE = ZoneId.of("Asia/Dubai");
    private final JdbcTemplate db;
    private final AuditService audit;
    private final Clock clock;

    public enum Action { CLOCK_IN, BREAK, RESUME, CLOCK_OUT }
    public record Office(@NotNull LocalTime opensAt,@NotNull LocalTime closesAt) {}
    public record Position(@NotNull Action action,@NotNull Double latitude,@NotNull Double longitude,@NotNull Double accuracy) {}
    public record Event(Action action,Instant at,double latitude,double longitude,double accuracy) {}
    public record Shift(UUID id,UUID employeeId,String employee,Instant startedAt,Instant endedAt,LocalTime officeOpens,LocalTime officeCloses) {}
    public record Report(Shift shift,long workedSeconds,long breakSeconds,List<Event> events) {}
    public record Self(boolean linked,boolean eligible,Office office,Report current) {}
    private record Employee(UUID id,String name,LocalDate joined,LocalDate exited) {}
    private static final RowMapper<Shift> SHIFT = (r,n) -> new Shift(r.getObject("id",UUID.class),
        r.getObject("employee_id",UUID.class),r.getString("name"),r.getObject("started_at",OffsetDateTime.class).toInstant(),
        r.getObject("ended_at",OffsetDateTime.class)==null?null:r.getObject("ended_at",OffsetDateTime.class).toInstant(),
        r.getObject("office_opens",LocalTime.class),r.getObject("office_closes",LocalTime.class));
    private static Event event(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Event(Action.valueOf(r.getString("action")), r.getObject("occurred_at",OffsetDateTime.class).toInstant(),
            r.getDouble("latitude"),r.getDouble("longitude"),r.getDouble("accuracy"));
    }

    @GetMapping("/office")
    public Office office() {
        return db.queryForObject("SELECT opens_at,closes_at FROM attendance_office",
            (r,n) -> new Office(r.getObject(1,LocalTime.class),r.getObject(2,LocalTime.class)));
    }

    @PutMapping("/office")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public void configure(@Valid @RequestBody Office input) {
        if (input.opensAt().equals(input.closesAt())) throw ApiException.bad("Office start and end must differ.");
        db.update("UPDATE attendance_office SET opens_at=?,closes_at=?",input.opensAt(),input.closesAt());
        audit.record("UPDATE","ATTENDANCE_OFFICE",null);
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public Self me() {
        var employee = employee(false);
        if (employee == null) return new Self(false,false,office(),null);
        var shift = open(employee.id());
        return new Self(true,eligible(employee),office(),shift==null?null:summarize(shift,events(shift.id()),clock.instant()));
    }

    @PostMapping("/actions")
    @Transactional
    public Report action(@Valid @RequestBody Position input) {
        validatePosition(input);
        var employee = employee(true);
        if (employee == null) throw ApiException.forbidden();
        var now = clock.instant();
        var shift = open(employee.id());
        var history = shift==null?List.<Event>of():events(shift.id());
        Action last = history.isEmpty()?null:history.getLast().action();
        var at = OffsetDateTime.ofInstant(now,ZoneOffset.UTC);
        if (input.action()==Action.CLOCK_IN) {
            if (!eligible(employee)) throw ApiException.bad("Your employment record is outside its active dates.");
            if (shift!=null) throw ApiException.conflict("You are already clocked in.");
            var office = office();
            var shiftId = db.queryForObject("""
                INSERT INTO attendance_shifts(employee_id,started_at,office_opens,office_closes)
                VALUES (?,?,?,?) RETURNING id
                """, UUID.class,employee.id(),at,office.opensAt(),office.closesAt());
            shift = new Shift(shiftId,employee.id(),employee.name(),now,null,office.opensAt(),office.closesAt());
        } else {
            if (shift==null) throw ApiException.conflict("Clock in before taking an attendance action.");
            if (input.action()==Action.BREAK && last==Action.BREAK) throw ApiException.conflict("A break is already running.");
            if (input.action()==Action.RESUME && last!=Action.BREAK) throw ApiException.conflict("There is no break to resume.");
            if (input.action()==Action.CLOCK_OUT) {
                db.update("UPDATE attendance_shifts SET ended_at=? WHERE id=?",at,shift.id());
                shift = new Shift(shift.id(),shift.employeeId(),shift.employee(),shift.startedAt(),now,shift.officeOpens(),shift.officeCloses());
            }
        }
        db.update("""
            INSERT INTO attendance_events(shift_id,action,occurred_at,latitude,longitude,accuracy)
            VALUES (?,?,?,?,?,?)
            """,shift.id(),input.action().name(),at,input.latitude(),input.longitude(),input.accuracy());
        audit.record(input.action().name(),"ATTENDANCE_SHIFT",shift.id());
        return summarize(shift,events(shift.id()),now);
    }

    @GetMapping("/report")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<Report> report(@RequestParam LocalDate from,@RequestParam LocalDate to) {
        if (from.isBefore(LocalDate.of(1900,1,1)) || to.isAfter(LocalDate.of(9998,12,31))
            || to.isBefore(from) || to.isAfter(from.plusDays(30))) throw ApiException.bad("Select a date range of up to 31 days.");
        var start = from.atStartOfDay(OFFICE_ZONE).toOffsetDateTime();
        var end = to.plusDays(1).atStartOfDay(OFFICE_ZONE).toOffsetDateTime();
        var shifts = db.query("""
            SELECT s.*,e.name FROM attendance_shifts s JOIN employees e ON e.id=s.employee_id
            WHERE s.started_at>=? AND s.started_at<? ORDER BY s.started_at DESC,s.id
            """, SHIFT,start,end);
        var byShift = new HashMap<UUID,List<Event>>();
        db.query("""
            SELECT v.* FROM attendance_events v JOIN attendance_shifts s ON s.id=v.shift_id
            WHERE s.started_at>=? AND s.started_at<? ORDER BY v.id
            """, r -> { byShift.computeIfAbsent(r.getObject("shift_id",UUID.class),key -> new ArrayList<>()).add(event(r)); },
            start,end);
        var now = clock.instant();
        return shifts.stream().map(s -> summarize(s,byShift.getOrDefault(s.id(),List.of()),now)).toList();
    }

    private Employee employee(boolean lock) {
        return db.query("""
            SELECT id,name,joined_on,exited_on FROM employees WHERE user_id=?
            """+(lock?" FOR UPDATE":""),(r,n) -> new Employee(r.getObject(1,UUID.class),r.getString(2),
            r.getObject(3,LocalDate.class),r.getObject(4,LocalDate.class)),CurrentUser.require().id()).stream().findFirst().orElse(null);
    }

    private boolean eligible(Employee employee) {
        var today = LocalDate.now(clock.withZone(OFFICE_ZONE));
        return !today.isBefore(employee.joined()) && (employee.exited()==null || !today.isAfter(employee.exited()));
    }

    private Shift open(UUID employee) {
        return db.query("""
            SELECT s.*,e.name FROM attendance_shifts s JOIN employees e ON e.id=s.employee_id
            WHERE s.employee_id=? AND s.ended_at IS NULL
            """,SHIFT,employee).stream().findFirst().orElse(null);
    }

    private List<Event> events(UUID shift) {
        return db.query("SELECT * FROM attendance_events WHERE shift_id=? ORDER BY id",(r,n) -> event(r),shift);
    }

    static Report summarize(Shift shift,List<Event> events,Instant now) {
        Instant end = shift.endedAt()==null?now:shift.endedAt();
        Instant breakStart = null;
        long seconds = 0;
        for (var event : events) {
            if (event.action()==Action.BREAK) breakStart = event.at();
            if (event.action()==Action.RESUME && breakStart!=null) {
                seconds += elapsed(breakStart,event.at());
                breakStart = null;
            }
        }
        if (breakStart!=null) seconds += elapsed(breakStart,end);
        return new Report(shift,Math.max(0,elapsed(shift.startedAt(),end)-seconds),seconds,events);
    }

    private static long elapsed(Instant start,Instant end) {
        return Math.max(0,Duration.between(start,end).getSeconds());
    }

    private static void validatePosition(Position p) {
        if (!Double.isFinite(p.latitude()) || Math.abs(p.latitude())>90 || !Double.isFinite(p.longitude())
            || Math.abs(p.longitude())>180 || !Double.isFinite(p.accuracy()) || p.accuracy()<0 || p.accuracy()>100000)
            throw ApiException.bad("A valid browser location is required.");
    }
}
