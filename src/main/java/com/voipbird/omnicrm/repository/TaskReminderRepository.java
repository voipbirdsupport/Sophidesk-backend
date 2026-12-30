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
        var p = new MapSqlParameterSource().addValue("actor",actor).addValue("now",OffsetDateTime.ofInstant(now,ZoneOffset.UTC))
                .addValue("size",size).addValue("offset",(long)page*size);
        String where = " FROM ("+visibleReminders(admin)+") r WHERE true"
            +com.voipbird.omnicrm.util.OperationalDates.named("r.reminder_at",p);
        if (dueOnly) where += " AND r.reminder_at<=:now";
        long total=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) "+where,p,Long.class));
        var rows=jdbc.query("SELECT r.*,coalesce(r.due_at<:now,false) overdue "+where
            +" ORDER BY r.reminder_at,r.id LIMIT :size OFFSET :offset",p,(rs,n)->{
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
        var zone=com.voipbird.omnicrm.util.OperationalDateRange.UAE;
        var parameters=new MapSqlParameterSource().addValue("actor",actor)
            .addValue("start",month.atDay(1).atStartOfDay(zone).toOffsetDateTime())
            .addValue("end",month.plusMonths(1).atDay(1).atStartOfDay(zone).toOffsetDateTime());
        String where=visibleReminders(admin);
        return jdbc.query("""
            SELECT CAST(r.reminder_at AT TIME ZONE 'Asia/Dubai' AS date) AS reminder_day,
                count(*) AS reminder_count
            FROM (
            """+where+"""
            ) r WHERE r.reminder_at>=:start AND r.reminder_at<:end
            GROUP BY reminder_day ORDER BY reminder_day
            """,parameters,(row,index)->new DayCount(row.getObject("reminder_day",LocalDate.class),row.getLong("reminder_count")));
    }

    private static String visibleReminders(boolean admin) {
        String where="""
            SELECT k.id,k.ticket_id,t.department_id,k.assigned_user_id,k.title,t.priority::text,k.due_at,
              coalesce(k.remind_at,k.due_at) reminder_at,k.version,d.name department_name,
              assignee.display_name assigned_user_name
            FROM ticket_tasks k JOIN tickets t ON t.id=k.ticket_id JOIN departments d ON d.id=t.department_id
            LEFT JOIN app_users assignee ON assignee.id=k.assigned_user_id
            WHERE t.deleted_at IS NULL AND d.active AND t.status IN ('OPEN','IN_PROGRESS') AND k.status IN ('OPEN','IN_PROGRESS')
              AND k.reminder_acknowledged_at IS NULL AND coalesce(k.remind_at,k.due_at) IS NOT NULL
            """;
        if (!admin) where += " AND k.assigned_user_id=:actor AND "
            +com.voipbird.omnicrm.security.TicketVisibility.SQL+"\n";
        return where+"""
            UNION ALL
            SELECT r.id,NULL,NULL,r.user_id,r.title,'NORMAL',NULL,r.remind_at,0,NULL,u.display_name
            FROM personal_reminders r JOIN app_users u ON u.id=r.user_id
            WHERE r.user_id=:actor AND r.acknowledged_at IS NULL
            """;
    }
}
