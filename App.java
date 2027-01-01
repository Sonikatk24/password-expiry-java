import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public class App {
    static final String TITLE = "Password Expiry", ITEM = "Account", GROUP = "Team", MEASURE = "Days until expiry", RULE = "expires within 7 days";

    record Row(String item, String group, int value) {}

    static boolean isAlert(int value) { return value <= 7; }

    static List<Row> load(Path file) throws IOException {
        return Files.readAllLines(file).stream().skip(1).filter(l -> !l.isBlank())
            .map(l -> l.split(","))
            .map(p -> new Row(p[0].trim(), p[1].trim(), Integer.parseInt(p[2].trim())))
            .collect(Collectors.toList());
    }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static String table(List<Row> rows) {
        StringBuilder h = new StringBuilder("<table><tr><th>" + ITEM + "<th>" + GROUP + "<th>" + MEASURE + "<th>Status</tr>");
        for (Row r : rows)
            h.append("<tr class='").append(isAlert(r.value()) ? "bad" : "ok").append("'><td>").append(esc(r.item()))
             .append("<td>").append(esc(r.group())).append("<td>").append(r.value())
             .append("<td>").append(isAlert(r.value()) ? "Needs action" : "OK");
        return h.append("</table>").toString();
    }

    static String page(List<Row> rows, String path) {
        boolean alertsOnly = path.equals("/alerts");
        List<Row> alerts = rows.stream().filter(r -> isAlert(r.value())).collect(Collectors.toList());
        StringBuilder h = new StringBuilder("<!doctype html><meta charset='utf-8'><title>" + TITLE + "</title><style>"
            + "body{font:15px system-ui,sans-serif;max-width:720px;margin:24px auto;padding:0 12px}"
            + "a{margin-right:16px}.card{display:inline-block;border:1px solid #bbb;padding:12px 24px;margin:8px 8px 8px 0;font-size:22px}"
            + "table{width:100%;border-collapse:collapse}td,th{padding:8px;border-bottom:1px solid #ddd;text-align:left}"
            + ".bad td{background:#fde2e2;color:#7f1d1d}i{display:inline-block;height:14px;background:#2563eb;margin-right:8px}</style>"
            + "<h1>" + TITLE + "</h1><a href='/'>Overview</a><a href='/alerts'>Alerts</a><a href='/analytics'>Analytics</a><br>");
        h.append("<div class='card'>Records: ").append(rows.size()).append("</div><div class='card'>Need action: ").append(alerts.size()).append("</div>");
        if (alertsOnly) {
            h.append("<h2>Alerts: ").append(RULE).append("</h2>").append(table(alerts));
        } else if (path.equals("/analytics")) {
            h.append("<h2>" + MEASURE + " by " + GROUP + "</h2><table><tr><th>" + GROUP + "<th>Records<th>Average<th>Highest</tr>");
            rows.stream().collect(Collectors.groupingBy(Row::group, TreeMap::new, Collectors.summarizingInt(Row::value)))
                .forEach((k, v) -> h.append("<tr><td>").append(esc(k)).append("<td>").append(v.getCount())
                    .append("<td>").append(String.format(Locale.ROOT, "%.1f", v.getAverage())).append("<td>").append(v.getMax()));
            h.append("</table>");
        } else {
            Map<String, Long> counts = rows.stream().collect(Collectors.groupingBy(Row::group, TreeMap::new, Collectors.counting()));
            h.append("<h2>Records by ").append(GROUP).append("</h2>");
            counts.forEach((k, v) -> h.append("<p>").append(esc(k)).append("<br><i style='width:").append(v * 80).append("px'></i>").append(v));
            h.append("<h2>All records</h2>").append(table(rows));
        }
        return h.toString();
    }

    public static void main(String[] args) throws IOException {
        Path data = Path.of("data.csv");
        if (args.length > 0 && args[0].equals("--test")) {
            if (!isAlert(7) || isAlert(8) || load(data).isEmpty()) throw new AssertionError("Test failed");
            System.out.println("All checks passed");
            return;
        }
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/", ex -> {
            int status = 200;
            String body;
            try {
                body = page(load(data), ex.getRequestURI().getPath());
            } catch (Exception e) {
                status = 500;
                body = "Could not read data.csv. Check that each line is: name,group,number";
            }
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        System.out.println("Open http://localhost:8080  (Ctrl+C to stop)");
    }
}
