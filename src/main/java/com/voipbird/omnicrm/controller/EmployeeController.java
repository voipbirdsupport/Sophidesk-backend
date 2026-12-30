package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.util.CredentialCipher;
import tools.jackson.databind.json.JsonMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees")
@PreAuthorize(EmployeeController.READ)
@RequiredArgsConstructor
public class EmployeeController {
    static final String READ = "hasRole('SUPER_ADMIN') or hasAuthority('EMPLOYEES:READ')";
    private static final String CREATE = "hasRole('SUPER_ADMIN') or (hasAuthority('EMPLOYEES:READ') and hasAuthority('EMPLOYEES:CREATE'))";
    private static final String UPDATE = "hasRole('SUPER_ADMIN') or (hasAuthority('EMPLOYEES:READ') and hasAuthority('EMPLOYEES:UPDATE'))";
    private static final String DELETE = "hasRole('SUPER_ADMIN') or (hasAuthority('EMPLOYEES:READ') and hasAuthority('EMPLOYEES:DELETE'))";
    private static final int MAX_PHOTO = 2 * 1024 * 1024;
    private static final String SINGLE_DEPARTMENT = """
        (SELECT CASE WHEN count(*)=1 THEN min(d.name) END
           FROM user_departments ud JOIN departments d ON d.id=ud.department_id
           WHERE ud.user_id=u.id AND d.active)
        """;
    private static final int MAX_DOCUMENT = 5 * 1024 * 1024;
    private final JdbcTemplate db;
    private final AuditService audit;
    private final CredentialCipher cipher;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Details(@NotBlank @Size(max = 150) String name, @Email @Size(max = 254) String email,
                          @Size(max = 60) String phone, @Size(max = 120) String department,
                          @Size(max = 120) String jobTitle, @NotNull LocalDate joinedOn,
                          LocalDate exitedOn, UUID userId, @Size(max = 4000) String notes,
                          @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal salary,
                          @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency, @Valid BankDetails bankDetails,
                          @Size(max=MAX_PHOTO) byte[] photo) {}
    public record BankDetails(@NotBlank @Size(max=180) String bank, @NotBlank @Size(max=150) String accountHolder,
                              @NotBlank @Size(max=45) String iban) {}
    public record Employee(UUID id, Details details, long version) {}
    public record Document(UUID id, String filename, String mediaType, int size) {}
    public record User(UUID id, String name, String email, String department, String phone) {}
    public record IncrementInput(@NotNull @Positive @Digits(integer = 14, fraction = 2) BigDecimal amount,
                                 @NotNull LocalDate effectiveOn) {}
    public record SalaryIncrement(UUID id, BigDecimal amount, LocalDate effectiveOn,
                                  BigDecimal previousSalary, BigDecimal newSalary, String currency) {}

    private static final RowMapper<Employee> EMPLOYEE = (r, n) -> new Employee(
        r.getObject("id", UUID.class), new Details(r.getString("name"), r.getString("email"),
        r.getString("phone"), r.getString("department"), r.getString("job_title"),
        r.getObject("joined_on", LocalDate.class), r.getObject("exited_on", LocalDate.class),
        r.getObject("user_id", UUID.class), r.getString("notes"), r.getBigDecimal("salary"),
        r.getString("currency"),null,null), r.getLong("version"));

    @GetMapping
    public List<Employee> list() {
        return db.query("""
            SELECT e.id,e.name,e.email,e.job_title,e.joined_on,e.exited_on,e.user_id,e.notes,e.salary,e.currency,e.version,
                coalesce(nullif(btrim(e.phone),''),u.phone) AS phone,
                coalesce(nullif(btrim(e.department),''),%s) AS department
            FROM employees e LEFT JOIN app_users u ON u.id=e.user_id AND u.active AND u.deleted_at IS NULL
            WHERE e.archived_at IS NULL ORDER BY lower(e.name),e.id
            """.formatted(SINGLE_DEPARTMENT), EMPLOYEE);
    }

