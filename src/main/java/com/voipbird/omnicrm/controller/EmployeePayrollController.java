package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employee-payroll")
@RequiredArgsConstructor
public class EmployeePayrollController {
    private static final String LEAVE_READ = "hasRole('SUPER_ADMIN') or hasAuthority('LEAVE_REVIEW:READ')";
    private static final String LEAVE_UPDATE = "hasRole('SUPER_ADMIN') or (hasAuthority('LEAVE_REVIEW:READ') and hasAuthority('LEAVE_REVIEW:UPDATE'))";
    private static final ZoneId OFFICE_ZONE = ZoneId.of("Asia/Dubai");
    private final JdbcTemplate db;
    private final AuditService audit;

    public enum LeaveKind { ANNUAL, SICK, UNPAID, OTHER }
    public record LeaveInput(@NotNull LeaveKind kind, @NotNull LocalDate startsOn,
                             @NotNull LocalDate endsOn, @NotBlank @Size(max=500) String note) {}
    public record Review(@NotNull Boolean approved) {}
    public record PayInput(@NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal amount,
                           LocalDate paidOn, @Min(0) Long version) {}
    public record RunRow(@NotNull UUID employeeId,
                         @NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal amount,
                         @Min(0) Long version, @NotNull @Min(0) Long employeeVersion) {}
    public record RunInput(@NotNull LocalDate paidOn, @NotEmpty List<@Valid @NotNull RunRow> rows) {}
    public record PendingLeave(UUID id,String name,String kind,LocalDate startsOn,LocalDate endsOn,OffsetDateTime requestedAt) {}
    public record LeaveAlerts(long pendingCount,List<PendingLeave> items) {}
    private record Employee(UUID id, LocalDate joined, LocalDate exited, LocalDate archived, String currency,
                            BigDecimal salary,long version) {}

    @GetMapping("/me")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('EMPLOYEE_SELF:READ')")
    public ResponseEntity<Map<String,Object>> self() {
        var user=CurrentUser.require().id();
        var employee=db.queryForList("SELECT id FROM employees WHERE user_id=? AND archived_at IS NULL",UUID.class,user);
        if (employee.isEmpty()) return privateResponse(Map.of("linked",false,"leave",List.of(),"earnings",List.of()));
        var id=employee.getFirst();
        var earnings=db.queryForList("""
            SELECT period::text,amount,currency,paid_on::text AS "paidOn",
                CASE WHEN base_amount IS NOT NULL THEN greatest(base_amount-amount,0) END AS "deduction"
            FROM employee_payroll WHERE employee_id=? AND paid_on IS NOT NULL ORDER BY period DESC LIMIT 12
            """,id);
        return privateResponse(Map.of("linked",true,"leave",leaveRows("WHERE l.employee_id=?",id),"earnings",earnings));
    }

