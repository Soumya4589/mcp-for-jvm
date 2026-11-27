package demo.diag;

import java.util.List;

import io.quarkiverse.mcp.server.EmbeddedResource;
import io.quarkiverse.mcp.server.Prompt;
import io.quarkiverse.mcp.server.PromptArg;
import io.quarkiverse.mcp.server.PromptMessage;

// A ready-made instruction the user can pick in the client: how to diagnose a slow broken-app.
// It embeds the runbook, so the model starts with the limits and healthy values.
public class DiagnosePrompt {

    private final RunbookResource runbook;

    public DiagnosePrompt(RunbookResource runbook) {
        this.runbook = runbook;
    }

    @Prompt(name = "diagnose-slow-service", title = "Diagnose slow service", description = """
            Step-by-step diagnosis of a slow or hanging 'broken-app', using the read-only tools \
            and the runbook. Ends with the cause, the evidence and a suggested fix.""")
    public List<PromptMessage> diagnose(
            @PromptArg(description = "What the user noticed, e.g. 'checkout is slow'", required = false, defaultValue = "not specified") String symptom) {
        String task = """
                broken-app is slow. Symptom reported: %s

                Find the cause. Use the attached runbook for limits and healthy values.
                1. Read-only checks first: get_health, then get_metric for hikaricp.connections.pending, \
                hikaricp.connections.active and jvm.memory.used (tag area:heap), then get_thread_dump.
                2. Compare each value with the runbook. If get_health times out, say so and continue with the other tools.
                3. Do not change anything. Only suggest set_log_level if more detail is really needed; it asks the user first.

                Answer in three short parts: Cause, Evidence (the numbers and thread groups you saw), Fix.""".formatted(symptom);
        return List.of(
                PromptMessage.withUserRole(new EmbeddedResource(runbook.contents())),
                PromptMessage.withUserRole(task));
    }
}
