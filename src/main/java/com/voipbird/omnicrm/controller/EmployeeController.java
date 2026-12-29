package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.service.AuditService;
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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RequiredArgsConstructor
public class EmployeeController {
    private static final int MAX_DOCUMENT = 5 * 1024 * 1024;
    private final JdbcTemplate db;
    private final AuditService audit;

    public record Details(@NotBlank @Size(max = 150) String name, @Email @Size(max = 254) String email,
                          @Size(max = 60) String phone, @Size(max = 120) String department,
                          @Size(max = 120) String jobTitle, @NotNull LocalDate joinedOn,
                          LocalDate exitedOn, UUID userId, @Size(max = 4000) String notes,
                          @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal salary,
                          @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency) {}
    public record Employee(UUID id, Details details, long version) {}
    public record Document(UUID id, String filename, String mediaType, int size) {}
    public record User(UUID id, String name) {}

    private static final RowMapper<Employee> EMPLOYEE = (r, n) -> new Employee(
        r.getObject("id", UUID.class), new Details(r.getString("name"), r.getString("email"),
        r.getString("phone"), r.getString("department"), r.getString("job_title"),
        r.getObject("joined_on", LocalDate.class), r.getObject("exited_on", LocalDate.class),
        r.getObject("user_id", UUID.class), r.getString("notes"), r.getBigDecimal("salary"),
        r.getString("currency")), r.getLong("version"));

    @GetMapping
    public List<Employee> list() {
        return db.query("SELECT * FROM employees ORDER BY lower(name),id", EMPLOYEE);
    }

    @GetMapping("/users")
    public List<User> users() {
        return db.query("""
            SELECT id,display_name FROM app_users WHERE active AND deleted_at IS NULL ORDER BY lower(display_name),id
            """, (r,n) -> new User(r.getObject(1,UUID.class),r.getString(2)));
    }

    @PostMapping
    @Transactional
    public UUID create(@Valid @RequestBody Details input) {
        validate(input, null);
        var id = db.queryForObject("""
            INSERT INTO employees(name,email,phone,department,job_title,joined_on,exited_on,user_id,notes,salary,currency)
            VALUES (?,?,?,?,?,?,?,?,?,?,?) RETURNING id
            """, UUID.class, fields(input));
        audit.record("CREATE", "EMPLOYEE", id);
        return id;
    }

    @PutMapping("/{id}")
    @Transactional
    public void update(@PathVariable UUID id, @RequestParam @Min(0) long version, @Valid @RequestBody Details input) {
        var current = db.query("SELECT * FROM employees WHERE id=? FOR UPDATE", EMPLOYEE,id)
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
        audit.record("UPDATE", "EMPLOYEE", id);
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
    @Transactional
    public UUID upload(@PathVariable UUID id, @RequestParam MultipartFile file) throws IOException {
        if (db.queryForList("SELECT id FROM employees WHERE id=? FOR UPDATE", UUID.class, id).isEmpty())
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
        if (db.queryForList("SELECT id FROM employees WHERE id=?",UUID.class,id).isEmpty())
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
