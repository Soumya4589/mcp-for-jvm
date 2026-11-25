package demo.diag;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkiverse.mcp.server.ToolCallException;
import jakarta.inject.Singleton;

// Reads broken-app's Spring Boot Actuator over plain HTTP (localhost only).
@Singleton
public class ActuatorClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper json;
    private final String baseUrl;

    public ActuatorClient(ObjectMapper json,
            @ConfigProperty(name = "actuator.base-url") String baseUrl) {
        this.json = json;
        this.baseUrl = baseUrl;
    }

    // GET {baseUrl}/{path}. Returns the parsed JSON body together with the HTTP status.
    public Result get(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/" + path))
                .timeout(TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return new Result(response.statusCode(), json.readTree(response.body()));
        } catch (HttpTimeoutException e) {
            throw new ToolCallException("No answer from " + request.uri() + " within "
                    + TIMEOUT.toSeconds() + "s. The application may be hanging.");
        } catch (IOException e) {
            throw new ToolCallException("Cannot reach " + request.uri() + " (" + e + "). Is broken-app running?");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolCallException("Interrupted while calling " + request.uri());
        }
    }

    public record Result(int status, JsonNode body) {
    }
}
