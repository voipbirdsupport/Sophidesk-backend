import com.voipbird.omnicrm.integration.email.*;

import java.time.Instant;
import java.util.*;

public class GraphThreadPolicyCheck {
    static int checks;

    static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("failed check " + checks);
    }

    static void reject(Runnable f) {
        checks++;
        try {
            f.run();
            throw new AssertionError("expected rejection " + checks);
        } catch (IllegalArgumentException expected) {
        }
    }

    public static void main(String[] args) {
        String box = "support@example.com", agent = "waqas@example.com", customer = "customer@outside.test";
        check(GraphThreadPolicy.search("conversationId", "abc+/='d").getQuery().contains("conversationId eq 'abc+/=''d'"));
        check(GraphThreadPolicy.search("internetMessageId", "<abc@outside.test>").getHost().equals("graph.microsoft.com"));
        reject(() -> GraphThreadPolicy.search("subject", "abc"));
        reject(() -> GraphThreadPolicy.conversation(""));
        reject(() -> GraphThreadPolicy.conversation("abc\r\n"));
        check(GraphThreadPolicy.conversation("AAQk=").equals("AAQk="));
        check(GraphThreadPolicy.next("https://graph.microsoft.com/v1.0/me/messages?$skip=20").getHost().equals("graph.microsoft.com"));
        check(GraphThreadPolicy.next("https://graph.microsoft.com/v1.0/users('abc')/messages?$skip=20").getHost().equals("graph.microsoft.com"));
        reject(() -> GraphThreadPolicy.next("https://graph.microsoft.com.evil.test/v1.0/me/messages"));
        reject(() -> GraphThreadPolicy.next("https://evil.test@graph.microsoft.com/v1.0/me/messages"));
        reject(() -> GraphThreadPolicy.next("http://graph.microsoft.com/v1.0/me/messages"));
        reject(() -> GraphThreadPolicy.next("https://graph.microsoft.com/v1.0/me/sendMail"));
        check(GraphThreadPolicy.replyToCustomer(agent, customer, List.of(box, customer)));
        check(!GraphThreadPolicy.replyToCustomer(customer, customer, List.of(customer)));
        check(!GraphThreadPolicy.replyToCustomer(agent, customer, List.of(box)));
        check(!GraphThreadPolicy.replyToCustomer(null, customer, List.of(customer)));
        check(GraphThreadPolicy.trustedInternal(box, agent, agent, true, true));
        check(GraphThreadPolicy.trustedInternal(box, agent.toUpperCase(Locale.ROOT), agent, true, true));
        check(!GraphThreadPolicy.trustedInternal(box, agent, agent, false, true));
        check(!GraphThreadPolicy.trustedInternal(box, agent, agent, true, false));
        check(!GraphThreadPolicy.trustedInternal(box, agent, "different@example.com", true, true));
        check(!GraphThreadPolicy.trustedInternal(box, box, box, true, true));
        check(!GraphThreadPolicy.trustedInternal(box, "waqas@other.test", "waqas@other.test", true, true));
        check(!GraphThreadPolicy.trustedInternal(box, "waqas@fakeexample.com", "waqas@fakeexample.com", true, true));
        var a = Instant.parse("2026-01-01T00:00:00Z");
        check(GraphThreadPolicy.newer(a, null));
        check(!GraphThreadPolicy.newer(a, a));
        check(GraphThreadPolicy.newer(a.plusSeconds(1), a));
        check(GraphMailPolicy.messageUri("abc", false).getQuery().contains("uniqueBody"));
        check(GraphMailPolicy.messageUri("abc", false).getQuery().contains("internetMessageHeaders"));
        System.out.println("Graph thread policy: " + checks + " checks passed");
    }
}
