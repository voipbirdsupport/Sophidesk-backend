package com.voipbird.omnicrm.security;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import java.util.UUID;

public final class TicketVisibility {
    public static final String SQL = "t.assigned_user_id=:actor";

    private TicketVisibility() {
    }

    public static Predicate predicate(Path<?> ticket, CriteriaQuery<?> query, CriteriaBuilder cb, UUID actor) {
        return cb.equal(ticket.get("assignedUser").get("id"), actor);
    }
}
