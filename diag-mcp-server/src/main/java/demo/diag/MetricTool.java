package demo.diag;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;

import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolCallException;

public class MetricTool {

    private static final Pattern METRIC_NAME = Pattern.compile("[A-Za-z0-9._-]+");
    // key:value, e.g. area:heap, uri:/checkout, id:tenured-SOA, status:200
    private static final Pattern TAG = Pattern.compile("[A-Za-z0-9._-]+:[A-Za-z0-9._/{}* -]+");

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
            Optional tag narrows the value to one dimension, e.g. area:heap for jvm.memory.used \
            or uri:/checkout for http.server.requests; the output lists the available tags. \
            If the name is unknown, the error lists similar metric names.""")
    public String getMetric(
            @ToolArg(description = "Metric name, e.g. hikaricp.connections.pending") String name,
            @ToolArg(description = "Optional tag filter in key:value form, e.g. area:heap or uri:/checkout") Optional<String> tag) {
        if (!METRIC_NAME.matcher(name).matches()) {
            throw new ToolCallException("Invalid metric name: " + name);
        }
        String query = "";
        if (tag.isPresent()) {
            if (!TAG.matcher(tag.get()).matches()) {
                throw new ToolCallException("Invalid tag '" + tag.get() + "'. Use key:value, e.g. area:heap or uri:/checkout");
            }
            query = "?tag=" + URLEncoder.encode(tag.get(), StandardCharsets.UTF_8);
        }
        ActuatorClient.Result r = actuator.get("metrics/" + name + query);
        if (r.status() == 404 && tag.isPresent() && actuator.get("metrics/" + name).status() == 200) {
            throw new ToolCallException("Metric '" + name + "' has no values for tag " + tag.get()
                    + ". Call get_metric without a tag to see its available tags.");
        }
        if (r.status() == 404) {
            throw new ToolCallException("Unknown metric '" + name + "'. Similar metrics: " + similarNames(name));
        }
        if (r.status() != 200) {
            throw new ToolCallException("Actuator answered HTTP " + r.status() + " for metric " + name + query);
        }
        JsonNode body = r.body();
        StringBuilder out = new StringBuilder(name + tag.map(t -> " [" + t + "]").orElse(""));
        String unit = body.path("baseUnit").asText("");
        for (JsonNode m : body.path("measurements")) {
            String statistic = m.path("statistic").asText();
            boolean hasUnit = !unit.isEmpty() && !statistic.equals("COUNT");
            out.append("\n  ").append(statistic).append(" = ")
                    .append(m.path("value").asText()).append(hasUnit ? " " + unit : "");
        }
        out.append("\n  description: ").append(body.path("description").asText("-"));
        for (JsonNode available : body.path("availableTags")) {
            out.append("\n  tag ").append(available.path("tag").asText()).append(": ").append(available.path("values"));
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
