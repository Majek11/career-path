import java.io.*;
import java.net.http.HttpTimeoutException;
import java.util.*;

public class ProbeTest {
    static final Map<String,String> ENV = Map.of("MONID_LIVE","metadata","MONID_FREE_METADATA","confirmed",
        "MONID_REQUEST_BUDGET","4","MONID_API_KEY","synthetic-token");
    static final String WALLET = """
        {"balance":{"value":1,"currency":"USD"}}
        """;
    static final String SEARCH = """
        {"count":1,"results":[{"provider":"fixture","endpoint":"/demo","price":{}}]}
        """;
    static final String DETAIL = """
        {"provider":"ploid","endpoint":"/search","inputSchema":{"type":"object"},
         "price":{"currency":"USD","amount":0.01,"type":"PER_RESULT"}}
        """;
    static int checks;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + (checks + 1));
        checks++;
    }

    static Probe.Result sequence(String... bodies) {
        var queue = new ArrayDeque<>(List.of(bodies));
        var paths = new ArrayDeque<>(List.of("/wallet/balance","/discover","/inspect","/wallet/balance"));
        var result = Probe.run(ENV, request -> {
            String path = paths.remove();
            check(request.uri().toString().equals("https://api.monid.ai/v1" + path));
            check(request.method().equals(path.startsWith("/wallet") ? "GET" : "POST"));
            check(request.timeout().isPresent());
            check(request.headers().firstValue("Authorization").orElseThrow().equals("Bearer synthetic-token"));
            return new Probe.Reply(200, queue.remove());
        });
        check(queue.isEmpty());
        return result;
    }

    public static void main(String[] args) {
        var console = System.out;
        var logs = new ByteArrayOutputStream();
        System.setOut(new PrintStream(logs));
        try {
            Probe.Transport deny = request -> { throw new AssertionError("unexpected request"); };
            check(Probe.run(Map.of(), deny) == Probe.Result.DISABLED);
            for (String field : ENV.keySet()) {
                var env = new HashMap<>(ENV);
                env.remove(field);
                check(Probe.run(env, deny) != Probe.Result.OK);
            }
            for (String budget : List.of("0","3","5","-1","oops")) {
                var env = new HashMap<>(ENV);
                env.put("MONID_REQUEST_BUDGET", budget);
                check(Probe.run(env, deny) != Probe.Result.OK);
            }
            check(sequence(WALLET, SEARCH, DETAIL, WALLET) == Probe.Result.OK);
            check(sequence(WALLET, SEARCH, DETAIL, WALLET.replace("1","0")) == Probe.Result.CHANGED);
            for (String invalid : List.of("null","[]","{}","{bad","test@example.invalid",
                    WALLET.replace("USD","EUR"), WALLET.replace("1","\"1\""), WALLET+"{}"))
                check(sequence(invalid) == Probe.Result.MALFORMED);
            check(sequence(WALLET, SEARCH, DETAIL.replace("/search","/other"), WALLET) == Probe.Result.MALFORMED);
            check(Probe.run(ENV, r -> { throw new HttpTimeoutException("synthetic-token"); }) == Probe.Result.TIMEOUT);
            check(Probe.run(ENV, r -> { throw new IOException(); }) == Probe.Result.NETWORK);
            Map.of(400,"INVALID",401,"AUTH",402,"FUNDS",403,"FORBIDDEN",404,"MISSING",
                   408,"TIMEOUT",429,"LIMITED",503,"UNAVAILABLE",302,"UNEXPECTED",202,"UNEXPECTED")
                .forEach((code, name) -> check(Probe.run(ENV, r -> new Probe.Reply(code,"synthetic-token")).name().equals(name)));
            var replies = new ArrayDeque<>(List.of(new Probe.Reply(200,WALLET), new Probe.Reply(429,"")));
            check(Probe.run(ENV, r -> replies.remove()) == Probe.Result.LIMITED);
            check(!logs.toString().contains("synthetic-token") && !logs.toString().contains("@"));
        } finally {
            System.setOut(console);
        }
        System.out.println("PASS " + checks + " checks (synthetic transport)");
    }
}
