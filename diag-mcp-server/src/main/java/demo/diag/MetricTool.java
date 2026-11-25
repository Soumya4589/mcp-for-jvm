package demo.diag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;

import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolCallException;

public class MetricTool {

    private static final Pattern METRIC_NAME = Pattern.compile("[A-Za-z0-9._-]+");

    private final ActuatorClient actuator;

    public MetricTool(ActuatorClient actuator) {
        this.actuator = actuator;
    }

    @Tool(name = "get_metric", description = """
            Read the current value of one Micrometer metric from the Spring Boot application \
            'broken-app' (Actuator metrics endpoint). Read-only. Useful names: \
            hikaricp.connections.pending (threads waiting for a DB connection), \
            hikaricp.connections.active, hikaricp.connections.max, \
            jvm.memory.used, jvm.memory.max, jvm.threads.live, http.server.requests. \
            If the name is unknown, the error lists similar metric names.""")
    public String getMetric(@ToolArg(description = "Metric name, e.g. hikaricp.connections.pending") String name) {
        if (!METRIC_NAME.matcher(name).matches()) {
            throw new ToolCallException("Invalid metric name: " + name);
        }
        ActuatorClient.Result r = actuator.get("metrics/" + name);
        if (r.status() == 404) {
            throw new ToolCallException("Unknown metric '" + name + "'. Similar metrics: " + similarNames(name));
        }
        JsonNode body = r.body();
        StringBuilder out = new StringBuilder(name);
        String unit = body.path("baseUnit").asText("");
        for (JsonNode m : body.path("measurements")) {
            out.append("\n  ").append(m.path("statistic").asText()).append(" = ")
                    .append(m.path("value").asText()).append(unit.isEmpty() ? "" : " " + unit);
        }
        out.append("\n  description: ").append(body.path("description").asText("-"));
        for (JsonNode tag : body.path("availableTags")) {
            out.append("\n  tag ").append(tag.path("tag").asText()).append(": ").append(tag.path("values"));
        }
        return out.toString();
    }

    private List<String> similarNames(String name) {
        String prefix = name.split("\\.")[0];
        List<String> names = new ArrayList<>();
        for (JsonNode n : actuator.get("metrics").body().path("names")) {
            if (n.asText().startsWith(prefix)) {
                names.add(n.asText());
            }
        }
        return names;
    }
}
