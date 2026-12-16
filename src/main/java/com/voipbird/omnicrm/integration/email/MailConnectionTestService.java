package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Folder;
import jakarta.mail.MessagingException;
import jakarta.mail.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class MailConnectionTestService {
    private final ProviderConfigService configs;
    private final MailSessionFactory mail;
    private final GraphMailClient graph;
    private final AuditService audit;

    public Result test(UUID id) {
        var config = configs.emailForTest(id);
        var result = MailAccountPolicy.graph(config.settings()) ? new Result(null, null, checkGraph(config)) : new Result(check(config, false), check(config, true), null);
        audit.record("TEST_MAIL_CONNECTION", "INTEGRATION", id);
        return result;
    }

    private Check checkGraph(ProviderConfigService.Config c) {
        try {
            graph.test(c);
            return new Check(true, "GRAPH_MAILBOX_READ_OK");
        } catch (ProviderHttpClient.ProviderFailure e) {
            return new Check(false, e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return new Check(false, "GRAPH_NOT_AUTHORIZED_OR_CONFIGURATION_INVALID");
        } catch (RuntimeException e) {
            return new Check(false, "GRAPH_TEST_FAILED");
        }
    }

    private Check check(ProviderConfigService.Config c, boolean smtp) {
        jakarta.mail.Service connection = null;
        Folder folder = null;
        try {
            var settings = mail.connection(c, smtp);
            connection = smtp ? settings.session().getTransport(settings.protocol()) : settings.session().getStore(settings.protocol());
            connection.connect(settings.host(), settings.port(), settings.username(), settings.password());
            if (!smtp) {
                folder = ((Store) connection).getFolder(c.settings().getOrDefault("folder", "INBOX"));
                folder.open(Folder.READ_ONLY);
            }
            return new Check(true, "AUTHENTICATED");
        } catch (AuthenticationFailedException e) {
            return new Check(false, "AUTHENTICATION_FAILED");
        } catch (ProviderHttpClient.ProviderFailure e) {
            return new Check(false, e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            return new Check(false, "CONFIGURATION_INVALID_OR_HOST_NOT_ALLOWED");
        } catch (MessagingException e) {
            return new Check(false, "MAIL_CONNECTION_FAILED");
        } catch (RuntimeException e) {
            return new Check(false, "MAIL_TEST_FAILED");
        } finally {
            if (folder != null && folder.isOpen()) try {
                folder.close(false);
            } catch (MessagingException ignored) {
            }
            if (connection != null) try {
                connection.close();
            } catch (MessagingException ignored) {
            }
        }
    }

    public record Check(boolean ok, String code) {
    }

    public record Result(Check imap, Check smtp, Check graph) {
    }
}
