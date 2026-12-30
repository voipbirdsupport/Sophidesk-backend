package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.AttendanceClockOut;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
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
    private final AttendanceClockOut clockOut;
    private static final String SELF = "hasRole('SUPER_ADMIN') or hasAuthority('ATTENDANCE:READ')";
    private static final String REVIEW = "hasRole('SUPER_ADMIN') or hasAuthority('ATTENDANCE_REVIEW:READ')";
    private static final String MANAGE = "hasRole('SUPER_ADMIN') or (hasAuthority('ATTENDANCE_REVIEW:READ') and hasAuthority('ATTENDANCE_REVIEW:UPDATE'))";

    public enum Action { CLOCK_IN, BREAK, RESUME, CLOCK_OUT }
    public enum Status { PRESENT, ABSENT }
    public record Office(@NotNull LocalTime opensAt,@NotNull LocalTime closesAt,
                         Double latitude,Double longitude,@Min(10) @Max(10000) Integer radiusMeters) {}
    public record StatusChange(@NotNull Status status,@NotBlank @Size(max=500) String reason) {}
    public record Position(@NotNull Action action,@NotNull Double latitude,@NotNull Double longitude,@NotNull Double accuracy) {}
    public record Event(Action action,Instant at,double latitude,double longitude,double accuracy) {}
    public record Shift(UUID id,UUID employeeId,String employee,Instant startedAt,Instant endedAt,LocalTime officeOpens,LocalTime officeCloses,
                        Status status,String statusReason,String officeLocation,Instant autoClosedAt) {
        public Shift(UUID id,UUID employeeId,String employee,Instant startedAt,Instant endedAt,
                     LocalTime officeOpens,LocalTime officeCloses) {
            this(id,employeeId,employee,startedAt,endedAt,officeOpens,officeCloses,Status.PRESENT,null,"UNKNOWN",null);
        }
    }
    public record Report(Shift shift,long workedSeconds,long breakSeconds,List<Event> events) {}
    public record Self(boolean linked,boolean eligible,Office office,Report current,boolean clockedInToday,boolean approvedLeave,boolean canClockIn) {}
    private record Employee(UUID id,String name,LocalDate joined,LocalDate exited) {}
    private static final RowMapper<Shift> SHIFT = (r,n) -> new Shift(r.getObject("id",UUID.class),
        r.getObject("employee_id",UUID.class),r.getString("name"),r.getObject("started_at",OffsetDateTime.class).toInstant(),
        r.getObject("ended_at",OffsetDateTime.class)==null?null:r.getObject("ended_at",OffsetDateTime.class).toInstant(),
        r.getObject("office_opens",LocalTime.class),r.getObject("office_closes",LocalTime.class),
        Status.valueOf(r.getString("status")),r.getString("status_reason"),r.getString("office_location"),
        r.getObject("auto_closed_at",OffsetDateTime.class)==null?null:r.getObject("auto_closed_at",OffsetDateTime.class).toInstant());
    private static Event event(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Event(Action.valueOf(r.getString("action")), r.getObject("occurred_at",OffsetDateTime.class).toInstant(),
            r.getDouble("latitude"),r.getDouble("longitude"),r.getDouble("accuracy"));
    }

    @GetMapping("/office")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAnyAuthority('ATTENDANCE:READ','ATTENDANCE_REVIEW:READ')")
    public Office office() {
        return db.queryForObject("SELECT opens_at,closes_at,latitude,longitude,radius_m FROM attendance_office",
            (r,n) -> new Office(r.getObject(1,LocalTime.class),r.getObject(2,LocalTime.class),
                r.getObject(3,Double.class),r.getObject(4,Double.class),r.getInt(5)));
    }

    @PutMapping("/office")
    @PreAuthorize(MANAGE)
    @Transactional
    public void configure(@Valid @RequestBody Office input) {
        if (input.opensAt().equals(input.closesAt())) throw ApiException.bad("Office start and end must differ.");
        if ((input.latitude()==null)!=(input.longitude()==null) || (input.latitude()!=null &&
            (!Double.isFinite(input.latitude())||!Double.isFinite(input.longitude())||
            Math.abs(input.latitude())>90||Math.abs(input.longitude())>180)))
            throw ApiException.bad("Enter valid office latitude and longitude.");
        var current=office();
        db.update("UPDATE attendance_office SET opens_at=?,closes_at=?,latitude=?,longitude=?,radius_m=?",
            input.opensAt(),input.closesAt(),input.radiusMeters()==null?current.latitude():input.latitude(),
            input.radiusMeters()==null?current.longitude():input.longitude(),
            input.radiusMeters()==null?current.radiusMeters():input.radiusMeters());
        audit.record("UPDATE","ATTENDANCE_OFFICE",null);
    }

    @GetMapping("/me")
    @PreAuthorize(SELF)
    @Transactional(readOnly = true)
    public Self me() {
        var employee = employee(false);
        if (employee == null) return new Self(false,false,office(),null,false,false,false);
        var date = LocalDate.now(clock.withZone(OFFICE_ZONE));
        var shift = open(employee.id());
        if (shift!=null&&shift.startedAt().atZone(OFFICE_ZONE).toLocalDate().isBefore(date)) shift=null;
        boolean clockedIn=clockedInOn(employee.id(),date);
        boolean leave=approvedLeave(employee.id(),date);
        boolean eligible=eligible(employee);
        return new Self(true,eligible,office(),shift==null?null:summarize(shift,events(shift.id()),clock.instant()),
            clockedIn,leave,eligible && !leave && shift==null && (!clockedIn || hasReentry(employee.id(),date)));
    }

    private boolean clockedInOn(UUID employee,LocalDate date) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM attendance_shifts WHERE employee_id=? AND started_at>=? AND started_at<?)
            """,Boolean.class,employee,date.atStartOfDay(OFFICE_ZONE).toOffsetDateTime(),
            date.plusDays(1).atStartOfDay(OFFICE_ZONE).toOffsetDateTime()));
    }

    private boolean hasReentry(UUID employee,LocalDate date) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM attendance_reentry
                WHERE employee_id=? AND attendance_date=? AND consumed_at IS NULL)
            """,Boolean.class,employee,date));
    }

    private boolean approvedLeave(UUID employee,LocalDate date) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM employee_leave_requests WHERE employee_id=? AND status='APPROVED'
                AND starts_on<=? AND ends_on>=?)
            """,Boolean.class,employee,date,date));
    }

    @PostMapping("/actions")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('ATTENDANCE:READ') and hasAuthority('ATTENDANCE:CREATE'))")
    @Transactional
    public Report action(@Valid @RequestBody Position input) {
        validatePosition(input);
        var employee = employee(true);
        if (employee == null) throw ApiException.forbidden();
        var now = clock.instant();
        clockOut.closeOverdue(employee.id());
        var shift = open(employee.id());
        var history = shift==null?List.<Event>of():events(shift.id());
        Action last = history.isEmpty()?null:history.getLast().action();
        var at = OffsetDateTime.ofInstant(now,ZoneOffset.UTC);
        if (input.action()==Action.CLOCK_IN) {
            if (!eligible(employee)) throw ApiException.bad("Your employment record is outside its active dates.");
            if (shift!=null) throw ApiException.conflict("You are already clocked in.");
            var localNow=now.atZone(OFFICE_ZONE);
            if (approvedLeave(employee.id(),localNow.toLocalDate())) throw ApiException.conflict("Clock-in is unavailable during approved leave.");
            if (clockedInOn(employee.id(),localNow.toLocalDate()) && db.update("""
                UPDATE attendance_reentry SET consumed_at=?
                WHERE employee_id=? AND attendance_date=? AND consumed_at IS NULL
                """,at,employee.id(),localNow.toLocalDate())!=1)
                throw ApiException.conflict("You already clocked out today. Ask an attendance reviewer to allow another clock-in.");
            var office = office();
            var status=late(localNow,office.opensAt())?Status.ABSENT:Status.PRESENT;
            var reason=status==Status.ABSENT?"Clocked in after the 30-minute grace period.":null;
            var location=officeLocation(office,input.latitude(),input.longitude(),input.accuracy());
            var shiftId = db.queryForObject("""
                INSERT INTO attendance_shifts(employee_id,started_at,office_opens,office_closes,status,status_reason,office_location)
                VALUES (?,?,?,?,?,?,?) RETURNING id
                """, UUID.class,employee.id(),at,office.opensAt(),office.closesAt(),status.name(),reason,location);
            shift = new Shift(shiftId,employee.id(),employee.name(),now,null,office.opensAt(),office.closesAt(),status,reason,location,null);
        } else {
            if (shift==null) throw ApiException.conflict("Clock in before taking an attendance action.");
            if (input.action()==Action.BREAK && last==Action.BREAK) throw ApiException.conflict("A break is already running.");
            if (input.action()==Action.RESUME && last!=Action.BREAK) throw ApiException.conflict("There is no break to resume.");
            if (input.action()==Action.CLOCK_OUT) {
                db.update("UPDATE attendance_shifts SET ended_at=? WHERE id=?",at,shift.id());
                shift = new Shift(shift.id(),shift.employeeId(),shift.employee(),shift.startedAt(),now,shift.officeOpens(),shift.officeCloses(),shift.status(),shift.statusReason(),shift.officeLocation(),shift.autoClosedAt());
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
    @PreAuthorize(REVIEW)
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

    @PutMapping("/shifts/{id}/status")
    @PreAuthorize(MANAGE)
    @Transactional
    public void changeStatus(@PathVariable UUID id,@Valid @RequestBody StatusChange input) {
        if (db.update("UPDATE attendance_shifts SET status=?,status_reason=? WHERE id=?",
            input.status().name(),input.reason().strip(),id)!=1) throw ApiException.notFound("Attendance shift");
        audit.record("UPDATE_STATUS","ATTENDANCE_SHIFT",id);
    }

    public record ReentryRequest(@NotBlank @Size(max=500) String reason) {}

    @PostMapping("/shifts/{id}/allow-clock-in")
    @PreAuthorize(MANAGE)
    @Transactional
    public void allowClockIn(@PathVariable UUID id,@Valid @RequestBody ReentryRequest input) {
        var date=LocalDate.now(clock.withZone(OFFICE_ZONE));
        var employee=db.query("""
            SELECT e.id FROM employees e JOIN attendance_shifts s ON s.employee_id=e.id
            WHERE s.id=? AND s.ended_at IS NOT NULL AND e.archived_at IS NULL
                AND (s.started_at AT TIME ZONE 'Asia/Dubai')::date=?
            FOR UPDATE OF e
            """,(r,n)->r.getObject(1,UUID.class),id,date).stream().findFirst()
            .orElseThrow(()->ApiException.conflict("Select a shift that closed today."));
        if (open(employee)!=null) throw ApiException.conflict("The employee is already clocked in.");
        if (approvedLeave(employee,date)) throw ApiException.conflict("Clock-in is unavailable during approved leave.");
        db.update("""
            INSERT INTO attendance_reentry(employee_id,attendance_date,granted_by,reason)
            VALUES (?,?,?,?)
            ON CONFLICT(employee_id,attendance_date) DO UPDATE
            SET granted_by=excluded.granted_by, reason=excluded.reason, granted_at=now(), consumed_at=NULL
            """,employee,date,CurrentUser.require().id(),input.reason().strip());
        audit.record("ALLOW_CLOCK_IN","ATTENDANCE_SHIFT",id);
    }

    static boolean late(ZonedDateTime now,LocalTime opensAt) {
        return now.isAfter(now.toLocalDate().atTime(opensAt).atZone(OFFICE_ZONE).plusMinutes(30));
    }

    static String officeLocation(Office office,double latitude,double longitude,double accuracy) {
        if (office.latitude()==null) return "UNKNOWN";
        double dLat=Math.toRadians(latitude-office.latitude());
        double dLon=Math.toRadians(longitude-office.longitude());
        double a=Math.pow(Math.sin(dLat/2),2)+Math.cos(Math.toRadians(office.latitude()))
            *Math.cos(Math.toRadians(latitude))*Math.pow(Math.sin(dLon/2),2);
        double meters=6371000*2*Math.asin(Math.sqrt(Math.min(1,a)));
        if (meters+accuracy<=office.radiusMeters()) return "IN_OFFICE";
        if (meters-accuracy>office.radiusMeters()) return "OUT_OF_OFFICE";
        return "UNCERTAIN";
    }

    private Employee employee(boolean lock) {
        return db.query("""
            SELECT id,name,joined_on,exited_on FROM employees WHERE user_id=? AND archived_at IS NULL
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
            if (event.at().isAfter(end)) continue;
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
