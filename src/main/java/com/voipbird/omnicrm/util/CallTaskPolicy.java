package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.enums.Channel;

public final class CallTaskPolicy {
    private CallTaskPolicy() {
    }

    public static String status(Channel channel, String type, String agentExtension, String ownerExtension, boolean mappedAgent) {
        if (channel != Channel.CALL) return "OPEN";
        if ("INBOUND_ANSWERED".equals(type) || "OUTBOUND_ANSWERED".equals(type)) return "COMPLETED";
        if ("OUTBOUND_UNANSWERED".equals(type) && mappedAgent && agentExtension != null && !agentExtension.isBlank() && agentExtension.equals(ownerExtension))
            return "COMPLETED";
        return "OPEN";
    }
}
