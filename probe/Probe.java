import com.google.gson.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

public final class Probe {
    enum Result { OK, DISABLED, CONFIG, BUDGET, INVALID, AUTH, FUNDS, FORBIDDEN,
        MISSING, TIMEOUT, LIMITED, UNAVAILABLE, NETWORK, MALFORMED, UNEXPECTED, CHANGED }

    enum Call {
        WALLET("/wallet/balance", null),
        DISCOVER("/discover", """
            {"query":"professional people search","limit":3}
            """),
        INSPECT("/inspect", """
            {"provider":"ploid","endpoint":"/search"}
            """);

        final String path, body;
        Call(String path, String body) {
            this.path = path;
            this.body = body;
        }

        HttpRequest request(String key) {
            var builder = HttpRequest.newBuilder(URI.create("https://api.monid.ai/v1" + path))
                .timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer " + key);
            return body == null ? builder.GET().build() :
                builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        }
    }

    record Reply(int status, String body) {}
    interface Transport {
        Reply send(HttpRequest request) throws IOException, InterruptedException;
    }

    static Transport http() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        return request -> {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return new Reply(response.statusCode(), response.body());
        };
    }

    static Result classify(int status) {
        return switch (status) {
            case 200 -> Result.OK;
            case 400, 422 -> Result.INVALID;
            case 401 -> Result.AUTH;
            case 402 -> Result.FUNDS;
            case 403 -> Result.FORBIDDEN;
            case 404 -> Result.MISSING;
            case 408, 504 -> Result.TIMEOUT;
            case 429 -> Result.LIMITED;
            default -> status >= 500 && status < 600 ? Result.UNAVAILABLE : Result.UNEXPECTED;
        };
    }

    static void require(boolean valid) {
        if (!valid) throw new JsonParseException("schema");
    }

    static String string(JsonObject obj, String field) {
        var value = obj.getAsJsonPrimitive(field);
        require(value.isString() && !value.getAsString().isBlank());
        return value.getAsString();
    }

    static BigDecimal number(JsonObject obj, String field) {
        var value = obj.getAsJsonPrimitive(field);
        require(value.isNumber());
        return value.getAsBigDecimal();
    }

    static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();

    static BigDecimal validate(Call call, String body) {
        var obj = JSON.fromJson(body, JsonObject.class);
        switch (call) {
            case WALLET -> {
                var balance = obj.getAsJsonObject("balance");
                require(string(balance, "currency").equals("USD"));
                return number(balance, "value");
            }
            case DISCOVER -> {
                var rows = obj.getAsJsonArray("results");
                require(rows.size() <= 3 && number(obj, "count").intValueExact() == rows.size());
                for (var item : rows) {
                    var row = item.getAsJsonObject();
                    string(row, "provider");
                    string(row, "endpoint");
                    row.get("price").getAsJsonObject();
                }
            }
            case INSPECT -> {
                require(string(obj, "provider").equals("ploid") && string(obj, "endpoint").equals("/search"));
                require(string(obj.getAsJsonObject("inputSchema"), "type").equals("object"));
                var price = obj.getAsJsonObject("price");
                require(string(price, "currency").equals("USD"));
                string(price, "type");
                require(number(price, "amount").signum() >= 0);
            }
        }
        return null;
    }

    static Result run(Map<String,String> env, Transport transport) {
        if (!"metadata".equals(env.get("MONID_LIVE")) ||
            !"confirmed".equals(env.get("MONID_FREE_METADATA"))) return Result.DISABLED;
        String key = env.get("MONID_API_KEY");
        if (key == null || !key.matches("[!-~]+")) return Result.CONFIG;
        String budget = env.getOrDefault("MONID_REQUEST_BUDGET", "0");
        if (!budget.matches("[0-4]")) return Result.CONFIG;
        int remaining = Integer.parseInt(budget);
        if (remaining < 4) return Result.BUDGET;

        BigDecimal before = null;
        Result outcome = Result.OK;
        for (Call call : new Call[]{Call.WALLET, Call.DISCOVER, Call.INSPECT, Call.WALLET}) {
            if (outcome != Result.OK && call != Call.WALLET) continue;
            if (remaining-- <= 0) return Result.BUDGET;
            Result result;
            try {
                var reply = transport.send(call.request(key));
                result = classify(reply.status());
                if (result == Result.OK) {
                    var value = validate(call, reply.body());
                    if (call == Call.WALLET) {
                        if (before == null) before = value;
                        else if (before.compareTo(value) != 0) result = Result.CHANGED;
                    }
                }
            } catch (HttpTimeoutException ex) {
                result = Result.TIMEOUT;
            } catch (IOException ex) {
                result = Result.NETWORK;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return Result.NETWORK;
            } catch (RuntimeException ex) {
                result = Result.MALFORMED;
            }
            System.out.printf("{\"call\":\"%s\",\"result\":\"%s\"}%n", call, result);
            if (result != Result.OK) {
                if (call == Call.WALLET || result == Result.LIMITED || result == Result.AUTH ||
                    result == Result.FORBIDDEN || result == Result.FUNDS) return result;
                outcome = result;
            }
        }
        return outcome;
    }

    public static void main(String[] args) {
        Result result = run(System.getenv(), http());
        System.out.printf("{\"outcome\":\"%s\"}%n", result);
        if (result != Result.OK) System.exit(1);
    }
}
