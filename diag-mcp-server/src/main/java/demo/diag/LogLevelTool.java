package demo.diag;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.quarkiverse.mcp.server.Elicitation;
import io.quarkiverse.mcp.server.ElicitationRequest;
import io.quarkiverse.mcp.server.ElicitationRequest.BooleanSchema;
import io.quarkiverse.mcp.server.ElicitationResponse;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.logging.Log;

// The only tool that changes broken-app. It asks the human first (MCP elicitation) and only an
// explicit approval changes the level.
public class LogLevelTool {

    public enum Level {
        ERROR, WARN, INFO, DEBUG
    }

    // Logger must be com.zaxxer.hikari or demo.brokenapp, or a logger below them.
    private static final Pattern ALLOWED_LOGGER = Pattern.compile("(com\\.zaxxer\\.hikari|demo\\.brokenapp)(\\.[A-Za-z0-9_$]+)*");
    private static final String APPROVAL = "approval";

    // Per-process secret. requestState = HMAC(logger, level, current level), so a stateless client
    // cannot skip the question with a forged "accept", reuse an approval for a different logger or
    // level, or replay it after the change (the current level is then different).
    private final byte[] secret = new SecureRandom().generateSeed(32);
    private final ActuatorClient actuator;

    public LogLevelTool(ActuatorClient actuator) {
        this.actuator = actuator;
    }

    @Tool(name = "set_log_level", description = """
            Change the log level of one logger in the Spring Boot application 'broken-app' \
            (Actuator loggers endpoint). CHANGES STATE: the user is always asked to approve first, \
            and nothing changes unless they approve. Allowed loggers: com.zaxxer.hikari (HikariCP \
            connection pool) and demo.brokenapp (application code), or loggers below them. \
            Use DEBUG on com.zaxxer.hikari to see pool activity while diagnosing connection problems.""")
    public String setLogLevel(
            @ToolArg(description = "Logger name, starting with com.zaxxer.hikari or demo.brokenapp") String logger,
            @ToolArg(description = "New level: ERROR, WARN, INFO or DEBUG") Level level,
            Elicitation elicitation) {
        if (!ALLOWED_LOGGER.matcher(logger).matches()) {
            throw new ToolCallException("Logger '" + logger + "' is not allowed. It must start with "
                    + "com.zaxxer.hikari or demo.brokenapp. Nothing was changed.");
        }
        if (!elicitation.isFormModeSupported()) {
            throw new ToolCallException("This MCP client cannot ask the user for approval (no elicitation "
                    + "support), so the log level was not changed.");
        }

        String before = currentLevel(logger);
        ElicitationRequest question = elicitation.requestBuilder()
                .setMessage("Change the log level of '" + logger + "' in broken-app from " + before + " to " + level + "?")
                .addSchemaProperty("approve", BooleanSchema.builder()
                        .setTitle("Approve this change")
                        .setRequired(true)
                        .build())
                .build();

        ElicitationResponse answer;
        if (elicitation.isServerInitiatedRequestSupported()) {
            // Stateful client (2025-11-25 and earlier): the server sends elicitation/create and waits.
            answer = question.sendAndAwait();
        } else if (elicitation.inputResponses().isEmpty()) {
            // Stateless client (2026-07-28), first request: return input_required with the question.
            Log.infof("set_log_level: asking user to approve %s %s -> %s", logger, before, level);
            throw elicitation.inputRequired()
                    .addElicitationRequest(APPROVAL, question)
                    .setRequestState(sign(logger, level, before))
                    .build();
        } else {
            // Stateless client, retry carrying the user's answer.
            if (!sign(logger, level, before).equals(elicitation.requestState())) {
                Log.warnf("set_log_level: rejected answer with missing or wrong requestState for %s -> %s", logger, level);
                throw new ToolCallException("The approval does not belong to this request (requestState missing or "
                        + "does not match logger, level and current level; it may be a replay). Nothing was changed.");
            }
            answer = elicitation.inputResponses().getElicitationResponse(APPROVAL);
        }

        boolean approved = answer != null && answer.actionAccepted()
                && Boolean.TRUE.equals(answer.content().getBoolean("approve"));
        if (!approved) {
            Log.infof("set_log_level: %s -> %s cancelled by user (action=%s)", logger, level,
                    answer == null ? "none" : answer.action());
            return "cancelled by user";
        }

        ActuatorClient.Result r = actuator.post("loggers/" + logger, "{\"configuredLevel\":\"" + level + "\"}");
        if (r.status() != 204) {
            throw new ToolCallException("Actuator refused the change (HTTP " + r.status() + "): " + r.body());
        }
        String after = currentLevel(logger);
        Log.infof("set_log_level: CHANGED %s was %s, now %s (approved by user)", logger, before, after);
        return "was " + before + ", now " + after;
    }

    // Effective level, which is what the logger actually uses (configuredLevel can be null).
    private String currentLevel(String logger) {
        return actuator.get("loggers/" + logger).body().path("effectiveLevel").asText("UNKNOWN");
    }

    private String sign(String logger, Level level, String currentLevel) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((logger + "|" + level + "|" + currentLevel).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
