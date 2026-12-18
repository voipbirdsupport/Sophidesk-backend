package com.voipbird.omnicrm.service.impl;
import com.voipbird.omnicrm.dto.WhatsAppBotDtos.*;
import com.voipbird.omnicrm.enums.*;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.model.*;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.repository.WhatsAppBotRepository.Session;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class WhatsAppBotService {
    private final WhatsAppBotRepository bot;
    private final CustomerProfileRepository customers;
    private final IntegrationConfigRepository integrations;
    private final CommunicationIngestService ingest;
    private final com.voipbird.omnicrm.service.AuditService audit;
    private final TicketRepository tickets;
    private final com.voipbird.omnicrm.security.TicketAccess access;
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('INBOX:READ') and hasAuthority('TICKETS:READ'))") @Transactional(readOnly=true)
    public List<WhatsAppBotRepository.Answer> transcript(UUID ticket){access.ticket(tickets.findById(ticket).orElseThrow(()->ApiException.notFound("Ticket")));return bot.transcript(ticket);}
    @PreAuthorize("hasRole('SUPER_ADMIN')") @Transactional(readOnly=true)
    public View settings(UUID id){requireIntegration(id);return bot.get(id);}
    @PreAuthorize("hasRole('SUPER_ADMIN')") @Transactional
    public View save(UUID id,Update update){
        requireIntegration(id);
        if(update==null||update.settings()==null||update.version() < -1)throw ApiException.bad("Invalid configuration");
        var s=update.settings();validate(s);
        if(!bot.save(id,update))throw ApiException.conflict("Settings changed; reload before saving");
        audit.record("UPDATE","WHATSAPP_BOT",id);return bot.get(id);
    }
    private void requireIntegration(UUID id){if(integrations.findById(id).filter(i->i.getProvider()==IntegrationProvider.WHATSAPP_CLOUD).isEmpty())throw ApiException.notFound("WhatsApp integration");}
    static void validate(Settings s){
        message(s.welcome(),1000);message(s.returning(),2000);message(s.unnamed(),2000);message(s.completion(),2000);
        if(s.idleMinutes()<5||s.idleMinutes()>1440||s.questions()==null||s.questions().size()>15)throw ApiException.bad("Choose 5–1440 idle minutes and at most 15 questions");
        Set<String> labels=new HashSet<>();int names=0;
        for(var q:s.questions()){
            if(q==null)throw ApiException.bad("Invalid question");
            message(q.label(),120);message(q.prompt(),2000);
            if(!labels.add(q.label().strip().toLowerCase(Locale.ROOT))||q.type()==null||!Set.of("NAME","TEXT").contains(q.type()))throw ApiException.bad("Use unique labels and a valid field type");
            if("NAME".equals(q.type()))names++;
        }
        if(names>1||s.enabled()&&names!=1)throw ApiException.bad("An enabled bot needs exactly one Customer name field");
    }
    private static void message(String t,int max){if(t==null||t.isBlank()||t.length()>max)throw ApiException.bad("A required bot field is missing or too long");}
    /** The caller has already authenticated Meta and resolved the business phone. */
    @Transactional
    public boolean inbound(Config c,IncomingCommunication e,boolean text){
        if(e.phone()==null)return false;
        UUID id=c.id();String sender=e.fromAddress(),key=e.externalEventId();var settings=bot.get(id).settings();
        bot.lockDepartment(c.departmentId());
        if(bot.seen(id,key)||bot.alreadyIngested(id,key))return true;
        var session=bot.session(id,sender);
        if(session!=null&&(!session.account().equals(e.toAddress())||!session.department().equals(c.departmentId()))){
            if("COLLECTING".equals(session.state()))handoff(id,sender,session,false);
            bot.cancel(session.id());session=null;
        }
        if(!settings.enabled()){
            if(session!=null&&"COLLECTING".equals(session.state()))handoff(id,sender,session,false);
            return false;
        }
        Instant now=Instant.now(),at=e.occurredAt();
        if(at.isAfter(now.plusSeconds(300)))return false;
        boolean stale=at.isBefore(now.minus(Duration.ofHours(24)));
        if(session!=null&&at.isBefore(session.lastAt())){
            if(text&&"COLLECTING".equals(session.state())){bot.message(id,key,session,sender,e.messageBody(),at,null);return true;}
            if("COLLECTING".equals(session.state()))handoff(id,sender,session,false);
            ingest.ingestLocal(e);return true;
        }
        if(session!=null&&at.isAfter(session.lastAt().plus(Duration.ofMinutes(session.settings().idleMinutes())))){
            if("COLLECTING".equals(session.state()))handoff(id,sender,session,false);
            bot.cancel(session.id());session=null;
        }
        if(!text||stale){
            if(session!=null&&"COLLECTING".equals(session.state()))handoff(id,sender,session,false);
            ingest.ingestLocal(e);
            if(session!=null)bot.progress(id,sender,"HANDED_OFF",session.index(),session.name(),at);
            return true;
        }
        if(session==null){
            var profile=customers.get(customers.find(c.departmentId(),"PHONE",e.phone()));
            String name=profile==null?null:profile.name();
            boolean known=profile!=null&&name!=null&&!name.isBlank();
            boolean active=profile!=null&&bot.openTicket(c.departmentId(),profile.id());
            var s=new Session(UUID.randomUUID(),c.departmentId(),e.toAddress(),settings,known||active?"HANDED_OFF":"COLLECTING",0,name,at);
            bot.start(id,sender,s);bot.message(id,key,s,sender,e.messageBody(),at,null);
            if(known||active){
                ingest.ingestLocal(e);
                // One greeting at the beginning of each new idle-separated conversation.
                bot.queue(id,s,sender,known?settings.returning().replace("{{customerName}}",name):settings.unnamed(),at);
            }else{
                bot.queue(id,s,sender,settings.welcome()+"\n"+settings.questions().getFirst().prompt(),at);
            }
            return true;
        }
        if("HANDED_OFF".equals(session.state())){
            bot.message(id,key,session,sender,e.messageBody(),at,null);ingest.ingestLocal(e);
            bot.progress(id,sender,"HANDED_OFF",session.index(),session.name(),at);return true;
        }
        String answer=e.messageBody()==null?"":e.messageBody().strip();
        var q=session.settings().questions().get(session.index());
        if(answer.equalsIgnoreCase("agent")||answer.equalsIgnoreCase("human")){
            bot.message(id,key,session,sender,answer,at,null);
            handoff(id,sender,new Session(session.id(),session.department(),session.account(),session.settings(),session.state(),session.index(),session.name(),at),false);return true;
        }
        if(!bot.promptSent(session.id())){
            bot.message(id,key,session,sender,answer,at,null);bot.progress(id,sender,"COLLECTING",session.index(),session.name(),at);return true;
        }
        if(answer.isBlank()||answer.length()>("NAME".equals(q.type())?250:2000)){
            bot.message(id,key,session,sender,answer,at,"Invalid answer");
            bot.queue(id,session,sender,"Please enter a valid answer.\n"+q.prompt(),at);bot.progress(id,sender,"COLLECTING",session.index(),session.name(),at);return true;
        }
        String name="NAME".equals(q.type())?answer:session.name();
        bot.message(id,key,session,sender,answer,at,q.label());
        int next=session.index()+1;
        if(next>=session.settings().questions().size()){
            handoff(id,sender,new Session(session.id(),session.department(),session.account(),session.settings(),session.state(),next,name,at),true);
        }else{
            bot.progress(id,sender,"COLLECTING",next,name,at);bot.queue(id,session,sender,session.settings().questions().get(next).prompt(),at);
        }
        return true;
    }
    private void handoff(UUID id,String sender,Session s,boolean acknowledge){
        var history=bot.messages(s.id());if(history.isEmpty())return;
        StringBuilder summary=new StringBuilder("WhatsApp registration\n");
        for(var item:history)summary.append(item.label()==null?"Customer":item.label()).append(": ").append(item.body()).append("\n");
        String body=summary.length()>16000?summary.substring(0,15970)+"\n[Full transcript retained]":summary.toString();
        var last=history.getLast();String phone="+"+sender;
        var result=ingest.ingestLocal(new IncomingCommunication("INTEGRATION:"+id,last.key(),s.department(),Channel.WHATSAPP,"WhatsApp registration",phone,null,sender,"WHATSAPP_INBOUND",sender,s.account(),body,null,null,null,last.time()));
        bot.linkTranscript(s.id(),result.ticketId());
        if(s.name()!=null){UUID profile=customers.find(s.department(),"PHONE",phone);if(profile!=null)customers.enrich(profile,phone,s.name());}
        bot.cancel(s.id());bot.progress(id,sender,"HANDED_OFF",s.index(),s.name(),s.lastAt());
        if(acknowledge)bot.queue(id,s,sender,s.settings().completion(),s.lastAt());
    }
    @Transactional
    public void expire(WhatsAppBotRepository.Due d){
        bot.lockDepartment(d.department());var s=bot.session(d.integration(),d.sender());
        if(s!=null&&s.state().equals("COLLECTING")&&(!bot.get(d.integration()).settings().enabled()||!Instant.now().isBefore(s.lastAt().plus(Duration.ofMinutes(s.settings().idleMinutes())))))handoff(d.integration(),d.sender(),s,false);
    }
}
