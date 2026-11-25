package demo.diag;

import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

// Smoke test: proves the MCP server answers before we wire up real tools.
public class HelloTool {

    @Tool(description = "Say hello. Only used to check that the MCP server is reachable.")
    public String hello(@ToolArg(description = "Name to greet") String name) {
        return "Hello, " + name + "!";
    }
}
