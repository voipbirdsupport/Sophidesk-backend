package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import java.util.regex.Pattern;

@RestController
@RequiredArgsConstructor
public class ResolutionHints {
    private final TicketService tickets;
    private final JdbcTemplate db;
    private final AiKeys keys;
    private final ProviderHttpClient http;

    // Only these public technical terms can leave the server. Never send arbitrary customer or note text.
    private static final Set<String> TERMS=Set.of(("wifi internet network router modem wireless ethernet cable wan lan "+
        "dhcp dns gateway firewall vpn switch access-point bandwidth signal connection slow offline intermittent "+
        "email outlook mailbox smtp imap spam delivery sync attachment exchange microsoft365 gmail "+
        "voip sip 3cx pbx trunk extension call phone audio microphone headset ringing registration forwarding "+
        "whatsapp webhook api token authentication login password account permissions expired blocked "+
        "printer driver windows laptop desktop server software update browser cache certificate ssl backup "+
        "invoice payment billing subscription renewal license activation installation camera cctv recording "+
        "sim mobile data roaming app error timeout failed disconnected").split(" "));
    private static final Map<String,String> ACTIONS=Map.ofEntries(
        Map.entry("restart","restart|restarted|reboot|rebooted|power cycled"),
        Map.entry("reset","reset|resetting"),Map.entry("reconnect","reconnect|reconnected|reconnects"),
        Map.entry("update","updated|upgraded|patched"),Map.entry("replace","replaced|swapped"),
        Map.entry("configure","configured|reconfigured|corrected|changed|adjusted"),
        Map.entry("renew","renewed|refreshed|regenerated"),Map.entry("clear","cleared|flushed"),
        Map.entry("unblock","unblocked|unlocked|enabled"),Map.entry("install","installed|reinstalled"),
        Map.entry("verify","checked|verified|tested"),Map.entry("register","registered|reregistered"),
        Map.entry("restore","restored|recovered"),Map.entry("assign","assigned|granted"),
        Map.entry("repair","repaired|fixed|resolved"));
    private static final Map<String,Pattern> VERBS=new TreeMap<>();
    static {
        ACTIONS.forEach((action,words)->VERBS.put(action,Pattern.compile("\\b("+words+")\\b")));
    }
    private static final Set<String> GENERIC=Set.of("failed","error","connection","offline","slow","timeout","disconnected","blocked","expired","app","intermittent");
    record Example(String issue,String note){}
    record Match(int score,String issue,String fix){}
    public record Hint(String source,String text){}
    record Model(AssistantSettings.Provider provider,String name){}

    static Set<String> terms(String input){
        String s=input.toLowerCase(Locale.ROOT).replace("wi-fi","wifi").replace("wi fi","wifi")
            .replace("wireless","wifi").replace("e-mail","email").replace("access point","access-point")
            .replace("calls","call").replace("emails","email").replace("log in","login")
            .replace("sign in","login").replace("not working","failed").replaceAll("\\bdown\\b","offline");
        var found=new TreeSet<String>();
        for(String word:s.split("[^a-z0-9-]+"))if(TERMS.contains(word))found.add(word);
        return found;
    }
    static List<Match> matches(String current,List<Example> examples){
        var needed=terms(current);
        var matches=new ArrayList<Match>();
        for(var example:examples){
            var issue=terms(example.issue());
            var shared=new HashSet<>(issue);
            shared.retainAll(needed);
            if(GENERIC.containsAll(shared))continue;
            var fixes=new LinkedHashSet<String>();
            for(String step:example.note().toLowerCase(Locale.ROOT).split("[.;!?,\\n]|\\bthen\\b")){
                if(step.matches(".*\\b(not|never|failed|avoid|unsuccessful|didn't|didn’t|without)\\b.*"))continue;
                var objects=terms(step);
                objects.removeAll(GENERIC);
                if(objects.isEmpty())continue;
                for(var verb:VERBS.entrySet())if(verb.getValue().matcher(step).find())
                    fixes.add(verb.getKey()+" "+String.join(" ",objects));
                if(fixes.size()>=4)break;
            }
            if(!fixes.isEmpty())matches.add(new Match(100*shared.size()/(needed.size()+issue.size()),
                String.join(" ",issue),String.join(", ",fixes)));
        }
        return matches.stream().sorted(Comparator.comparingInt(Match::score).reversed()).limit(5).toList();
    }

