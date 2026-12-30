package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.TaskReminderRepository;
import com.voipbird.omnicrm.repository.TaskReminderRepository.DayCount;
import com.voipbird.omnicrm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class ReminderCalendarController {
    private final TaskReminderRepository reminders;

    @GetMapping("/api/v1/task-reminders/calendar")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('TASKS:READ'))")
    public List<DayCount> calendar(@RequestParam String month) {
        if (!month.matches("[0-9]{4}-[0-9]{2}")) throw ApiException.bad("Use YYYY-MM for the calendar month.");
        final YearMonth selected;
        try {
            selected = YearMonth.parse(month);
        } catch (DateTimeParseException exception) {
            throw ApiException.bad("Invalid calendar month.");
        }
        if (selected.getYear() < 1900 || selected.getYear() > 9998) throw ApiException.bad("Invalid calendar year.");
        var user = CurrentUser.require();
        return reminders.calendar(user.id(), CurrentUser.canOverseeTickets(user), user.departmentIds(), selected);
    }
}
