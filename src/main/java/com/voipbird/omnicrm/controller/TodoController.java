package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/todos")
@RequiredArgsConstructor
@org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TODOS:READ')")
public class TodoController {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String VISIBLE = """
        (? OR t.creator_id=? OR EXISTS (SELECT 1 FROM workspace_todo_assignees a WHERE a.todo_id=t.id AND a.user_id=?))
        """;
    private final JdbcTemplate db;

    public record UserOption(UUID id, String name) {}
    public record Create(@NotBlank @Size(max = 250) String title, @Size(max = 4000) String notes,
                         LocalDate dueOn, @NotNull @Size(max = 50) List<@NotNull UUID> assigneeIds) {}
    public record Assignees(@NotNull @Size(max = 50) List<@NotNull UUID> assigneeIds) {}
    public record Completion(@NotNull Boolean completed) {}
    public record Notification(UUID id, String subject, boolean completed, OffsetDateTime createdAt, OffsetDateTime readAt) {}
    public record Notifications(List<Notification> items, long unreadCount) {}

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<UserOption> users() {
        CurrentUser.require();
        return db.query("""
            SELECT id,display_name FROM app_users WHERE active AND deleted_at IS NULL
            ORDER BY lower(display_name),id
            """, (row, index) -> new UserOption(row.getObject("id", UUID.class), row.getString("display_name")));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<JsonNode> list(@RequestParam(defaultValue = "false") boolean completed,
                                       @RequestParam(defaultValue = "0") @Min(0) int page,
                                       @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        var principal = CurrentUser.require();
        var actor = principal.id();
        var admin = CurrentUser.isSuperAdmin(principal);
        String where = " FROM workspace_todos t WHERE " + VISIBLE + " AND (t.completed_at IS NOT NULL)=?";
        long total = db.queryForObject("SELECT count(*)" + where, Long.class, admin, actor, actor, completed);
        var items = db.query("""
            SELECT jsonb_build_object('id',t.id,'creatorId',t.creator_id,'creatorName',(SELECT u.display_name FROM app_users u WHERE u.id=t.creator_id),'title',t.title,'notes',t.notes,
              'dueOn',t.due_on,'completed',t.completed_at IS NOT NULL,'assignees',
              coalesce((SELECT jsonb_agg(jsonb_build_object('id',u.id,'name',u.display_name)
                ORDER BY lower(u.display_name),u.id) FROM workspace_todo_assignees a JOIN app_users u ON u.id=a.user_id
                WHERE a.todo_id=t.id),'[]'::jsonb))::text
            """ + where + " ORDER BY t.due_on NULLS LAST,t.created_at DESC,t.id LIMIT ? OFFSET ?",
            (row, index) -> JSON.readTree(row.getString(1)), admin, actor, actor, completed, size, (long) page * size);
        return new PageResponse<>(items, page, size, total, (int) Math.min(Integer.MAX_VALUE, (total + size - 1) / size));
    }

    @PostMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TODOS:READ') and hasAuthority('TODOS:CREATE'))")
    @Transactional
    public UUID create(@Valid @RequestBody Create input) {
        var actor = CurrentUser.require().id();
        var id = db.queryForObject("""
            INSERT INTO workspace_todos(creator_id,title,notes,due_on) VALUES (?,?,?,?) RETURNING id
            """, UUID.class, actor, input.title().strip(), input.notes(), input.dueOn());
        saveAssignees(id, actor, input.assigneeIds());
        return id;
    }

    @PutMapping("/{id}/assignees")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TODOS:READ') and hasAuthority('TODOS:UPDATE'))")
    @Transactional
    public void assign(@PathVariable UUID id, @Valid @RequestBody Assignees input) {
        var principal = CurrentUser.require();
        var actor = principal.id();
        if (db.queryForList("SELECT id FROM workspace_todos WHERE id=? AND (? OR creator_id=?) FOR UPDATE",
            UUID.class,id,CurrentUser.isSuperAdmin(principal),actor).isEmpty()) throw ApiException.notFound("To-do");
        saveAssignees(id, actor, input.assigneeIds());
    }

    @PutMapping("/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public void update(@PathVariable UUID id, @Valid @RequestBody Create input) {
        var actor = CurrentUser.require().id();
        if (db.update("UPDATE workspace_todos SET title=?,notes=?,due_on=? WHERE id=?",
            input.title().strip(),input.notes(),input.dueOn(),id)==0) throw ApiException.notFound("To-do");
        saveAssignees(id,actor,input.assigneeIds());
    }

    @DeleteMapping("/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(@PathVariable UUID id) {
        if (db.update("DELETE FROM workspace_todos WHERE id=?",id)==0) throw ApiException.notFound("To-do");
    }

    @PatchMapping("/{id}/completion")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TODOS:READ') and hasAuthority('TODOS:UPDATE'))")
    @Transactional
    public void complete(@PathVariable UUID id, @Valid @RequestBody Completion input) {
        var principal = CurrentUser.require();
        var actor = principal.id();
        var admin = CurrentUser.isSuperAdmin(principal);
        if (db.queryForList("SELECT t.id FROM workspace_todos t WHERE t.id=? AND " + VISIBLE + " FOR UPDATE",
            UUID.class, id, admin, actor, actor).isEmpty()) {
            throw ApiException.notFound("To-do");
        }
        int updated = db.update("""
            UPDATE workspace_todos t SET completed_at=CASE WHEN ? THEN coalesce(t.completed_at,now()) ELSE NULL END
            WHERE t.id=? AND
            """ + VISIBLE, input.completed(), id, admin, actor, actor);
        if (updated == 0) throw ApiException.notFound("To-do");
    }

    @GetMapping("/notifications")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ResponseEntity<Notifications> notifications() {
        var actor = CurrentUser.require().id();
        long unread = db.queryForObject("""
            SELECT count(*) FROM workspace_todo_assignees
            WHERE user_id=? AND notified_at IS NOT NULL AND read_at IS NULL
            """, Long.class, actor);
        var items = db.query("""
            SELECT a.todo_id,t.title,t.completed_at IS NOT NULL AS completed,a.notified_at,a.read_at
            FROM workspace_todo_assignees a JOIN workspace_todos t ON t.id=a.todo_id
            WHERE a.user_id=? AND a.notified_at IS NOT NULL
            ORDER BY a.notified_at DESC,a.todo_id LIMIT 25
            """, (row,index) -> new Notification(row.getObject("todo_id",UUID.class),row.getString("title"),
            row.getBoolean("completed"),row.getObject("notified_at",OffsetDateTime.class),
            row.getObject("read_at",OffsetDateTime.class)), actor);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Notifications(items,unread));
    }

