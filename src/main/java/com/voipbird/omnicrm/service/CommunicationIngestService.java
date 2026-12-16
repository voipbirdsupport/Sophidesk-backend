package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.model.IncomingCommunication;

public interface CommunicationIngestService {
    IngestResult ingest(IncomingCommunication event);

    IngestResult ingestResolved(IncomingCommunication event, com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult result);
}
