package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.config.WorkspaceFeatures;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sales")
@RequiredArgsConstructor
public class RecurringInvoiceController {
    private static final String READ = "hasRole('SUPER_ADMIN') or hasAuthority('SALES_DOCUMENTS:READ')";
    private static final String CREATE = "hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:CREATE'))";
    private static final String UPDATE = "hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:UPDATE'))";
    private static final ZoneId DUBAI = ZoneId.of("Asia/Dubai");
    private final JdbcTemplate db;
    private final AuditService audit;
    private final Clock clock;
    private final WorkspaceFeatures features;

    public enum Frequency { WEEKLY, MONTHLY, QUARTERLY, YEARLY }
    public record Create(@NotNull Frequency frequency, @NotNull LocalDate firstDate) {}
    public record State(@NotNull Boolean active) {}

    @GetMapping("/invoice-schedules")
    @PreAuthorize(READ)
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return db.queryForList("""
            SELECT id,source_invoice_id AS "sourceInvoiceId",source_number AS "sourceNumber",
              billing->>'name' AS customer, document->>'currency' AS currency,total::text AS amount,
              next_on::text AS "nextDate",frequency,active
            FROM sales_invoice_schedules ORDER BY active DESC,next_on,source_number
            """);
    }

    @PostMapping("/invoices/{id}/schedule")
    @PreAuthorize(CREATE)
    @Transactional
    public UUID create(@PathVariable UUID id, @Valid @RequestBody Create input) {
        var today = LocalDate.now(clock.withZone(DUBAI));
        if (input.firstDate().isBefore(today) || input.firstDate().getYear() > 9998) {
            throw ApiException.bad("Choose today or a future start date.");
        }
        var created = db.queryForList("""
            INSERT INTO sales_invoice_schedules(source_invoice_id,source_number,customer_id,billing,company,
              document,payment_mode,total,due_days,frequency,first_on,next_on)
            SELECT id,serial_no,customer_id,billing,company,document,payment_mode,total,due-issued,?,?,?
            FROM sales_invoices WHERE id=?
            ON CONFLICT(source_invoice_id) DO NOTHING RETURNING id
            """, UUID.class, input.frequency().name(), input.firstDate(), input.firstDate(), id);
        if (created.isEmpty()) {
            if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM sales_invoices WHERE id=?)", Boolean.class, id))) {
                throw ApiException.notFound("Invoice");
            }
            throw ApiException.conflict("This invoice already has a schedule. Manage it under Recurring invoices.");
        }
        var schedule = created.getFirst();
        audit.record("CREATE", "INVOICE_SCHEDULE", schedule);
        return schedule;
    }

    @PatchMapping("/invoice-schedules/{id}")
    @PreAuthorize(UPDATE)
    @Transactional
    public void update(@PathVariable UUID id, @Valid @RequestBody State state) {
        var changed = db.update("UPDATE sales_invoice_schedules SET active=? WHERE id=? AND active<>?",
            state.active(), id, state.active());
        if (changed == 1) {
            audit.record(state.active() ? "RESUME" : "PAUSE", "INVOICE_SCHEDULE", id);
        } else if (!Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM sales_invoice_schedules WHERE id=?)", Boolean.class, id))) {
            throw ApiException.notFound("Invoice schedule");
        }
    }

    @Scheduled(fixedDelayString = "${app.sales.invoice-schedule-poll-ms:60000}")
    @Transactional
    public void generateDueDrafts() {
        if (!features.enabled(WorkspaceFeatures.Feature.SALES)) return;
        var today = LocalDate.now(clock.withZone(DUBAI));
        var invoices = db.queryForList("""
            WITH due AS (
              SELECT * FROM sales_invoice_schedules WHERE active AND next_on<=?
              ORDER BY next_on,id LIMIT 25 FOR UPDATE SKIP LOCKED
            ), generated AS (
              INSERT INTO sales_invoices(recurring_schedule_id,customer_id,billing,company,document,
                issued,due,payment_mode,total)
              SELECT id,customer_id,billing,company,document || jsonb_build_object('date',next_on),
                next_on,next_on+due_days,payment_mode,total FROM due
              RETURNING id,recurring_schedule_id
            ), advanced AS (
              UPDATE sales_invoice_schedules s SET occurrence=s.occurrence+1,
                next_on=CAST(s.first_on + (s.occurrence+1) * CASE s.frequency
                  WHEN 'WEEKLY' THEN interval '1 week'
                  WHEN 'MONTHLY' THEN interval '1 month'
                  WHEN 'QUARTERLY' THEN interval '3 months'
                  ELSE interval '1 year' END AS date)
              FROM generated g WHERE s.id=g.recurring_schedule_id RETURNING g.id AS invoice_id
            )
            SELECT invoice_id FROM advanced
            """, UUID.class, today);
        for (var invoice : invoices) audit.recordAs(null, "GENERATE_RECURRING", "INVOICE", invoice);
    }
}
