package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/todos")
@RequiredArgsConstructor
public class TodoController {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String VISIBLE = """
        (t.creator_id=? OR EXISTS (SELECT 1 FROM workspace_todo_assignees a WHERE a.todo_id=t.id AND a.user_id=?))
        """;
    private final JdbcTemplate db;

    public record UserOption(UUID id, String name) {}
    public record Create(@NotBlank @Size(max = 250) String title, @Size(max = 4000) String notes,
                         LocalDate dueOn, @NotNull @Size(max = 50) List<@NotNull UUID> assigneeIds) {}
    public record Assignees(@NotNull @Size(max = 50) List<@NotNull UUID> assigneeIds) {}
    public record Completion(@NotNull Boolean completed) {}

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
        var actor = CurrentUser.require().id();
        String where = " FROM workspace_todos t WHERE " + VISIBLE + " AND (t.completed_at IS NOT NULL)=?";
        long total = db.queryForObject("SELECT count(*)" + where, Long.class, actor, actor, completed);
        var items = db.query("""
            SELECT jsonb_build_object('id',t.id,'creatorId',t.creator_id,'title',t.title,'notes',t.notes,
              'dueOn',t.due_on,'completed',t.completed_at IS NOT NULL,'assignees',
              coalesce((SELECT jsonb_agg(jsonb_build_object('id',u.id,'name',u.display_name)
                ORDER BY lower(u.display_name),u.id) FROM workspace_todo_assignees a JOIN app_users u ON u.id=a.user_id
                WHERE a.todo_id=t.id),'[]'::jsonb))::text
            """ + where + " ORDER BY t.due_on NULLS LAST,t.created_at DESC,t.id LIMIT ? OFFSET ?",
            (row, index) -> JSON.readTree(row.getString(1)), actor, actor, completed, size, (long) page * size);
        return new PageResponse<>(items, page, size, total, (int) Math.min(Integer.MAX_VALUE, (total + size - 1) / size));
    }

    @PostMapping
    @Transactional
    public UUID create(@Valid @RequestBody Create input) {
        var actor = CurrentUser.require().id();
        var id = db.queryForObject("""
            INSERT INTO workspace_todos(creator_id,title,notes,due_on) VALUES (?,?,?,?) RETURNING id
            """, UUID.class, actor, input.title().strip(), input.notes(), input.dueOn());
        saveAssignees(id, input.assigneeIds());
        return id;
    }

    @PutMapping("/{id}/assignees")
    @Transactional
    public void assign(@PathVariable UUID id, @Valid @RequestBody Assignees input) {
        var actor = CurrentUser.require().id();
        if (db.queryForList("SELECT id FROM workspace_todos WHERE id=? AND creator_id=? FOR UPDATE", UUID.class, id, actor).isEmpty()) {
            throw ApiException.notFound("To-do");
        }
        saveAssignees(id, input.assigneeIds());
    }

    @PatchMapping("/{id}/completion")
    @Transactional
    public void complete(@PathVariable UUID id, @Valid @RequestBody Completion input) {
        var actor = CurrentUser.require().id();
        if (db.queryForList("SELECT t.id FROM workspace_todos t WHERE t.id=? AND " + VISIBLE + " FOR UPDATE",
            UUID.class, id, actor, actor).isEmpty()) {
            throw ApiException.notFound("To-do");
        }
        int updated = db.update("""
            UPDATE workspace_todos t SET completed_at=CASE WHEN ? THEN coalesce(t.completed_at,now()) ELSE NULL END
            WHERE t.id=? AND
            """ + VISIBLE, input.completed(), id, actor, actor);
        if (updated == 0) throw ApiException.notFound("To-do");
    }

    private void saveAssignees(UUID id, List<UUID> userIds) {
        db.update("DELETE FROM workspace_todo_assignees WHERE todo_id=?", id);
        for (var userId : new LinkedHashSet<>(userIds)) {
            int inserted = db.update("""
                INSERT INTO workspace_todo_assignees(todo_id,user_id)
                SELECT ?,id FROM app_users WHERE id=? AND active AND deleted_at IS NULL
                """, id, userId);
            if (inserted == 0) throw ApiException.bad("Choose active users for this to-do.");
        }
    }
}
