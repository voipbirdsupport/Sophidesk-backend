package com.voipbird.omnicrm.service.impl;
import com.voipbird.omnicrm.dto.InboxDtos.*;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.meta.WhatsAppMediaTypes;
import com.voipbird.omnicrm.repository.*;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.InboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.*;
@Service @RequiredArgsConstructor
public class WhatsAppMediaService {
    private static final String READ="hasRole('SUPER_ADMIN') or (hasAuthority('INBOX:READ') and hasAuthority('TICKETS:READ'))";
    private static final String SEND="hasRole('SUPER_ADMIN') or (hasAuthority('INBOX:CREATE') and hasAuthority('INBOX:READ') and hasAuthority('TICKETS:READ'))";
    private final WhatsAppMediaRepository media;
    private final TicketRepository tickets;
    private final TicketAccess access;
    private final InboxService inbox;
    private final OutboundMessageRepository outbound;
    @Transactional(readOnly=true) @PreAuthorize(READ)
    public List<WhatsAppMediaRepository.Info> list(UUID id){authorize(id);return media.list(id);}
    @Transactional(readOnly=true) @PreAuthorize(READ)
    public WhatsAppMediaRepository.Data get(UUID ticket,UUID id){
        authorize(ticket);var d=media.get(id,ticket);
        if(d==null)throw ApiException.notFound("Attachment");
        if(!"AVAILABLE".equals(d.status())||d.content()==null)throw ApiException.conflict("Attachment is not available");
        return d;
    }
    @Transactional @PreAuthorize(SEND)
    public OutboundView send(UUID ticket,UUID request,UUID event,String caption,MultipartFile file){
        var locked=tickets.lockById(ticket).orElseThrow(()->ApiException.notFound("Ticket"));access.ticket(locked);
        if(file==null||file.isEmpty()||file.getSize()>WhatsAppMediaTypes.LIMIT)throw ApiException.bad("Choose a file up to 16 MB");
        if(caption!=null&&caption.length()>1024)throw ApiException.bad("Caption exceeds 1024 characters");
        String name=WhatsAppMediaTypes.filename(file.getOriginalFilename());byte[] bytes;try{bytes=file.getBytes();}catch(IOException e){throw ApiException.bad("Cannot read uploaded file");}
        String mime=WhatsAppMediaTypes.mime(name,bytes),hash=WhatsAppMediaTypes.hash(bytes);
        String kind=mime.startsWith("image/")?"image":"document";
        var route=inbox.targets(ticket).stream().filter(x->x.inboundEventId().equals(event)&&x.provider()==IntegrationProvider.WHATSAPP_CLOUD&&x.replyWindowOpen()&&!x.recipient().startsWith("group:")).findFirst().orElseThrow(()->ApiException.bad("No eligible WhatsApp reply route"));
        String body="[Attachment: "+name+"]"+(caption==null||caption.isBlank()?"":"\n"+caption);
        boolean exists=outbound.find(request).isPresent();
        var result=inbox.reply(ticket,new Reply(request,event,body));
        if(exists){
            var previous=media.outbound(request);
            if(previous==null||!Objects.equals(previous.hash(),hash)||!previous.filename().equals(name)||!Objects.equals(previous.caption(),caption))throw ApiException.conflict("Request ID already used");
            return result;
        }
        media.addOutbound(request,route.integrationId(),ticket,route.sender(),name,mime,kind,caption,bytes,hash);
        return result;
    }
    private void authorize(UUID id){access.ticket(tickets.findById(id).orElseThrow(()->ApiException.notFound("Ticket")));}
}
