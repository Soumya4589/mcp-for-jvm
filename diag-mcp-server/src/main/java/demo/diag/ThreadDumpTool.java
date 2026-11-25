package demo.diag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.fasterxml.jackson.databind.JsonNode;

import io.quarkiverse.mcp.server.Tool;

// Turns broken-app's raw thread dump (often hundreds of KB) into a few lines:
// threads grouped by state, where they are stuck, and which app method got them there.
public class ThreadDumpTool {

    private static final int MAX_GROUPS = 12;

    private final ActuatorClient actuator;
    private final String appPackage;

    public ThreadDumpTool(ActuatorClient actuator,
            @ConfigProperty(name = "actuator.app-package") String appPackage) {
        this.actuator = actuator;
        this.appPackage = appPackage + ".";
    }

    @Tool(name = "get_thread_dump", description = """
            Take a thread dump of the Spring Boot application 'broken-app' and return a SUMMARY, \
            not the raw dump. Read-only. Threads are grouped by state (RUNNABLE, BLOCKED, WAITING, \
            TIMED_WAITING), the method they are stuck in, and the application method that led there, \
            largest group first. Use this when requests are slow or hanging, to see what threads wait on \
            (for example a connection pool or a sleep).""")
    public String getThreadDump() {
        JsonNode threads = actuator.get("threaddump").body().path("threads");

        Map<String, Integer> byState = new TreeMap<>();
        Map<String, Group> groups = new LinkedHashMap<>();
        for (JsonNode t : threads) {
            String state = t.path("threadState").asText();
            byState.merge(state, 1, Integer::sum);

            JsonNode stack = t.path("stackTrace");
            String where = stuckIn(stack);
            String app = appFrame(stack);
            String key = state + "|" + where + "|" + app;
            Group g = groups.computeIfAbsent(key, k -> new Group(state, where, app));
            g.count++;
            g.names.add(t.path("threadName").asText().replaceAll("\\d+", "*"));
        }

        List<Group> sorted = new ArrayList<>(groups.values());
        sorted.sort((a, b) -> b.count - a.count);

        StringBuilder out = new StringBuilder();
        out.append(threads.size()).append(" threads in broken-app. By state: ").append(byState).append('\n');
        out.append("Groups (largest first):\n");
        int shown = 0;
        for (Group g : sorted) {
            if (shown++ == MAX_GROUPS) {
                int rest = sorted.subList(MAX_GROUPS, sorted.size()).stream().mapToInt(x -> x.count).sum();
                out.append("  ... ").append(rest).append(" more threads in ")
                        .append(sorted.size() - MAX_GROUPS).append(" smaller groups\n");
                break;
            }
            out.append(String.format("  %3d %-13s in %s", g.count, g.state, g.where));
            if (g.app != null && !g.where.endsWith(g.app)) {
                out.append("  <- app: ").append(g.app);
            }
            out.append("  [threads: ").append(String.join(", ", g.names.stream().limit(2).toList())).append("]\n");
        }
        return out.toString();
    }

    // "<JDK call> in <caller>", e.g. "SynchronousQueue.poll in HikariPool.getConnection"
    // or "Thread.sleep in CheckoutService.checkout".
    // JDK call = the last JDK frame before the first non-JDK frame (what the code is blocked on).
    // Caller   = the first non-JDK frame outside helper packages (*.util.*), so a pool waiter
    //            shows HikariPool.getConnection rather than ConcurrentBag.borrow.
    private String stuckIn(JsonNode stack) {
        if (stack.isEmpty()) {
            return "(no Java stack, JVM internal)";
        }
        int firstNonJdk = -1;
        for (int i = 0; i < stack.size(); i++) {
            if (!isJdk(stack.get(i))) {
                firstNonJdk = i;
                break;
            }
        }
        if (firstNonJdk < 0) {
            // Pure JDK thread: show the top public frame, skipping natives like OpenJ9's waitImpl.
            for (JsonNode f : stack) {
                if (!f.path("methodName").asText().endsWith("Impl")
                        && !f.path("className").asText().startsWith("jdk.internal.")) {
                    return frameName(f);
                }
            }
            return frameName(stack.get(0));
        }
        String caller = frameName(stack.get(firstNonJdk));
        for (int i = firstNonJdk; i < stack.size(); i++) {
            JsonNode f = stack.get(i);
            if (!isJdk(f) && !f.path("className").asText().contains(".util.")) {
                caller = frameName(f);
                break;
            }
        }
        return firstNonJdk == 0 ? caller : frameName(stack.get(firstNonJdk - 1)) + " in " + caller;
    }

    private static boolean isJdk(JsonNode frame) {
        String cls = frame.path("className").asText();
        return cls.startsWith("java.") || cls.startsWith("javax.") || cls.startsWith("jdk.")
                || cls.startsWith("sun.") || cls.startsWith("com.ibm.") || cls.startsWith("openj9.");
    }

    // First frame in the application's own package, e.g. CheckoutService.checkout.
    private String appFrame(JsonNode stack) {
        for (JsonNode f : stack) {
            if (f.path("className").asText().startsWith(appPackage)) {
                return frameName(f);
            }
        }
        return null;
    }

    private static String frameName(JsonNode f) {
        return shortName(f.path("className").asText()) + "." + f.path("methodName").asText();
    }

    // demo.brokenapp.CheckoutService$$SpringCGLIB$$0 -> CheckoutService
    private static String shortName(String cls) {
        int proxy = cls.indexOf("$$");
        if (proxy > 0) {
            cls = cls.substring(0, proxy);
        }
        return cls.substring(cls.lastIndexOf('.') + 1);
    }

    private static final class Group {
        final String state;
        final String where;
        final String app;
        final TreeSet<String> names = new TreeSet<>();
        int count;

        Group(String state, String where, String app) {
            this.state = state;
            this.where = where;
            this.app = app;
        }
    }
}
