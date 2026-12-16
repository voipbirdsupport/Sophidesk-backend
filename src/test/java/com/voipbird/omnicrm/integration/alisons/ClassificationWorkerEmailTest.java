package com.voipbird.omnicrm.integration.alisons;

import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult;
import com.voipbird.omnicrm.integration.alisons.AliSonsClient.EmailResult;
import com.voipbird.omnicrm.repository.ClassificationJobRepository.Claim;
import com.voipbird.omnicrm.service.impl.ClassificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;

class ClassificationWorkerEmailTest {
    private final AliSonsClient client = mock(AliSonsClient.class);
    private final ClassificationService service = mock(ClassificationService.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<AliSonsClient> provider = mock(ObjectProvider.class);
    private final ClassificationWorker worker = new ClassificationWorker(provider, service);

    private Claim emailClaim() {
        return new Claim(UUID.randomUUID(), UUID.randomUUID(), 1, null, "sender@example.com", UUID.randomUUID());
    }

    private void configured(boolean email) {
        when(provider.getIfAvailable()).thenReturn(client);
        when(client.available()).thenReturn(true);
        when(client.emailLookupAvailable()).thenReturn(email);
    }

    @Test
    void waitsWithoutConsumingJobWhenProviderMissing() {
        when(provider.getIfAvailable()).thenReturn(client);
        worker.poll();
        verifyNoInteractions(service);
    }

    @Test
    void filtersEmailJobsUntilEmailLookupAvailable() {
        configured(false);
        when(service.claim(false)).thenReturn(Optional.empty());
        worker.poll();
        verify(service).claim(false);
        verify(client, never()).lookupEmail(anyString());
    }

    @Test
    void resolvesEmailToPhoneThenClassification() {
        configured(true);
        var c = emailClaim();
        when(service.claim(true)).thenReturn(Optional.of(c));
        when(client.lookupEmail(c.email())).thenReturn(new EmailResult("0501234567", null));
        var result = new ClassificationResult(CustomerType.CUSTOMER, "1", "Customer", "720");
        when(client.lookup("+971501234567")).thenReturn(result);
        worker.poll();
        verify(service).complete(c, result, "+971501234567");
    }

    @Test
    void explicitNotRegisteredDoesNotRequirePhone() {
        configured(true);
        var c = emailClaim();
        when(service.claim(true)).thenReturn(Optional.of(c));
        var result = new ClassificationResult(CustomerType.NOT_REGISTERED, null, null);
        when(client.lookupEmail(c.email())).thenReturn(new EmailResult(null, result));
        worker.poll();
        verify(service).complete(c, result, null);
        verify(client, never()).lookup(anyString());
    }

    @Test
    void providerFailureRetriesClassificationNotMailImport() {
        configured(true);
        var c = emailClaim();
        when(service.claim(true)).thenReturn(Optional.of(c));
        when(client.lookupEmail(c.email())).thenThrow(new IllegalStateException());
        worker.poll();
        verify(service).fail(c);
        verify(service, never()).complete(any(), any(), any());
    }
}
