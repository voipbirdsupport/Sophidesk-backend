package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
public interface CommunicationIngestService {IngestResult ingest(IncomingCommunication event);
    IngestResult ingestLocal(IncomingCommunication event);
    IngestResult ingestResolved(IncomingCommunication event,com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult result);}
