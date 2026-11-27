package demo.diag;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import io.quarkiverse.mcp.server.Resource;
import io.quarkiverse.mcp.server.TextResourceContents;

// Exposes the short runbook (src/main/resources/runbook.md) as an MCP resource the client can read.
public class RunbookResource {

    static final String URI = "runbook://broken-app";

    private final String text;

    public RunbookResource() {
        try (InputStream in = getClass().getResourceAsStream("/runbook.md")) {
            this.text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Resource(uri = URI, name = "broken-app-runbook", title = "broken-app runbook", mimeType = "text/markdown", description = """
            Runbook for the Spring Boot application 'broken-app': connection pool size and timeout, \
            heap limit, healthy metric values, known behaviour and which actions are allowed.""")
    public TextResourceContents runbook() {
        return contents();
    }

    TextResourceContents contents() {
        return new TextResourceContents(URI, text, "text/markdown");
    }
}
