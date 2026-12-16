package com.voipbird.omnicrm.enums;

public enum IntegrationProvider {
    THREE_CX(Channel.CALL), WHATSAPP_CLOUD(Channel.WHATSAPP), EMAIL_SMTP_IMAP(Channel.EMAIL),
    FACEBOOK_MESSENGER(Channel.SOCIALMEDIA), INSTAGRAM(Channel.SOCIALMEDIA), GENERIC_SOCIAL(Channel.SOCIALMEDIA), ALI_SONS(null);
    private final Channel channel;

    IntegrationProvider(Channel channel) {
        this.channel = channel;
    }

    public Channel channel() {
        return channel;
    }
}