    @PostMapping("/api/v1/tickets/{id}/resolution-hint")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public Hint hint(@PathVariable UUID id){
        var ticket=tickets.get(id);
        UUID department=ticket.departmentId();
        var messages=db.queryForList("""
            SELECT left(message_body,1500) FROM communication_events
            WHERE ticket_id=? AND deleted_at IS NULL AND event_type IN
            ('WHATSAPP_INBOUND','WHATSAPP_GROUP_INBOUND','EMAIL_INBOUND','INBOUND_ANSWERED','INBOUND_MISSED')
            ORDER BY occurred_at DESC LIMIT 5
            """,String.class,id);
        String current=ticket.subject()+" "+String.join(" ",messages);
        if(GENERIC.containsAll(terms(current)))return new Hint("NONE","Add the affected product or service to the ticket subject to find related fixes.");
        var examples=db.query("""
            SELECT t.subject || ' ' || coalesce((
                SELECT string_agg(left(msg.message_body,1000),' ') FROM (
                    SELECT message_body FROM communication_events WHERE ticket_id=t.id AND deleted_at IS NULL
                    AND event_type IN ('WHATSAPP_INBOUND','WHATSAPP_GROUP_INBOUND','EMAIL_INBOUND','INBOUND_ANSWERED','INBOUND_MISSED')
                    AND occurred_at<=n.occurred_at ORDER BY occurred_at DESC LIMIT 3
                ) msg),''), n.message_body
            FROM tickets t JOIN LATERAL (
                SELECT message_body,occurred_at FROM communication_events
                WHERE ticket_id=t.id AND deleted_at IS NULL AND event_type='RESOLUTION_NOTE'
                  AND agent_user_id IS NOT NULL AND length(trim(message_body))>0
                ORDER BY occurred_at DESC,id DESC LIMIT 1
            ) n ON true
            WHERE t.department_id=? AND t.id<>? AND t.deleted_at IS NULL AND t.status IN ('RESOLVED','CLOSED')
            ORDER BY n.occurred_at DESC LIMIT 250
            """,(r,i)->new Example(r.getString(1),r.getString(2)),department,id);
        var matches=matches(current,examples);
        if(matches.isEmpty())return new Hint("NONE","No similar fix found in recent department resolutions.");
        var models=db.query("""
            SELECT DISTINCT p.provider,p.model FROM ai_prompts p
            JOIN integration_configs c ON c.id=p.integration_id
            JOIN integration_public_settings s ON s.integration_id=c.id AND s.key_name='phoneNumberId' AND s.setting_value=p.account
            WHERE p.enabled AND c.active AND c.provider='WHATSAPP_CLOUD' AND c.department_id=?
            """,(r,i)->new Model(AssistantSettings.Provider.valueOf(r.getString(1)),r.getString(2)),department);
        var result=suggest(terms(current),matches,models.size()==1?models.getFirst():null);
        var refreshed=tickets.get(id);
        if(!department.equals(refreshed.departmentId())||ticket.version()!=refreshed.version())
            throw ApiException.conflict("Ticket changed. Refresh and check again.");
        return result;
    }

    Hint suggest(Set<String> current,List<Match> matches,Model model){
        if(model!=null){
            var messages=List.of(Map.of("role","system","content","""
                Help a support engineer. Compare current symptoms with prior issue and fix keywords.
                Give one concise diagnostic hint in plain English based only on a relevant past fix.
                Include a verification step. Never claim success, invent details, give commands,
                request credentials, or recommend disruptive changes. If uncertain reply NONE.
                """),Map.of("role","user","content","Current keywords "+current+" Previous cases "+matches));
            try{
                var result=http.request("POST",model.provider().url,Map.of("Authorization","Bearer "+keys.token(model.provider())),
                    Map.of("model",model.name(),"messages",messages)).path("choices").path(0);
                String text=result.path("message").path("content").asText("").strip();
                if("stop".equals(result.path("finish_reason").asText(""))&&!text.isBlank()&&text.length()<=900){
                    if(text.equalsIgnoreCase("NONE"))return new Hint("NONE","No reliable match found.");
                    return new Hint("AI",text);
                }
            }catch(ProviderHttpClient.ProviderFailure|ApiException unavailable){
                // Keep the local match available without disclosing provider errors or credentials.
            }
        }
        var best=matches.getFirst();
        return new Hint("LOCAL","Related issue keywords · "+best.issue()+"\nRecorded fix keywords · "+best.fix());
    }
}
