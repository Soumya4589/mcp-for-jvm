package demo.diag;

import io.quarkiverse.mcp.server.Tool;

public class HealthTool {

    private final ActuatorClient actuator;

    public HealthTool(ActuatorClient actuator) {
        this.actuator = actuator;
    }

    @Tool(name = "get_health", description = """
            Get the overall health status (UP, DOWN, OUT_OF_SERVICE, UNKNOWN) of the Spring Boot \
            application 'broken-app' from its Actuator health endpoint. Read-only. \
            Use this first to check whether the application is up. A timeout means the app is hanging.""")
    public String getHealth() {
        ActuatorClient.Result r = actuator.get("health");
        return "broken-app health: " + r.body().path("status").asText("UNKNOWN")
                + " (HTTP " + r.status() + ")\n" + r.body().toPrettyString();
    }
}
