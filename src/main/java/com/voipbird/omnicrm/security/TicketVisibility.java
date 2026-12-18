package com.voipbird.omnicrm.security;
import jakarta.persistence.criteria.*;
import java.util.UUID;
public final class TicketVisibility {
    private TicketVisibility(){}
    public static final String SQL="t.assigned_user_id=:actor";
    public static Predicate predicate(Path<?> ticket, CriteriaQuery<?> query, CriteriaBuilder cb, UUID actor){
        return cb.equal(ticket.get("assignedUser").get("id"),actor);
    }
}
