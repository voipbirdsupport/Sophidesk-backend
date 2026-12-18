package com.voipbird.omnicrm.dto;
import java.util.List;
public final class WhatsAppBotDtos {
    private WhatsAppBotDtos(){}
    public record Question(String label,String prompt,String type){}
    public record Settings(boolean enabled,String welcome,String returning,String unnamed,String completion,int idleMinutes,List<Question> questions){}
    public record View(Settings settings,long version){}
    public record Update(Settings settings,long version){}
}