    @PostMapping("/leave")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('EMPLOYEE_SELF:READ') and hasAuthority('EMPLOYEE_SELF:CREATE'))")
    @Transactional
    public UUID request(@Valid @RequestBody LeaveInput input) {
        var employee=db.queryForList("SELECT id FROM employees WHERE user_id=? AND archived_at IS NULL",
            UUID.class,CurrentUser.require().id()).stream().findFirst()
            .orElseThrow(() -> ApiException.bad("Ask a Super Admin to link your employee record."));
        var profile=lockEmployee(employee,false);
        if (!db.queryForList("SELECT id FROM employees WHERE id=? AND user_id=?",UUID.class,employee,
            CurrentUser.require().id()).contains(employee)) throw ApiException.forbidden();
        if (input.startsOn().getYear()<1900 || input.endsOn().getYear()>9998
            || input.startsOn().isBefore(profile.joined()) || input.endsOn().isBefore(input.startsOn())
            || input.endsOn().isAfter(input.startsOn().plusDays(365))
            || (profile.exited()!=null && input.endsOn().isAfter(profile.exited())))
            throw ApiException.bad("Choose a valid leave range within employment and up to 366 days.");
        if (Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM employee_leave_requests WHERE employee_id=? AND status<>'REJECTED'
            AND starts_on<=? AND ends_on>=?)
            """,Boolean.class,employee,input.endsOn(),input.startsOn())))
            throw ApiException.conflict("This leave overlaps a pending or approved request.");
        return db.queryForObject("""
            INSERT INTO employee_leave_requests(employee_id,kind,starts_on,ends_on,note)
            VALUES (?,?,?,?,?) RETURNING id
            """,UUID.class,employee,input.kind().name(),input.startsOn(),input.endsOn(),input.note().strip());
    }

    @GetMapping("/leave")
    @PreAuthorize(LEAVE_READ)
    public ResponseEntity<List<Map<String,Object>>> requests() {
        return privateResponse(leaveRows(""));
    }

    @GetMapping("/leave/alerts")
    @PreAuthorize(LEAVE_READ)
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ResponseEntity<LeaveAlerts> leaveAlerts() {
        long count=db.queryForObject("SELECT count(*) FROM employee_leave_requests WHERE status='PENDING'",Long.class);
        var items=db.query("""
            SELECT l.id,e.name,l.kind,l.starts_on,l.ends_on,l.requested_at
            FROM employee_leave_requests l JOIN employees e ON e.id=l.employee_id
            WHERE l.status='PENDING' ORDER BY l.requested_at DESC,l.id LIMIT 5
            """,(r,n)->new PendingLeave(r.getObject("id",UUID.class),r.getString("name"),
            r.getString("kind"),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class),
            r.getObject("requested_at",OffsetDateTime.class)));
        return privateResponse(new LeaveAlerts(count,items));
    }

    @PostMapping("/leave/{id}/review")
    @PreAuthorize(LEAVE_UPDATE)
    @Transactional
    public void review(@PathVariable UUID id,@Valid @RequestBody Review review) {
        var employee=db.queryForList("SELECT employee_id FROM employee_leave_requests WHERE id=?",
            UUID.class,id).stream().findFirst().orElseThrow(()->ApiException.notFound("Leave request"));
        lockEmployee(employee,true);
        if (db.update("""
            UPDATE employee_leave_requests
            SET status=?,reviewed_at=now(),reviewed_by=?
            WHERE id=? AND status='PENDING'
            """,review.approved()?"APPROVED":"REJECTED",CurrentUser.require().id(),id)!=1)
            throw ApiException.conflict("This leave request is no longer pending.");
        audit.record(review.approved()?"APPROVE":"REJECT","EMPLOYEE_LEAVE",id);
    }

    @GetMapping("/run")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('PAYROLL:READ')")
    public ResponseEntity<List<Map<String,Object>>> run(@RequestParam String month) {
        return privateResponse(runRows(period(month)));
    }

    private List<Map<String,Object>> runRows(LocalDate from) {
        var to=from.plusMonths(1).minusDays(1);
        return db.queryForList("""
            SELECT e.id,e.name,e.version AS "employeeVersion",e.salary AS "baseSalary",e.currency AS "baseCurrency",coalesce(p.currency,e.currency) AS currency,
                p.amount,p.paid_on::text AS "paidOn",p.version,
                coalesce(l.approved,0) AS "approvedDays",coalesce(l.unpaid,0) AS "unpaidDays"
            FROM employees e
            LEFT JOIN employee_payroll p ON p.employee_id=e.id AND p.period=?
            LEFT JOIN LATERAL (
                SELECT sum(least(r.ends_on,?::date)-greatest(r.starts_on,?::date)+1) AS approved,
                    sum(least(r.ends_on,?::date)-greatest(r.starts_on,?::date)+1) FILTER (WHERE r.kind='UNPAID') AS unpaid
                FROM employee_leave_requests r WHERE r.employee_id=e.id AND r.status='APPROVED'
                    AND r.starts_on<=? AND r.ends_on>=?
            ) l ON true
            WHERE p.employee_id IS NOT NULL OR
                (e.joined_on<=? AND (e.exited_on IS NULL OR e.exited_on>=?)
                    AND (e.archived_at IS NULL OR (e.archived_at AT TIME ZONE 'Asia/Dubai')::date>=?))
            ORDER BY lower(e.name),e.id
            """,from,to,from,to,from,to,from,to,from,from);
    }

    @PostMapping("/run")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('PAYROLL:READ') and hasAuthority('PAYROLL:UPDATE'))")
    @Transactional
    public int runPay(@RequestParam String month,@Valid @RequestBody RunInput input) {
        var from=payablePeriod(month);
        var submitted=new java.util.TreeMap<UUID,RunRow>();
        for (var row:input.rows()) {
            if (submitted.put(row.employeeId(),row)!=null) throw ApiException.bad("An employee is listed twice.");
        }
        var unpaid=new java.util.HashSet<UUID>();
        for (var row:runRows(from)) {
            if (row.get("paidOn")==null) unpaid.add((UUID)row.get("id"));
        }
        if (!unpaid.equals(submitted.keySet()))
            throw ApiException.conflict("The unpaid employee list changed. Refresh this month before running pay.");
        for (var row:submitted.values()) {
            var employee=lockEmployee(row.employeeId(),true);
            if (employee.version()!=row.employeeVersion())
                throw ApiException.conflict("An employee record changed. Refresh this month before running pay.");
            savePay(employee,from,new PayInput(row.amount(),input.paidOn(),row.version()));
        }
        return submitted.size();
    }

    @PutMapping("/run/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('PAYROLL:READ') and hasAuthority('PAYROLL:UPDATE'))")
    @Transactional
    public void save(@PathVariable UUID id,@RequestParam String month,@Valid @RequestBody PayInput input) {
        var from=payablePeriod(month);
        savePay(lockEmployee(id,true),from,input);
    }

    private void savePay(Employee employee,LocalDate from,PayInput input) {
        var id=employee.id();
        var to=from.plusMonths(1).minusDays(1);
        if (employee.joined().isAfter(to) || (employee.exited()!=null && employee.exited().isBefore(from))
            || (employee.archived()!=null && employee.archived().isBefore(from)))
            throw ApiException.bad("Employee was outside employment for this month.");
        if (input.paidOn()!=null && (input.paidOn().isBefore(employee.joined())
            || input.paidOn().isAfter(LocalDate.now(OFFICE_ZONE))))
            throw ApiException.bad("Choose a payment date between joining and today.");
        int written;
        if (input.version()==null) {
            written=db.update("""
                INSERT INTO employee_payroll(employee_id,period,currency,amount,paid_on,base_amount) VALUES (?,?,?,?,?,?)
                ON CONFLICT DO NOTHING
                """,id,from,employee.currency(),input.amount(),input.paidOn(),employee.salary());
        } else {
            written=db.update("""
                UPDATE employee_payroll SET amount=?,paid_on=?,version=version+1,
                    base_amount=coalesce(base_amount,CASE WHEN currency=? THEN ?::numeric END)
                WHERE employee_id=? AND period=? AND version=? AND paid_on IS NULL
                """,input.amount(),input.paidOn(),employee.currency(),employee.salary(),id,from,input.version());
        }
        if (written!=1) throw ApiException.conflict("Payroll changed or was already recorded as paid. Refresh this month.");
        audit.record(input.paidOn()==null?"SAVE_PAYROLL":"RECORD_PAYROLL_PAID","EMPLOYEE",id);
    }

    private List<Map<String,Object>> leaveRows(String condition,Object... args) {
        return db.queryForList("""
            SELECT l.id,e.name,l.kind,l.starts_on::text AS "startsOn",l.ends_on::text AS "endsOn",l.note,l.status
            FROM employee_leave_requests l JOIN employees e ON e.id=l.employee_id
            """+condition+" ORDER BY (l.status='PENDING') DESC,l.requested_at DESC,l.id",args);
    }

    private Employee lockEmployee(UUID id,boolean includeArchived) {
        return db.query("""
            SELECT id,joined_on,exited_on,(archived_at AT TIME ZONE 'Asia/Dubai')::date AS archived_on,currency,salary,version
            FROM employees WHERE id=? AND (? OR archived_at IS NULL) FOR UPDATE
            """,(r,n)->new Employee(id,r.getObject("joined_on",LocalDate.class),r.getObject("exited_on",LocalDate.class),
                r.getObject("archived_on",LocalDate.class),r.getString("currency"),r.getBigDecimal("salary"),r.getLong("version")),id,includeArchived)
            .stream().findFirst().orElseThrow(()->ApiException.notFound("Employee"));
    }

    private static LocalDate period(String value) {
        if (!value.matches("[0-9]{4}-(0[1-9]|1[0-2])")) throw ApiException.bad("Choose a payroll month.");
        var month=YearMonth.parse(value);
        if (month.getYear()<1900 || month.getYear()>9998) throw ApiException.bad("Choose a month between 1900 and 9998.");
        return month.atDay(1);
    }

    private static LocalDate payablePeriod(String month) {
        var period=period(month);
        if (YearMonth.from(period).isAfter(YearMonth.now(OFFICE_ZONE)))
            throw ApiException.bad("Future months can be previewed before payroll is recorded.");
        return period;
    }

    private static <T> ResponseEntity<T> privateResponse(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
