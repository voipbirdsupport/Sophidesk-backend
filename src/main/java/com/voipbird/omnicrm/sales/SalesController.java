package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.sales.SalesData.*;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;

@RestController
@RequestMapping("/api/v1/sales")
@RequiredArgsConstructor
@Transactional(readOnly=true)
@PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('SALES_DOCUMENTS:READ')")
public class SalesController {
    private static final String CREATE="hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:CREATE'))";
    private static final String UPDATE="hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:UPDATE'))";
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private final JdbcTemplate db;
    private final AuditService audit;

    private void changed(int rows) {
        if(rows!=1) throw ApiException.conflict("Record changed. Reload before saving.");
    }
    private String read(String sql,Object... args) {
        return db.queryForList(sql,String.class,args).stream().findFirst().orElseThrow(()->ApiException.notFound("Sales record"));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Object settings() {
        return JSON.readTree(read("SELECT jsonb_build_object('profile',profile,'version',version)::text FROM sales_company"));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public void settings(@RequestParam long version,@Valid @RequestBody Company company) {
        company.validateLogo();
        changed(db.update("UPDATE sales_company SET profile=?::jsonb,version=version+1 WHERE version=?",
            JSON.writeValueAsString(company),version));
        audit.record("UPDATE","SALES_COMPANY",null);
    }

    @GetMapping("/defaults")
    public Map<String,String> defaults() {
        return Map.of("terms",read("SELECT coalesce(profile->>'terms','') FROM sales_company"));
    }

    @GetMapping("/customers")
    public List<?> customers() {
        return db.queryForList("""
            SELECT id,version,profile->>'name' AS name,profile->>'company' AS company,profile->>'email' AS email,
            profile->>'phone' AS phone,profile->>'currency' AS currency,profile->>'balance' AS balance,
            profile->'fields'->>'mobile' AS mobile FROM sales_customers ORDER BY updated_at DESC,id
            """);
    }

    @GetMapping("/customers/{id}")
    public Object customer(@PathVariable UUID id) {
        return JSON.readTree(read("SELECT jsonb_build_object('id',id,'profile',profile,'version',version)::text FROM sales_customers WHERE id=?",id));
    }

    @PostMapping("/customers") @Transactional @PreAuthorize(CREATE)
    public UUID createCustomer(@Valid @RequestBody Customer input) {
        var id=db.queryForObject("INSERT INTO sales_customers(profile) VALUES (?::jsonb) RETURNING id",UUID.class,JSON.writeValueAsString(input));
        audit.record("CREATE","SALES_CUSTOMER",id);
        return id;
    }

    @PutMapping("/customers/{id}") @Transactional @PreAuthorize(UPDATE)
    public UUID updateCustomer(@PathVariable UUID id,@RequestParam long version,@Valid @RequestBody Customer input) {
        changed(db.update("UPDATE sales_customers SET profile=?::jsonb,version=version+1,updated_at=now() WHERE id=? AND version=?",
            JSON.writeValueAsString(input),id,version));
        audit.record("UPDATE","SALES_CUSTOMER",id);
        return id;
    }

    @GetMapping("/estimates")
    public List<?> estimates() {
        return db.queryForList("""
            SELECT id,version,serial_no AS number,document->>'date' AS date,document->>'reference' AS reference,
            billing->>'name' AS customer,status,(SELECT i.id FROM sales_invoices i WHERE i.estimate_id=sales_estimates.id) AS invoice,document->>'currency' AS currency,total::text AS amount
            FROM sales_estimates ORDER BY serial_no DESC
            """);
    }

    @GetMapping("/estimates/{id}")
    public Object estimate(@PathVariable UUID id) {
        return JSON.readTree(read("""
            SELECT jsonb_build_object('id',id,'number',serial_no,'version',version,'status',status,
            'invoice',(SELECT i.id FROM sales_invoices i WHERE i.estimate_id=sales_estimates.id),'created',created_at,'updated',updated_at,'billing',billing,'company',company,'document',document,'amount',total::text)::text
            FROM sales_estimates WHERE id=?
            """,id));
    }

    private String billing(UUID id) {
        var profile=read("SELECT profile::text FROM sales_customers WHERE id=?",id);
        return JSON.writeValueAsString(JSON.readValue(profile,Customer.class).billing());
    }

    @PostMapping("/estimates") @Transactional @PreAuthorize(CREATE)
    public UUID createEstimate(@Valid @RequestBody Estimate input) {
        var id=db.queryForObject("""
            INSERT INTO sales_estimates(customer_id,billing,company,document,total)
            SELECT ?,?::jsonb,profile,?::jsonb,? FROM sales_company RETURNING id
            """,UUID.class,input.customerId(),billing(input.customerId()),JSON.writeValueAsString(input),input.total());
        audit.record("CREATE","ESTIMATE",id);
        return id;
    }

    @PutMapping("/estimates/{id}") @Transactional @PreAuthorize(UPDATE)
    public UUID revise(@PathVariable UUID id,@RequestParam long version,@Valid @RequestBody Estimate input) {
        changed(db.update("""
            UPDATE sales_estimates SET customer_id=?,billing=?::jsonb,company=(SELECT profile FROM sales_company),
              document=?::jsonb,total=?,version=version+1,updated_at=now()
            WHERE id=? AND version=? AND status='DRAFT'
            """,input.customerId(),billing(input.customerId()),JSON.writeValueAsString(input),input.total(),id,version));
        audit.record("UPDATE","ESTIMATE",id);
        return id;
    }

    @PutMapping("/estimates/{id}/status") @Transactional @PreAuthorize(UPDATE)
    public void status(@PathVariable UUID id,@RequestParam long version,
                       @RequestParam @Pattern(regexp="SENT|ACCEPTED|DECLINED") String status) {
        String expected="SENT".equals(status)?"DRAFT":"SENT";
        changed(db.update("UPDATE sales_estimates SET status=?,version=version+1,updated_at=now() WHERE id=? AND version=? AND status=?",
            status,id,version,expected));
        audit.record(status,"ESTIMATE",id);
    }

    @GetMapping("/invoices")
    public List<?> invoices() {
        return db.queryForList("""
            SELECT id,version,serial_no AS number,estimate_id AS source,issued::text AS date,due::text AS due,
              document->>'reference' AS reference,billing->>'name' AS customer,
              document->>'currency' AS currency,total::text AS amount,(total-paid)::text AS balance,sent,
              (SELECT max(paid_on)::text FROM sales_payments WHERE invoice_id=i.id) AS settled
            FROM sales_invoices i ORDER BY serial_no DESC
            """);
    }

    @GetMapping("/invoices/{id}")
    public Object invoice(@PathVariable UUID id) {
        return JSON.readTree(read("""
            SELECT jsonb_build_object('id',id,'number',serial_no,'version',version,'sent',sent,
              'estimate',(SELECT serial_no FROM sales_estimates WHERE id=i.estimate_id),
              'billing',billing,'company',company,'document',document,'amount',total::text,
              'balance',(total-paid)::text,'due',due,'mode',payment_mode,
              'payments',coalesce((SELECT jsonb_agg(jsonb_build_object('id',p.id,'date',p.paid_on,
                'amount',p.amount::text,'method',p.method,'reference',p.reference) ORDER BY p.paid_on,p.created_at)
                FROM sales_payments p WHERE p.invoice_id=i.id),'[]'::jsonb))::text
            FROM sales_invoices i WHERE id=?
            """,id));
    }

    @PostMapping("/invoices") @Transactional @PreAuthorize(CREATE)
    public UUID createInvoice(@Valid @RequestBody Invoice input) {
        var d=input.document();
        var id=db.queryForObject("""
            INSERT INTO sales_invoices(customer_id,billing,company,document,issued,due,payment_mode,total)
            SELECT ?,?::jsonb,profile,?::jsonb,?,?,?,? FROM sales_company RETURNING id
            """,UUID.class,d.customerId(),billing(d.customerId()),JSON.writeValueAsString(d),
            d.date(),input.due(),input.mode(),input.total());
        audit.record("CREATE","INVOICE",id);
        return id;
    }

    @PutMapping("/invoices/{id}") @Transactional @PreAuthorize(UPDATE)
    public UUID editInvoice(@PathVariable UUID id,@RequestParam long version,@Valid @RequestBody Invoice input) {
        var d=input.document();
        changed(db.update("""
            UPDATE sales_invoices SET customer_id=?,billing=?::jsonb,company=(SELECT profile FROM sales_company),
              document=?::jsonb,issued=?,due=?,payment_mode=?,total=?,version=version+1,updated_at=now()
            WHERE id=? AND version=? AND NOT sent AND paid=0 AND (estimate_id IS NULL OR customer_id=?)
            """,d.customerId(),billing(d.customerId()),JSON.writeValueAsString(d),d.date(),input.due(),
            input.mode(),input.total(),id,version,d.customerId()));
        audit.record("UPDATE","INVOICE",id);
        return id;
    }

    @PostMapping("/estimates/{id}/invoice") @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:CREATE') and hasAuthority('SALES_DOCUMENTS:UPDATE'))")
    public UUID convert(@PathVariable UUID id,@RequestParam long version) {
        // Lock the source and copy its original prices and addresses in one statement.
        var result=db.queryForList("""
            WITH source AS (
              UPDATE sales_estimates SET status='INVOICED',version=version+1,updated_at=now()
              WHERE id=? AND version=? AND status IN ('DRAFT','SENT','ACCEPTED') AND total>0
              RETURNING *, (now() AT TIME ZONE 'Asia/Dubai')::date AS today
            )
            INSERT INTO sales_invoices(estimate_id,customer_id,billing,company,document,issued,due,total)
            SELECT id,customer_id,billing,company,document || jsonb_build_object('date',today,'expiry',null),
              today,today,total FROM source RETURNING id
            """,UUID.class,id,version);
        if(result.isEmpty()) {
            var existing=db.queryForList("SELECT id FROM sales_invoices WHERE estimate_id=?",UUID.class,id);
            if(!existing.isEmpty()) return existing.getFirst();
            throw ApiException.conflict("Refresh the estimate. Only current, positive, non-declined estimates can be converted.");
        }
        audit.record("CONVERT","ESTIMATE",id);
        audit.record("CREATE","INVOICE",result.getFirst());
        return result.getFirst();
    }

    @PutMapping("/invoices/{id}/sent") @Transactional @PreAuthorize(UPDATE)
    public void markSent(@PathVariable UUID id,@RequestParam long version) {
        changed(db.update("UPDATE sales_invoices SET sent=true,version=version+1,updated_at=now() WHERE id=? AND version=? AND NOT sent",id,version));
        audit.record("SENT","INVOICE",id);
    }

    @PostMapping("/invoices/{id}/payments") @Transactional @PreAuthorize(UPDATE)
    public void payment(@PathVariable UUID id,@RequestParam long version,@Valid @RequestBody Payment payment) {
        if(payment.date().isAfter(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Dubai"))))
            throw ApiException.bad("Payment date cannot be in the future.");
        int rows=db.update("""
            UPDATE sales_invoices SET paid=paid+?,version=version+1,updated_at=now()
            WHERE id=? AND version=? AND sent AND issued<=? AND paid+?<=total
            """,payment.amount(),id,version,payment.date(),payment.amount());
        if(rows!=1) throw ApiException.conflict("Check the outstanding balance, invoice status and payment date, then refresh.");
        db.update("INSERT INTO sales_payments(invoice_id,amount,paid_on,method,reference) VALUES (?,?,?,?,?)",
            id,payment.amount(),payment.date(),payment.method(),payment.reference());
        audit.record("RECORD_PAYMENT","INVOICE",id);
    }

    @DeleteMapping("/{kind:customers|estimates|invoices}/{id}")
    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:DELETE'))")
    public void remove(@PathVariable String kind,@PathVariable UUID id,@RequestParam long version) {
        String sql=switch(kind){
            case "customers" -> """
                DELETE FROM sales_customers c WHERE id=? AND version=?
                AND NOT EXISTS(SELECT 1 FROM sales_estimates WHERE customer_id=c.id)
                AND NOT EXISTS(SELECT 1 FROM sales_invoices WHERE customer_id=c.id)
                """;
            case "estimates" -> "DELETE FROM sales_estimates WHERE id=? AND version=? AND status='DRAFT'";
            case "invoices" -> "DELETE FROM sales_invoices WHERE id=? AND version=? AND NOT sent AND paid=0 AND estimate_id IS NULL";
            default -> throw ApiException.bad("Invalid record");
        };
        if(db.update(sql,id,version)!=1)throw ApiException.conflict("This record changed, is linked or has been issued. Refresh and check its history.");
        audit.record("DELETE",kind.toUpperCase(Locale.ROOT),id);
    }

    @GetMapping("/lookup/customers")
    public List<?> findCustomer(@RequestParam @Size(max=160) String search){
        return db.queryForList("""
            SELECT id,profile->>'name' AS name,profile->>'email' AS email,profile->>'company' AS company,
                   profile->>'currency' AS currency FROM sales_customers
            WHERE position(lower(?) in lower(concat_ws(' ',profile->>'name',profile->>'company',profile->>'email',
                profile->>'phone',profile->'fields'->>'mobile',profile->'fields'->>'arabic')))>0
            ORDER BY starts_with(lower(profile->>'name'),lower(?)) DESC, updated_at DESC,id LIMIT 20
            """,search.strip(),search.strip());
    }

    @GetMapping("/lookup/items")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('INVENTORY:READ'))")
    public List<?> findItem(@RequestParam @Size(max=160) String search,@RequestParam @Pattern(regexp="AED|USD|INR|PKR") String currency){
        return db.queryForList("""
            SELECT id,product,rate::text AS rate,currency FROM inventory_items
            WHERE currency=? AND position(lower(?) in lower(product))>0
            ORDER BY starts_with(lower(product),lower(?)) DESC,product LIMIT 20
            """,currency,search.strip(),search.strip());
    }
}
