package com.voipbird.omnicrm.repository;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Reminder;
import com.voipbird.omnicrm.enums.Priority;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;

@Repository @RequiredArgsConstructor
public class TaskReminderRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public PageResponse<Reminder> list(UUID actor, boolean admin, Set<UUID> departments, boolean dueOnly,
                                       Instant now, int page, int size) {
        if (!admin && departments.isEmpty()) return new PageResponse<>(List.of(),page,size,0,0);
        var p = new MapSqlParameterSource().addValue("now",OffsetDateTime.ofInstant(now,ZoneOffset.UTC))
                .addValue("size",size).addValue("offset",(long)page*size);
        String where = visibleReminders(actor,admin,departments,p);
        where += com.voipbird.omnicrm.util.OperationalDates.named("coalesce(k.remind_at,k.due_at)",p);
        if (dueOnly) where += " AND coalesce(k.remind_at,k.due_at)<=:now";
        long total=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) "+where,p,Long.class));
        var rows=jdbc.query("""
            SELECT k.id,k.ticket_id,t.department_id,k.assigned_user_id,k.title,t.priority,k.due_at,
              coalesce(k.remind_at,k.due_at) reminder_at,coalesce(k.due_at<:now,false) overdue,k.version,
              d.name department_name,assignee.display_name assigned_user_name
            """+where+" ORDER BY coalesce(k.remind_at,k.due_at),k.id LIMIT :size OFFSET :offset",p,(rs,n)->{
            var due=rs.getObject("due_at",OffsetDateTime.class);
            return new Reminder(rs.getObject("id",UUID.class),rs.getObject("ticket_id",UUID.class),
                rs.getObject("department_id",UUID.class),rs.getObject("assigned_user_id",UUID.class),rs.getString("title"),
                Priority.valueOf(rs.getString("priority")),due==null?null:due.toInstant(),
                rs.getObject("reminder_at",OffsetDateTime.class).toInstant(),rs.getBoolean("overdue"),rs.getLong("version"),rs.getString("department_name"),rs.getString("assigned_user_name"));
        });
        return new PageResponse<>(rows,page,size,total,(int)Math.min(Integer.MAX_VALUE,(total+size-1)/size));
    }

    public record DayCount(LocalDate date,long count) {}

    public List<DayCount> calendar(UUID actor,boolean admin,Set<UUID> departments,YearMonth month) {
        if(!admin&&departments.isEmpty())return List.of();
        var zone=com.voipbird.omnicrm.util.OperationalDateRange.UAE;
        var parameters=new MapSqlParameterSource()
            .addValue("start",month.atDay(1).atStartOfDay(zone).toOffsetDateTime())
            .addValue("end",month.plusMonths(1).atDay(1).atStartOfDay(zone).toOffsetDateTime());
        String where=visibleReminders(actor,admin,departments,parameters);
        return jdbc.query("""
            SELECT CAST(coalesce(k.remind_at,k.due_at) AT TIME ZONE 'Asia/Dubai' AS date) AS reminder_day,
                count(*) AS reminder_count
            """+where+"""
              AND coalesce(k.remind_at,k.due_at)>=:start AND coalesce(k.remind_at,k.due_at)<:end
            GROUP BY reminder_day ORDER BY reminder_day
            """,parameters,(row,index)->new DayCount(row.getObject("reminder_day",LocalDate.class),row.getLong("reminder_count")));
    }

    private static String visibleReminders(UUID actor,boolean admin,Set<UUID> departments,MapSqlParameterSource parameters) {
        String where="""
            FROM ticket_tasks k JOIN tickets t ON t.id=k.ticket_id JOIN departments d ON d.id=t.department_id
            LEFT JOIN app_users assignee ON assignee.id=k.assigned_user_id
            WHERE t.deleted_at IS NULL AND d.active AND t.status IN ('OPEN','IN_PROGRESS') AND k.status IN ('OPEN','IN_PROGRESS')
              AND k.reminder_acknowledged_at IS NULL AND coalesce(k.remind_at,k.due_at) IS NOT NULL
            """;
        if(admin)return where;
        parameters.addValue("departments",departments).addValue("actor",actor);
        return where+" AND t.department_id IN (:departments) AND k.assigned_user_id=:actor AND "
            +com.voipbird.omnicrm.security.TicketVisibility.SQL;
    }
}