    @PostMapping("/notifications/{id}/read")
    public void readNotification(@PathVariable UUID id) {
        db.update("""
            UPDATE workspace_todo_assignees SET read_at=now()
            WHERE user_id=? AND todo_id=? AND notified_at IS NOT NULL AND read_at IS NULL
            """, CurrentUser.require().id(),id);
    }

    @PostMapping("/notifications/read-all")
    public void readAllNotifications() {
        db.update("""
            UPDATE workspace_todo_assignees SET read_at=now()
            WHERE user_id=? AND notified_at IS NOT NULL AND read_at IS NULL
            """, CurrentUser.require().id());
    }

    private void saveAssignees(UUID id, UUID actor, List<UUID> userIds) {
        var desired = new LinkedHashSet<>(userIds);
        var current = new LinkedHashSet<>(db.queryForList("""
            SELECT user_id FROM workspace_todo_assignees WHERE todo_id=?
            """,UUID.class,id));
        for (var userId : desired) {
            if (current.remove(userId)) continue;
            int inserted = db.update("""
                INSERT INTO workspace_todo_assignees(todo_id,user_id,notified_at)
                SELECT ?,id,CASE WHEN id<>? THEN now() ELSE NULL END
                FROM app_users WHERE id=? AND active AND deleted_at IS NULL
                """, id, actor, userId);
            if (inserted == 0) throw ApiException.bad("Choose active users for this to-do.");
        }
        for (var userId : current) {
            db.update("DELETE FROM workspace_todo_assignees WHERE todo_id=? AND user_id=?",id,userId);
        }
    }
}
