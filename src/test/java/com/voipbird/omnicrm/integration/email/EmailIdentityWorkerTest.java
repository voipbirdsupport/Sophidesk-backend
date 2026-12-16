package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.EmailResult;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.EmailIdentityRepository.Claim;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;

class EmailIdentityWorkerTest {
    private final AliSonsClient provider = mock(AliSonsClient.class);
    private final EmailIdentityService service = mock(EmailIdentityService.class);
    private final Claim claim = new Claim(new IncomingCommunication("INTEGRATION:" + UUID.randomUUID(), "graph:test", UUID.randomUUID(), Channel.EMAIL, "Test", null, "sender@example.com", "sender@example.com", "EMAIL_INBOUND", "sender@example.com", "mailbox@example.com", "Test message", null, null, null, Instant.EPOCH), UUID.randomUUID(), 1);
    private final EmailIdentityWorker worker = new EmailIdentityWorker(provider, service);

    private void staged() {
        when(service.claim()).thenReturn(Optional.of(claim));
    }

    @Test
    void importsWhenProviderMissing() {
        staged();
        worker.poll();
        verify(service).completeWithoutIdentity(claim);
        verify(provider, never()).lookupEmail(anyString());
        verify(service, never()).retry(any());
    }

    @Test
    void importsWhenProviderFails() {
        staged();
        when(provider.emailLookupAvailable()).thenReturn(true);
        when(provider.lookupEmail(anyString())).thenThrow(new IllegalStateException());
        worker.poll();
        verify(service).completeWithoutIdentity(claim);
        verify(service, never()).retry(any());
    }

    @Test
    void retainsResolvedRouting() {
        staged();
        var result = new EmailResult("+971501234567", new ClassificationResult(CustomerType.CUSTOMER, "id", "Customer"));
        when(provider.emailLookupAvailable()).thenReturn(true);
        when(provider.lookupEmail(anyString())).thenReturn(result);
        worker.poll();
        verify(service).complete(claim, result);
        verify(service, never()).completeWithoutIdentity(any());
    }

    @Test
    void malformedResolvedImportFallsBack() {
        staged();
        var result = new EmailResult(null, new ClassificationResult(CustomerType.PENDING, null, null));
        when(provider.emailLookupAvailable()).thenReturn(true);
        when(provider.lookupEmail(anyString())).thenReturn(result);
        doThrow(new IllegalArgumentException()).when(service).complete(claim, result);
        worker.poll();
        verify(service).completeWithoutIdentity(claim);
        verify(service, never()).retry(any());
    }

    @Test
    void failedImportRetriesWithoutDiscardingMessage() {
        staged();
        doThrow(new IllegalStateException()).when(service).completeWithoutIdentity(claim);
        worker.poll();
        verify(service).retry(claim);
    }
}