    @GetMapping("/users")
    public List<User> users() {
        return db.query("""
            SELECT u.id,u.display_name,u.email,u.phone,%s AS department
            FROM app_users u WHERE u.active AND u.deleted_at IS NULL ORDER BY lower(u.display_name),u.id
            """.formatted(SINGLE_DEPARTMENT), (r,n) -> new User(r.getObject("id",UUID.class),r.getString("display_name"),
                r.getString("email"),r.getString("department"),r.getString("phone")));
    }

    @PostMapping
    @PreAuthorize(CREATE)
    @Transactional
    public UUID create(@Valid @RequestBody Details input) {
        validate(input, null);
        var id = db.queryForObject("""
            INSERT INTO employees(name,email,phone,department,job_title,joined_on,exited_on,user_id,notes,salary,currency)
            VALUES (?,?,?,?,?,?,?,?,?,?,?) RETURNING id
            """, UUID.class, fields(input));
        saveBankDetails(id,input.bankDetails());
        savePhoto(id,input.photo());
        audit.record("CREATE", "EMPLOYEE", id);
        return id;
    }

    @PutMapping("/{id}")
    @PreAuthorize(UPDATE)
    @Transactional
    public void update(@PathVariable UUID id, @RequestParam @Min(0) long version, @Valid @RequestBody Details input) {
        var current = db.query("SELECT * FROM employees WHERE id=? AND archived_at IS NULL FOR UPDATE", EMPLOYEE,id)
            .stream().findFirst().orElseThrow(() -> ApiException.notFound("Employee"));
        if (current.version()!=version) throw ApiException.conflict("Employee record changed. Refresh before saving.");
        if (!java.util.Objects.equals(input.userId(), current.details().userId()) && Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM attendance_shifts WHERE employee_id=? AND ended_at IS NULL)",Boolean.class,id)))
            throw ApiException.conflict("Clock out before changing the linked account.");
        validate(input, id);
        Object[] fields = fields(input);
        Object[] args = java.util.Arrays.copyOf(fields, fields.length + 2);
        args[fields.length] = id;
        args[fields.length + 1] = version;
        if (db.update("""
            UPDATE employees SET name=?,email=?,phone=?,department=?,job_title=?,joined_on=?,exited_on=?,
              user_id=?,notes=?,salary=?,currency=?,version=version+1 WHERE id=? AND version=?
            """, args) != 1) throw ApiException.conflict("Employee record changed. Refresh before saving.");
        saveBankDetails(id,input.bankDetails());
        savePhoto(id,input.photo());
        audit.record("UPDATE", "EMPLOYEE", id);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable UUID id) {
        return db.query("""
            SELECT p.media_type,p.content FROM employee_photos p JOIN employees e ON e.id=p.employee_id
            WHERE e.id=? AND e.archived_at IS NULL
            """, (r,n)->ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType(r.getString("media_type")))
            .header("X-Content-Type-Options","nosniff").body(r.getBytes("content")),id)
            .stream().findFirst().orElseGet(()->ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    private void savePhoto(UUID id,byte[] bytes) {
        if (bytes==null) return;
        if (bytes.length==0 || bytes.length>MAX_PHOTO) throw ApiException.bad("Choose a photo up to 2 MB.");
        String type;
        if (starts(bytes,0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a)) type="image/png";
        else if (starts(bytes,0xff,0xd8,0xff)) type="image/jpeg";
        else throw ApiException.bad("Upload a PNG or JPEG photo.");
        db.update("""
            INSERT INTO employee_photos(employee_id,media_type,content) VALUES (?,?,?)
            ON CONFLICT(employee_id) DO UPDATE SET media_type=excluded.media_type,content=excluded.content
            """,id,type,bytes);
        audit.record("SAVE_PHOTO","EMPLOYEE",id);
    }

    @GetMapping("/{id}/bank-details")
    public ResponseEntity<BankDetails> bankDetails(@PathVariable UUID id) {
        requireEmployee(id);
        var encrypted=db.queryForObject("SELECT bank_details_encrypted FROM employees WHERE id=?",String.class,id);
        if (encrypted==null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        var result=JSON.readValue(cipher.decrypt(encrypted,id+":employee-bank"),BankDetails.class);
        audit.record("VIEW_BANK_DETAILS","EMPLOYEE",id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    private void saveBankDetails(UUID id,BankDetails details) {
        if (details==null) return;
        var iban=details.iban().replaceAll("\\s+","").toUpperCase(java.util.Locale.ROOT);
        if (!iban.matches("AE[0-9]{21}") || new java.math.BigInteger(iban.substring(4)+"1014"+iban.substring(2,4))
            .mod(java.math.BigInteger.valueOf(97)).intValue()!=1) throw ApiException.bad("Enter a valid UAE IBAN.");
        var bank=new BankDetails(details.bank().strip(),details.accountHolder().strip(),iban);
        db.update("UPDATE employees SET bank_details_encrypted=? WHERE id=?",
            cipher.encrypt(JSON.writeValueAsString(bank),id+":employee-bank"),id);
        audit.record("SAVE_BANK_DETAILS","EMPLOYEE",id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(DELETE)
    @Transactional
    public void archive(@PathVariable UUID id, @RequestParam @Min(0) long version) {
        var employee = db.query("SELECT * FROM employees WHERE id=? AND archived_at IS NULL FOR UPDATE",EMPLOYEE,id)
            .stream().findFirst().orElseThrow(() -> ApiException.notFound("Employee"));
        if (employee.version()!=version) throw ApiException.conflict("Employee record changed. Refresh before deleting.");
        if (Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM attendance_shifts WHERE employee_id=? AND ended_at IS NULL)
            """,Boolean.class,id))) throw ApiException.conflict("Clock out before deleting the employee.");
        db.update("UPDATE employees SET archived_at=now(),user_id=NULL,version=version+1 WHERE id=?",id);
        audit.record("ARCHIVE","EMPLOYEE",id);
    }

    @GetMapping("/{id}/salary-increments")
    public List<SalaryIncrement> salaryIncrements(@PathVariable UUID id) {
        requireEmployee(id);
        return db.query("""
            SELECT id,amount,effective_on,previous_salary,new_salary,currency
            FROM employee_salary_increments WHERE employee_id=? ORDER BY effective_on DESC,recorded_at DESC,id
            """, (r,n) -> new SalaryIncrement(r.getObject("id",UUID.class),r.getBigDecimal("amount"),
            r.getObject("effective_on",LocalDate.class),r.getBigDecimal("previous_salary"),
            r.getBigDecimal("new_salary"),r.getString("currency")),id);
    }

    @PostMapping("/{id}/salary-increments")
    @PreAuthorize(UPDATE)
    @Transactional
    public UUID addSalaryIncrement(@PathVariable UUID id, @RequestParam @Min(0) long version,
                                   @Valid @RequestBody IncrementInput input) {
        var employee = db.query("SELECT * FROM employees WHERE id=? AND archived_at IS NULL FOR UPDATE",EMPLOYEE,id)
            .stream().findFirst().orElseThrow(() -> ApiException.notFound("Employee"));
        if (employee.version()!=version) throw ApiException.conflict("Employee record changed. Refresh before saving.");
        var details = employee.details();
        if (details.salary()==null) throw ApiException.bad("Set the employee's monthly salary first.");
        var date = input.effectiveOn();
        if (date.isBefore(details.joinedOn()) || (details.exitedOn()!=null && date.isAfter(details.exitedOn()))
            || date.isAfter(LocalDate.now(ZoneId.of("Asia/Dubai"))))
            throw ApiException.bad("Choose a date during employment, up to today.");
        var previous = details.salary();
        var salary = previous.add(input.amount());
        if (salary.precision()-salary.scale()>14) throw ApiException.bad("The new monthly salary is too large.");
        var increment = db.queryForObject("""
            INSERT INTO employee_salary_increments(employee_id,amount,effective_on,previous_salary,new_salary,currency)
            VALUES (?,?,?,?,?,?) RETURNING id
            """,UUID.class,id,input.amount(),date,previous,salary,details.currency());
        db.update("UPDATE employees SET salary=?,version=version+1 WHERE id=?",salary,id);
        audit.record("CREATE","EMPLOYEE_SALARY_INCREMENT",increment);
        return increment;
    }

    @GetMapping("/{id}/documents")
    public List<Document> documents(@PathVariable UUID id) {
        requireEmployee(id);
        return db.query("""
            SELECT id,filename,media_type,octet_length(content) FROM employee_documents
            WHERE employee_id=? ORDER BY created_at DESC,id
            """, (r,n) -> new Document(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getInt(4)), id);
    }

    @PostMapping(path = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(UPDATE)
    @Transactional
    public UUID upload(@PathVariable UUID id, @RequestParam MultipartFile file) throws IOException {
        if (db.queryForList("SELECT id FROM employees WHERE id=? AND archived_at IS NULL FOR UPDATE", UUID.class, id).isEmpty())
            throw ApiException.notFound("Employee");
        if (file.isEmpty() || file.getSize() > MAX_DOCUMENT) throw ApiException.bad("Choose a file up to 5 MB.");
        if (db.queryForObject("SELECT count(*) FROM employee_documents WHERE employee_id=?", Long.class,id) >= 30)
            throw ApiException.bad("An employee can have up to 30 documents.");
        byte[] bytes = file.getBytes();
        String type = fileType(bytes);
        String name = file.getOriginalFilename();
        name = name == null ? "" : name.replace('\\', '/').replaceAll("[\\p{Cntrl}]", "");
        name = name.substring(name.lastIndexOf('/') + 1).strip();
        if (name.isEmpty() || name.length() > 180) throw ApiException.bad("Choose a filename between 1 and 180 characters.");
        var document = db.queryForObject("""
            INSERT INTO employee_documents(employee_id,filename,media_type,content) VALUES (?,?,?,?) RETURNING id
            """, UUID.class, id, name, type, bytes);
        audit.record("UPLOAD", "EMPLOYEE_DOCUMENT", document);
        return document;
    }

    @GetMapping("/{id}/documents/{document}")
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID document) {
        requireEmployee(id);
        var result = db.query("""
            SELECT filename,content FROM employee_documents WHERE employee_id=? AND id=?
            """, (r,n) -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
              .contentType(MediaType.APPLICATION_OCTET_STREAM)
              .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                  .filename(r.getString(1), StandardCharsets.UTF_8).build().toString())
              .body(r.getBytes(2)), id, document).stream().findFirst().orElseThrow(() -> ApiException.notFound("Document"));
        audit.record("DOWNLOAD", "EMPLOYEE_DOCUMENT", document);
        return result;
    }

    private void requireEmployee(UUID id) {
        if (db.queryForList("SELECT id FROM employees WHERE id=? AND archived_at IS NULL",UUID.class,id).isEmpty())
            throw ApiException.notFound("Employee");
    }

    private void validate(Details input, UUID current) {
        if (input.exitedOn() != null && input.exitedOn().isBefore(input.joinedOn()))
            throw ApiException.bad("Exit date cannot precede joining date.");
        if (input.userId() == null) return;
        if (current != null && !db.queryForList("SELECT id FROM employees WHERE id=? AND user_id=?",
            UUID.class,current,input.userId()).isEmpty()) return;
        if (db.queryForList("SELECT id FROM app_users WHERE id=? AND active AND deleted_at IS NULL FOR UPDATE",
            UUID.class,input.userId()).isEmpty()) throw ApiException.bad("Choose an active user.");
        if (db.queryForList("SELECT id FROM employees WHERE user_id=?",UUID.class,input.userId()).stream().anyMatch(id -> !id.equals(current)))
            throw ApiException.conflict("This user is already linked to another employee.");
    }

    private static Object[] fields(Details d) {
        return new Object[]{d.name().strip(),d.email(),d.phone(),d.department(),d.jobTitle(),d.joinedOn(),
            d.exitedOn(),d.userId(),d.notes(),d.salary(),d.currency()};
    }

    private static String fileType(byte[] bytes) {
        if (starts(bytes, 0x25,0x50,0x44,0x46,0x2d)) return "application/pdf";
        if (starts(bytes, 0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a)) return "image/png";
        if (starts(bytes, 0xff,0xd8,0xff)) return "image/jpeg";
        throw ApiException.bad("Upload a PDF, PNG or JPEG.");
    }

    private static boolean starts(byte[] bytes, int... header) {
        if (bytes.length < header.length) return false;
        for (int i = 0; i < header.length; i++) if ((bytes[i] & 255) != header[i]) return false;
        return true;
    }
}
