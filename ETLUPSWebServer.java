import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ETLUPSWebServer {
    private static final String DB_URL = "jdbc:mysql://localhost:3306/etl_ups_db";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "Mohan2004";
    private static final int PORT = 8082;

    private static ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000;
    private static ConcurrentHashMap<Long, LoginAttempt> loginAttempts = new ConcurrentHashMap<>();
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MS = 15 * 60 * 1000;

    private static final String[] PM_TASKS = {
        "5 Function of SCVS",
        "6 Protection Checking",
        "7 Blowing/ Vacuum Cleaning",
        "8 Necessary Checking",
        "9 Checking for tightness of all Connections",
        "10 Checking for any physical damages of Panel and its internal items",
        "11 Working of Contactors",
        "12 All Thyristors",
        "13 All IGBTs",
        "14 Diodes and Capacitors",
        "15 Indication Lamps",
        "16 Cooling Fans",
        "17 Panel Locking Arrangements",
        "18 Switches Checking",
        "19 Maintenance of Distribution Boards",
        "20 Connecting Cables"
    };

    public static void main(String[] args) throws Exception {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            System.out.println("✅ MySQL Driver loaded");
        } catch (ClassNotFoundException e) {
            System.err.println("❌ MySQL Driver not found!");
            System.exit(1);
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", new RootHandler());
        server.createContext("/login", new LoginHandler());
        server.createContext("/dashboard", new DashboardHandler());
        server.createContext("/dashboard-stats", new DashboardStatsHandler());
        server.createContext("/raise-complaint", new RaiseComplaintHandler());
        server.createContext("/my-complaints", new MyComplaintsHandler());
        server.createContext("/open-complaints", new OpenComplaintsHandler());
        server.createContext("/close-complaint", new CloseComplaintHandler());
        server.createContext("/feedback", new FeedbackHandler());
        server.createContext("/view-feedback", new ViewFeedbackHandler());
        server.createContext("/delete-feedback", new DeleteFeedbackHandler());
        server.createContext("/assets", new AssetsHandler());
        server.createContext("/add-asset", new AddAssetHandler());
        server.createContext("/pm", new PMHandler());
        server.createContext("/my-pm", new MyPMHandler());
        server.createContext("/verify-pm", new VerifyPMHandler());
        server.createContext("/approve-pm", new ApprovePMHandler());
        server.createContext("/pm-billing", new PMBillingHandler());
        server.createContext("/billing", new BillingHandler());
        server.createContext("/download-billing", new DownloadBillingHandler());
        server.createContext("/logout", new LogoutHandler());
        server.createContext("/style.css", new CSSHandler());
        server.setExecutor(null);
        server.start();
        System.out.println("🚀 Server running at http://localhost:" + PORT);
        System.out.println("📌 Login with Name + Role + Password");
    }

    static class Session { long userId; String role; String name; long lastActivity; }
    static class LoginAttempt { int attempts; long lastAttemptTime; boolean locked; }

    private static Session getSession(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie != null) {
            String sessionId = cookie.replace("sessionId=", "");
            Session session = sessions.get(sessionId);
            if (session != null) {
                if (System.currentTimeMillis() - session.lastActivity > SESSION_TIMEOUT_MS) {
                    sessions.remove(sessionId); return null;
                }
                session.lastActivity = System.currentTimeMillis();
                return session;
            }
        }
        return null;
    }

    private static void setSession(HttpExchange exchange, Session session) {
        String sessionId = UUID.randomUUID().toString();
        session.lastActivity = System.currentTimeMillis();
        sessions.put(sessionId, session);
        exchange.getResponseHeaders().add("Set-Cookie", "sessionId=" + sessionId + "; Path=/; HttpOnly; Max-Age=" + (SESSION_TIMEOUT_MS / 1000));
    }

    private static void clearSession(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie != null) {
            String sessionId = cookie.replace("sessionId=", "");
            sessions.remove(sessionId);
            exchange.getResponseHeaders().add("Set-Cookie", "sessionId=; Path=/; Max-Age=0");
        }
    }

    private static boolean checkLoginAttempts(long userId) {
        LoginAttempt attempt = loginAttempts.getOrDefault(userId, new LoginAttempt());
        if (attempt.locked) {
            long lockDuration = System.currentTimeMillis() - attempt.lastAttemptTime;
            if (lockDuration < LOCKOUT_DURATION_MS) return false;
            else { attempt.attempts = 0; attempt.locked = false; loginAttempts.put(userId, attempt); }
        }
        return true;
    }

    private static void recordLoginAttempt(long userId, boolean success) {
        LoginAttempt attempt = loginAttempts.getOrDefault(userId, new LoginAttempt());
        attempt.lastAttemptTime = System.currentTimeMillis();
        if (success) { attempt.attempts = 0; attempt.locked = false; }
        else { attempt.attempts++; if (attempt.attempts >= MAX_LOGIN_ATTEMPTS) attempt.locked = true; }
        loginAttempts.put(userId, attempt);
    }

    private static String hashPassword(String password) {
        if (password == null) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(password.trim().getBytes("UTF-8"));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException | UnsupportedEncodingException e) {
            e.printStackTrace(); return null;
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody(); BufferedReader br = new BufferedReader(new InputStreamReader(is))) {
            StringBuilder sb = new StringBuilder(); String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    private static Map<String, String> parseFormData(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null || body.isEmpty()) return map;
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                try { map.put(kv[0], URLDecoder.decode(kv[1], "UTF-8")); } catch (Exception e) {}
            }
        }
        return map;
    }

    private static String htmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static void sendResponse(HttpExchange exchange, int status, String html) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        byte[] bytes = html.getBytes("UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static void sendRedirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }

    static class RootHandler implements HttpHandler {
        @Override public void handle(HttpExchange exchange) throws IOException { sendRedirect(exchange, "/login"); }
    }

    static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String name = params.get("name");
                String role = params.get("role");
                String password = params.get("password");

                if (name != null && !name.isEmpty() && role != null && !role.isEmpty() && password != null && !password.isEmpty()) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "SELECT user_id, name, role, password FROM users WHERE name = ? AND role = ?";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, name);
                            pstmt.setString(2, role);
                            ResultSet rs = pstmt.executeQuery();
                            if (rs.next()) {
                                long userId = rs.getLong("user_id");
                                if (!checkLoginAttempts(userId)) {
                                    String html = getLoginPage("Account locked. Try after 15 minutes.");
                                    sendResponse(exchange, 200, html); return;
                                }
                                String storedHash = rs.getString("password");
                                String inputHash = hashPassword(password);
                                if (storedHash.equals(inputHash)) {
                                    recordLoginAttempt(userId, true);
                                    Session session = new Session();
                                    session.userId = userId;
                                    session.name = rs.getString("name");
                                    session.role = rs.getString("role");
                                    setSession(exchange, session);
                                    sendRedirect(exchange, "/dashboard"); return;
                                } else {
                                    recordLoginAttempt(userId, false);
                                }
                            } else {
                                recordLoginAttempt(0, false);
                            }
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                String html = getLoginPage("Invalid name, role, or password.");
                sendResponse(exchange, 200, html);
            } else {
                String html = getLoginPage(null);
                sendResponse(exchange, 200, html);
            }
        }
    }

    private static String getLoginPage(String error) {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                + "<title>ETL UPS – Login</title>"
                + "<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>"
                + "<link rel='stylesheet' href='/style.css'>"
                + "<style>"
                + "body { margin:0; padding:0; font-family:'Segoe UI',sans-serif; overflow:hidden; background: linear-gradient(135deg, #667eea, #764ba2, #f093fb); background-size: 400% 400%; animation: gradientBG 15s ease infinite; }"
                + "@keyframes gradientBG { 0%{background-position:0% 50%} 50%{background-position:100% 50%} 100%{background-position:0% 50%} }"
                + ".bubbles { position:absolute; width:100%; height:100%; z-index:0; overflow:hidden; }"
                + ".bubble { position:absolute; bottom:-100px; background: rgba(255,255,255,0.15); border-radius:50%; animation: rise 10s infinite ease-in; }"
                + ".bubble:nth-child(1){width:80px;height:80px;left:10%;animation-duration:12s;animation-delay:0s;}"
                + ".bubble:nth-child(2){width:50px;height:50px;left:30%;animation-duration:8s;animation-delay:2s;}"
                + ".bubble:nth-child(3){width:120px;height:120px;left:50%;animation-duration:15s;animation-delay:4s;}"
                + ".bubble:nth-child(4){width:60px;height:60px;left:70%;animation-duration:9s;animation-delay:1s;}"
                + ".bubble:nth-child(5){width:90px;height:90px;left:90%;animation-duration:11s;animation-delay:3s;}"
                + "@keyframes rise { 0%{bottom:-100px;opacity:0;} 50%{opacity:0.8;} 100%{bottom:100%;opacity:0;} }"
                + ".glass-card { position:relative; z-index:1; background: rgba(255,255,255,0.15); backdrop-filter: blur(20px); border:1px solid rgba(255,255,255,0.2); border-radius:20px; padding:40px; color:white; }"
                + ".glass-card input, .glass-card select { background: rgba(255,255,255,0.2); border:1px solid rgba(255,255,255,0.3); color:white; }"
                + ".glass-card input:focus, .glass-card select:focus { background: rgba(255,255,255,0.3); border-color:#fff; box-shadow:0 0 20px rgba(255,255,255,0.2); }"
                + ".glass-card .btn { background: #fff; color: #333; font-weight:600; border:none; }"
                + ".glass-card .btn:hover { transform:scale(1.05); box-shadow:0 10px 30px rgba(0,0,0,0.3); }"
                + "</style>"
                + "</head><body>"
                + "<div class='bubbles'>"
                + "<div class='bubble'></div><div class='bubble'></div><div class='bubble'></div><div class='bubble'></div><div class='bubble'></div>"
                + "</div>"
                + "<div class='container d-flex align-items-center justify-content-center min-vh-100' style='position:relative;z-index:1;'>"
                + "<div class='col-md-4'>"
                + "<div class='glass-card'>"
                + "<h3 class='text-center mb-4'><i class='bi bi-shield-check'></i> ETL UPS</h3>"
                + (error != null ? "<div class='alert alert-danger py-2'>" + error + "</div>" : "")
                + "<form method='post' action='/login'>"
                + "<div class='mb-3'><label class='form-label'>Name</label><input type='text' name='name' class='form-control' placeholder='Enter your full name' required></div>"
                + "<div class='mb-3'><label class='form-label'>Role</label><select name='role' class='form-select'>"
                + "<option value=''>Select Role</option>"
                + "<option value='EIC'>EIC</option>"
                + "<option value='Coordinator'>Coordinator</option>"
                + "<option value='In-charge'>In-charge</option>"
                + "<option value='ServiceEngineer'>Service Engineer</option>"
                + "<option value='ContractCell'>Contract Cell</option>"
                + "</select></div>"
                + "<div class='mb-3'><label class='form-label'>Password</label><input type='password' name='password' class='form-control' placeholder='Enter password' required></div>"
                + "<button type='submit' class='btn w-100'>Login</button>"
                + "</form>"
                + "<hr class='border-light'>"
                + "<div class='text-center small'>Default password: <strong>password123</strong></div>"
                + "</div></div></div></body></html>";
    }

    static class DashboardHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }

            int openCount=0, closedCount=0, totalCount=0, highPriority=0, mediumPriority=0, lowPriority=0;
            int pmRaised=0, pmVerified=0, pmApproved=0, pmBilled=0;
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT status, priority, COUNT(*) FROM complaints GROUP BY status, priority";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String status = rs.getString(1);
                        String priority = rs.getString(2);
                        int count = rs.getInt(3);
                        if ("OPEN".equals(status)) openCount += count;
                        else if ("CLOSED".equals(status)) closedCount += count;
                        if ("High".equals(priority)) highPriority += count;
                        else if ("Medium".equals(priority)) mediumPriority += count;
                        else if ("Low".equals(priority)) lowPriority += count;
                    }
                }
                String totalSql = "SELECT COUNT(*) FROM complaints";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(totalSql)) {
                    if (rs.next()) totalCount = rs.getInt(1);
                }
                String pmSql = "SELECT status, COUNT(*) FROM pm GROUP BY status";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(pmSql)) {
                    while (rs.next()) {
                        String status = rs.getString(1);
                        int count = rs.getInt(2);
                        if ("RAISED".equals(status)) pmRaised += count;
                        else if ("VERIFIED".equals(status)) pmVerified += count;
                        else if ("APPROVED".equals(status)) pmApproved += count;
                        else if ("BILLED".equals(status)) pmBilled += count;
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }

            String html = getDashboardPage(session, openCount, closedCount, totalCount, highPriority, mediumPriority, lowPriority,
                    pmRaised, pmVerified, pmApproved, pmBilled);
            sendResponse(exchange, 200, html);
        }
    }

    private static String getDashboardPage(Session session, int open, int closed, int total, int high, int medium, int low,
            int pmRaised, int pmVerified, int pmApproved, int pmBilled) {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                + "<title>Dashboard – ETL UPS System</title>"
                + "<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>"
                + "<link href='https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.0/font/bootstrap-icons.css' rel='stylesheet'>"
                + "<script src='https://cdn.jsdelivr.net/npm/chart.js'></script>"
                + "<link rel='stylesheet' href='/style.css'>"
                + "</head><body>"
                + "<div class='d-flex' id='wrapper'>"
                + "<div class='sidebar d-flex flex-column p-3 text-white bg-dark' style='width:250px;min-height:100vh;'>"
                + "<h4 class='text-center mb-4'><i class='bi bi-shield-check'></i> ETL UPS</h4><hr>"
                + "<div class='mb-3 text-center'><small>Welcome, " + htmlEscape(session.name) + "</small><br><span class='badge bg-info'>" + htmlEscape(session.role) + "</span></div>"
                + "<nav class='nav flex-column'>"
                + "<a class='nav-link active' href='/dashboard'><i class='bi bi-speedometer2'></i> Dashboard</a>"
                + "<a class='nav-link' href='/raise-complaint'><i class='bi bi-plus-circle'></i> Raise Complaint</a>"
                + "<a class='nav-link' href='/my-complaints'><i class='bi bi-list-ul'></i> My Complaints</a>"
                + ("ServiceEngineer".equals(session.role) ? "<a class='nav-link' href='/open-complaints'><i class='bi bi-exclamation-triangle'></i> Open Complaints</a>" : "")
                + "<a class='nav-link' href='/pm'><i class='bi bi-tools'></i> PM Entry</a>"
                + "<a class='nav-link' href='/my-pm'><i class='bi bi-clipboard-check'></i> My PM</a>"
                + ("Coordinator".equals(session.role) ? "<a class='nav-link' href='/verify-pm'><i class='bi bi-check-circle'></i> Verify PM</a>" : "")
                + ("In-charge".equals(session.role) ? "<a class='nav-link' href='/approve-pm'><i class='bi bi-check2-circle'></i> Approve PM</a>" : "")
                + ("EIC".equals(session.role) ? "<a class='nav-link' href='/pm-billing'><i class='bi bi-currency-dollar'></i> PM Billing</a>" : "")
                + "<a class='nav-link' href='/assets'><i class='bi bi-hdd-stack'></i> Assets</a>"
                + "<a class='nav-link' href='/feedback'><i class='bi bi-chat-dots'></i> Feedback</a>"
                + "<a class='nav-link' href='/view-feedback'><i class='bi bi-chat-dots'></i> View Feedback</a>"
                + "<a class='nav-link' href='/billing'><i class='bi bi-piggy-bank'></i> Billing</a>"
                + "<a class='nav-link' href='/download-billing'><i class='bi bi-download'></i> Download Billing Data</a>"
                + "</nav>"
                + "<div class='mt-auto d-flex justify-content-between align-items-center'>"
                + "<a href='/logout' class='btn btn-outline-light w-100 me-2'><i class='bi bi-box-arrow-right'></i> Logout</a>"
                + "<button id='darkModeToggle' class='btn btn-outline-light ms-2'><i class='bi bi-moon'></i></button>"
                + "</div>"
                + "</div>"
                + "<div class='container-fluid p-4' id='stats-container'>"
                + "<div class='row mb-4'>"
                + "<div class='col-md-3'><div class='card text-white bg-primary shadow'><div class='card-body'><h5 class='card-title'>Complaints</h5><h2>" + total + "</h2></div></div></div>"
                + "<div class='col-md-3'><div class='card text-white bg-warning shadow'><div class='card-body'><h5 class='card-title'>Open</h5><h2>" + open + "</h2></div></div></div>"
                + "<div class='col-md-3'><div class='card text-white bg-success shadow'><div class='card-body'><h5 class='card-title'>Closed</h5><h2>" + closed + "</h2></div></div></div>"
                + "<div class='col-md-3'><div class='card text-white bg-info shadow'><div class='card-body'><h5 class='card-title'>PM Raised</h5><h2>" + pmRaised + "</h2></div></div></div>"
                + "</div>"
                + "<div class='row mb-4'>"
                + "<div class='col-md-6'><div class='card shadow'><div class='card-header bg-light'><h5>Complaint Status</h5></div><div class='card-body'><canvas id='statusChart'></canvas></div></div></div>"
                + "<div class='col-md-6'><div class='card shadow'><div class='card-header bg-light'><h5>PM Status</h5></div><div class='card-body'><canvas id='pmChart'></canvas></div></div></div>"
                + "</div>"
                + "<div class='row'>"
                + "<div class='col-md-6'><div class='card shadow'><div class='card-header bg-light'><h5>Recent Complaints</h5></div><div class='card-body'>"
                + getRecentComplaintsTable(session.userId) + "</div></div></div>"
                + "<div class='col-md-6'><div class='card shadow'><div class='card-header bg-light'><h5>Quick Actions</h5></div><div class='card-body'>"
                + "<div class='d-grid gap-2'>"
                + "<a href='/raise-complaint' class='btn btn-primary btn-lg'><i class='bi bi-plus-circle'></i> Raise Complaint</a>"
                + "<a href='/pm' class='btn btn-info btn-lg'><i class='bi bi-tools'></i> PM Entry</a>"
                + ("ServiceEngineer".equals(session.role) ? "<a href='/open-complaints' class='btn btn-warning btn-lg'><i class='bi bi-exclamation-triangle'></i> Open Complaints</a>" : "")
                + "<a href='/assets' class='btn btn-secondary btn-lg'><i class='bi bi-hdd-stack'></i> Assets</a>"
                + "</div></div></div></div>"
                + "</div></div>"
                + "<script>"
                + "new Chart(document.getElementById('statusChart'), { type: 'doughnut', data: { labels: ['Open','Closed'], datasets: [{ data: [" + open + "," + closed + "], backgroundColor: ['#f39c12','#27ae60'] }] } });"
                + "new Chart(document.getElementById('pmChart'), { type: 'doughnut', data: { labels: ['Raised','Verified','Approved','Billed'], datasets: [{ data: [" + pmRaised + "," + pmVerified + "," + pmApproved + "," + pmBilled + "], backgroundColor: ['#f39c12','#3498db','#27ae60','#9b59b6'] }] } });"
                + "// Dark mode toggle"
                + "const toggle = document.getElementById('darkModeToggle');"
                + "toggle.addEventListener('click', function() {"
                + "  document.body.classList.toggle('dark-mode');"
                + "  localStorage.setItem('darkMode', document.body.classList.contains('dark-mode'));"
                + "  this.innerHTML = document.body.classList.contains('dark-mode') ? '<i class=\"bi bi-sun\"></i>' : '<i class=\"bi bi-moon\"></i>';"
                + "});"
                + "if (localStorage.getItem('darkMode') === 'true') {"
                + "  document.body.classList.add('dark-mode');"
                + "  toggle.innerHTML = '<i class=\"bi bi-sun\"></i>';"
                + "}"
                + "// Auto-refresh stats"
                + "function refreshStats() {"
                + "  fetch('/dashboard-stats')"
                + "    .then(response => response.text())"
                + "    .then(data => {"
                + "      document.getElementById('stats-container').innerHTML = data;"
                + "    });"
                + "}"
                + "setInterval(refreshStats, 15000); // 15 seconds"
                + "</script>"
                + "</body></html>";
    }

    private static String getRecentComplaintsTable(long userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("<table class='table table-sm'><thead><tr><th>ID</th><th>Asset</th><th>Status</th></tr></thead><tbody>");
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            String sql = "SELECT complaint_id, asset_number, status FROM complaints WHERE raised_by_user_id = ? ORDER BY complaint_id DESC LIMIT 5";
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, userId);
                ResultSet rs = pstmt.executeQuery();
                while (rs.next()) {
                    sb.append("<tr><td>").append(rs.getLong("complaint_id")).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                            .append("<td><span class='badge ").append("OPEN".equals(rs.getString("status")) ? "bg-warning" : "bg-success").append("'>")
                            .append(rs.getString("status")).append("</span></td></tr>");
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        sb.append("</tbody></table>");
        return sb.toString();
    }

    static class DashboardStatsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }

            int openCount=0, closedCount=0, totalCount=0, highPriority=0, mediumPriority=0, lowPriority=0;
            int pmRaised=0, pmVerified=0, pmApproved=0, pmBilled=0;
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT status, priority, COUNT(*) FROM complaints GROUP BY status, priority";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String status = rs.getString(1);
                        String priority = rs.getString(2);
                        int count = rs.getInt(3);
                        if ("OPEN".equals(status)) openCount += count;
                        else if ("CLOSED".equals(status)) closedCount += count;
                        if ("High".equals(priority)) highPriority += count;
                        else if ("Medium".equals(priority)) mediumPriority += count;
                        else if ("Low".equals(priority)) lowPriority += count;
                    }
                }
                String totalSql = "SELECT COUNT(*) FROM complaints";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(totalSql)) {
                    if (rs.next()) totalCount = rs.getInt(1);
                }
                String pmSql = "SELECT status, COUNT(*) FROM pm GROUP BY status";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(pmSql)) {
                    while (rs.next()) {
                        String status = rs.getString(1);
                        int count = rs.getInt(2);
                        if ("RAISED".equals(status)) pmRaised += count;
                        else if ("VERIFIED".equals(status)) pmVerified += count;
                        else if ("APPROVED".equals(status)) pmApproved += count;
                        else if ("BILLED".equals(status)) pmBilled += count;
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }

            String html = "<div class='row mb-4'>"
                    + "<div class='col-md-3'><div class='card text-white bg-primary shadow'><div class='card-body'><h5 class='card-title'>Complaints</h5><h2>" + totalCount + "</h2></div></div></div>"
                    + "<div class='col-md-3'><div class='card text-white bg-warning shadow'><div class='card-body'><h5 class='card-title'>Open</h5><h2>" + openCount + "</h2></div></div></div>"
                    + "<div class='col-md-3'><div class='card text-white bg-success shadow'><div class='card-body'><h5 class='card-title'>Closed</h5><h2>" + closedCount + "</h2></div></div></div>"
                    + "<div class='col-md-3'><div class='card text-white bg-info shadow'><div class='card-body'><h5 class='card-title'>PM Raised</h5><h2>" + pmRaised + "</h2></div></div></div>"
                    + "</div>";
            sendResponse(exchange, 200, html);
        }
    }

    static class RaiseComplaintHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            if ("ServiceEngineer".equals(session.role)) { sendRedirect(exchange, "/dashboard"); return; }

            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String assetNumber = params.get("assetNumber");
                String category = params.get("category");
                String description = params.get("description");
                String priority = params.get("priority");

                if (assetNumber != null && category != null && description != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String checkSql = "SELECT COUNT(*) FROM assets WHERE asset_number = ?";
                        try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                            checkStmt.setString(1, assetNumber);
                            ResultSet rs = checkStmt.executeQuery();
                            rs.next();
                            if (rs.getInt(1) == 0) {
                                sendRedirect(exchange, "/raise-complaint?error=Asset+not+found");
                                return;
                            }
                        }
                        String sql = "INSERT INTO complaints (asset_number, raised_by_user_id, complaint_date, category, description, status, priority) VALUES (?, ?, CURDATE(), ?, ?, 'OPEN', ?)";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, assetNumber);
                            pstmt.setLong(2, session.userId);
                            pstmt.setString(3, category);
                            pstmt.setString(4, description);
                            pstmt.setString(5, priority != null ? priority : "Medium");
                            pstmt.executeUpdate();
                            System.out.println("✅ Complaint inserted.");
                        }
                    } catch (SQLException e) {
                        System.err.println("❌ SQL Error: " + e.getMessage());
                        e.printStackTrace();
                    }
                }
                sendRedirect(exchange, "/dashboard");
                return;
            }

            String[] categories = {
                "DC Over voltage", "Inverter Overvoltage", "Inverter Overload trip",
                "Inverter Limb 1 or Limb2 fault - trip", "CPU fault - trip",
                "Over temperature trip", "Alternate supply Under voltage",
                "Alternate supply Over voltage", "Alternate supply frequency out of sync limits",
                "Static switch transfer to Alternate", "MCB trip", "Input Under voltage",
                "Input Over voltage", "Battery discharging", "End of discharge",
                "Inverter Under voltage", "Inverter Overload", "Others"
            };
            String error = exchange.getRequestURI().getQuery() != null && exchange.getRequestURI().getQuery().contains("error") ? "Asset not found." : null;
            sendResponse(exchange, 200, getRaiseComplaintPage(categories, error));
        }
    }

    private static String getRaiseComplaintPage(String[] categories, String error) {
        // ─── Fetch all asset numbers from database ──────────────────────
        StringBuilder assetRows = new StringBuilder();
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            String sql = "SELECT asset_number, department, zone FROM assets ORDER BY asset_number";
            try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    assetRows.append("<tr>")
                            .append("<td><strong>").append(htmlEscape(rs.getString("asset_number"))).append("</strong></td>")
                            .append("<td>").append(htmlEscape(rs.getString("department"))).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("zone"))).append("</td>")
                            .append("</tr>");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                .append("<title>Raise Complaint</title>")
                .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                .append("<link rel='stylesheet' href='/style.css'>")
                .append("</head><body>")
                .append("<div class='container mt-5'>")
                .append("<div class='card shadow-lg'>")
                .append("<div class='card-header bg-primary text-white'><h3><i class='bi bi-plus-circle'></i> Raise Complaint</h3></div>")
                .append("<div class='card-body p-4'>")
                .append("<div class='row'>")
                .append("<div class='col-md-6'>")
                .append("<h5>Complaint Form</h5>")
                .append(error != null ? "<div class='alert alert-danger'>" + error + "</div>" : "")
                .append("<form method='post' action='/raise-complaint'>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Asset Number</label><input type='text' name='assetNumber' class='form-control' required placeholder='e.g. 08091632-33'></div>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Category</label><select name='category' class='form-select'>")
                .append("<option value=''>Select Category</option>");
        for (String cat : categories) {
            sb.append("<option value='").append(cat).append("'>").append(cat).append("</option>");
        }
        sb.append("</select></div>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Priority</label><select name='priority' class='form-select'><option value='Low'>Low</option><option value='Medium' selected>Medium</option><option value='High'>High</option></select></div>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Description</label><textarea name='description' class='form-control' rows='4' required></textarea></div>")
                .append("<button type='submit' class='btn btn-primary w-100'><i class='bi bi-send'></i> Submit</button>")
                .append("</form>")
                .append("</div>")
                .append("<div class='col-md-6'>")
                // ─── Asset Numbers Box ──────────────────────────────────────
                .append("<div class='card bg-light mb-3'>")
                .append("<div class='card-header bg-secondary text-white'>📋 Asset Numbers</div>")
                .append("<div class='card-body p-2' style='max-height:200px;overflow-y:auto;'>")
                .append("<table class='table table-sm table-striped mb-0'>")
                .append("<thead><tr><th>Asset Number</th><th>Department</th><th>Zone</th></tr></thead>")
                .append("<tbody>").append(assetRows.toString()).append("</tbody>")
                .append("</table>")
                .append("</div>")
                .append("</div>")
                // ─── AI Assistant Help Box ──────────────────────────────────
                .append("<div class='card bg-light'>")
                .append("<div class='card-header bg-secondary text-white'>💡 AI Assistant – Help</div>")
                .append("<div class='card-body'>")
                .append("<p>Need help? Ask the AI Assistant below!</p>")
                .append("</div></div>")
                .append("</div>")
                .append("</div>")
                .append("</div>")
                .append("<div class='mt-3 text-center'><a href='/dashboard' class='btn btn-outline-secondary'>Back to Dashboard</a></div>")
                .append("</div></div>")
                // ─── Chat Box HTML ────────────────────────────────────────
                .append("<div id='helpToggle' style='position:fixed;bottom:20px;right:20px;z-index:9999;cursor:pointer;background:#667eea;color:white;border-radius:50%;width:60px;height:60px;display:flex;align-items:center;justify-content:center;box-shadow:0 4px 15px rgba(0,0,0,0.3);font-size:30px;transition:0.3s;'>")
                .append("💬</div>")
                .append("<div id='helpBox' style='display:none;position:fixed;bottom:90px;right:20px;width:350px;height:450px;background:white;border-radius:15px;box-shadow:0 10px 40px rgba(0,0,0,0.3);z-index:9999;display:flex;flex-direction:column;overflow:hidden;font-family:\"Segoe UI\",sans-serif;'>")
                .append("<div style='background:#667eea;color:white;padding:15px;display:flex;justify-content:space-between;align-items:center;'>")
                .append("<span><b>🤖 AI Assistant</b></span>")
                .append("<span id='closeHelp' style='cursor:pointer;font-size:20px;'>&times;</span>")
                .append("</div>")
                .append("<div id='chatMessages' style='flex:1;padding:10px;overflow-y:auto;background:#f8f9fa;font-size:14px;display:flex;flex-direction:column;gap:5px;'>")
                .append("<div style='background:#e9ecef;padding:8px 12px;border-radius:10px;align-self:flex-start;max-width:80%;'>Hello! 👋 I'm your AI assistant. Ask me about raising complaints, asset numbers, categories, priorities, or anything else.</div>")
                .append("</div>")
                .append("<div style='padding:10px;border-top:1px solid #ddd;display:flex;gap:8px;background:white;'>")
                .append("<input type='text' id='helpInput' placeholder='Ask me something...' style='flex:1;padding:8px;border:1px solid #ccc;border-radius:20px;outline:none;'>")
                .append("<button id='helpSend' style='background:#667eea;color:white;border:none;padding:8px 16px;border-radius:20px;cursor:pointer;'>Send</button>")
                .append("</div>")
                .append("</div>")
                // ─── Chat JavaScript ──────────────────────────────────────
                .append("<script>")
                .append("document.getElementById('helpToggle').addEventListener('click', function() {")
                .append("  const box = document.getElementById('helpBox');")
                .append("  box.style.display = (box.style.display === 'none' || box.style.display === '') ? 'flex' : 'none';")
                .append("});")
                .append("document.getElementById('closeHelp').addEventListener('click', function() {")
                .append("  document.getElementById('helpBox').style.display = 'none';")
                .append("});")
                .append("function addMessage(text, isUser = false) {")
                .append("  const container = document.getElementById('chatMessages');")
                .append("  const div = document.createElement('div');")
                .append("  div.style.cssText = `padding:8px 12px;border-radius:10px;max-width:80%;margin-bottom:4px;${isUser ? 'background:#667eea;color:white;align-self:flex-end;' : 'background:#e9ecef;align-self:flex-start;'}`;")
                .append("  div.textContent = text;")
                .append("  container.appendChild(div);")
                .append("  container.scrollTop = container.scrollHeight;")
                .append("}")
                .append("document.getElementById('helpSend').addEventListener('click', function() {")
                .append("  const input = document.getElementById('helpInput');")
                .append("  const msg = input.value.trim();")
                .append("  if (!msg) return;")
                .append("  addMessage(msg, true);")
                .append("  input.value = '';")
                .append("  setTimeout(() => {")
                .append("    const reply = getBotReply(msg.toLowerCase());")
                .append("    addMessage(reply);")
                .append("  }, 500);")
                .append("});")
                .append("function getBotReply(input) {")
                .append("  input = input.toLowerCase().trim();")
                .append("  if (input.includes('raise') || input.includes('complaint') || input.includes('how to complain')) {")
                .append("    return \"To raise a complaint:\\n1. Enter a valid Asset Number (e.g., 08091632-33)\\n2. Select a Category (e.g., DC Over voltage)\\n3. Choose Priority (Low/Medium/High)\\n4. Describe the issue clearly.\\n\\n💡 You can copy an asset number from the 📋 Asset Numbers box on the right.\";")
                .append("  }")
                .append("  if (input.includes('asset') || input.includes('number') || input.includes('0809')) {")
                .append("    return \"Sample asset numbers:\\n• 08091632-33 (BF-3 PCIR)\\n• 08091634-35 (SP-1 Main)\\n• 08091636-37 (TPP-2 Server)\\n\\nAll assets are listed in the 📋 Asset Numbers box on the right.\";")
                .append("  }")
                .append("  if (input.includes('category') || input.includes('type') || input.includes('dc') || input.includes('inverter')) {")
                .append("    return \"Complaint categories include:\\n• DC Over voltage\\n• Inverter Overvoltage\\n• CPU fault - trip\\n• Battery discharging\\n• Over temperature trip\\n• and more...\\n\\nChoose the one that best describes your issue.\";")
                .append("  }")
                .append("  if (input.includes('priority') || input.includes('low') || input.includes('medium') || input.includes('high')) {")
                .append("    return \"Priority levels:\\n• Low – Minor issue, no immediate action\\n• Medium – Standard response time\\n• High – Urgent, immediate attention required\";")
                .append("  }")
                .append("  if (input.includes('verify') || input.includes('pm') && input.includes('how')) {")
                .append("    return \"PM Verification steps:\\n1. Login as Coordinator\\n2. Go to 'Verify PM' from the dashboard\\n3. Review the PM tasks (20 checkboxes)\\n4. Click 'Verify' for a PM that has all tasks completed\\n5. The PM status will change to VERIFIED\";")
                .append("  }")
                .append("  if (input.includes('close') || input.includes('feedback') || input.includes('solve')) {")
                .append("    return \"To close a complaint:\\n1. Login as Service Engineer\\n2. Go to 'Open Complaints'\\n3. Click 'Close' on a complaint\\n4. Enter feedback (e.g., 'Replaced faulty capacitor, unit working fine now.')\\n5. Complaint status becomes CLOSED\";")
                .append("  }")
                .append("  if (input.includes('bill') || input.includes('billing') || input.includes('quarter')) {")
                .append("    return \"Billing is visible only to EIC.\\n1. PMs must be APPROVED before they can be billed\\n2. EIC goes to 'PM Billing' and clicks 'Mark Billed'\\n3. Billed PMs appear in 'Quarterly Billing' for the last 3 months\";")
                .append("  }")
                .append("  if (input.includes('audit') || input.includes('log') || input.includes('history')) {")
                .append("    return \"The Audit Log tracks all major actions (login, raise, close, verify, approve, bill, etc.). You can view it from the dashboard under 'Audit Log'.\";")
                .append("  }")
                .append("  return \"I'm not sure about that. Try asking about:\\n• raising a complaint\\n• asset numbers\\n• complaint categories\\n• priority levels\\n• PM verification\\n• closing a complaint\\n• billing\\n• audit log\";")
                .append("}")
                .append("document.getElementById('helpInput').addEventListener('keydown', function(e) {")
                .append("  if (e.key === 'Enter') document.getElementById('helpSend').click();")
                .append("});")
                .append("</script>")
                .append("</body></html>");
        return sb.toString();
    }

    static class MyComplaintsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            sendResponse(exchange, 200, getMyComplaintsPage(session.userId));
        }
    }

    private static String getMyComplaintsPage(long userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                .append("<title>My Complaints</title>")
                .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                .append("<link rel='stylesheet' href='/style.css'></head><body>")
                .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-primary text-white'><h3><i class='bi bi-list-ul'></i> My Complaints</h3></div><div class='card-body p-4'>")
                .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Category</th><th>Priority</th><th>Status</th><th>Feedback</th></tr></thead><tbody>");
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            String sql = "SELECT complaint_id, asset_number, category, priority, status, feedback FROM complaints WHERE raised_by_user_id = ? ORDER BY complaint_id DESC";
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, userId);
                ResultSet rs = pstmt.executeQuery();
                while (rs.next()) {
                    String status = rs.getString("status");
                    sb.append("<tr><td>").append(rs.getLong("complaint_id")).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("category"))).append("</td>")
                            .append("<td><span class='badge ").append("High".equals(rs.getString("priority")) ? "bg-danger" : "Medium".equals(rs.getString("priority")) ? "bg-warning" : "bg-info").append("'>")
                            .append(rs.getString("priority")).append("</span></td>")
                            .append("<td><span class='badge ").append("OPEN".equals(status) ? "bg-warning" : "bg-success").append("'>").append(status).append("</span></td>")
                            .append("<td>").append(htmlEscape(rs.getString("feedback"))).append("</td></tr>");
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        sb.append("</tbody></table></div><div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div></div></body></html>");
        return sb.toString();
    }

    static class OpenComplaintsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"ServiceEngineer".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            sendResponse(exchange, 200, getOpenComplaintsPage());
        }
    }

    private static String getOpenComplaintsPage() {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                .append("<title>Open Complaints</title>")
                .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                .append("<link rel='stylesheet' href='/style.css'></head><body>")
                .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-danger text-white'><h3><i class='bi bi-exclamation-triangle'></i> Open Complaints</h3></div><div class='card-body p-4'>")
                .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Category</th><th>Priority</th><th>Description</th><th>Action</th></tr></thead><tbody>");
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            String sql = "SELECT complaint_id, asset_number, category, priority, description FROM complaints WHERE status = 'OPEN' ORDER BY priority DESC, complaint_id DESC";
            try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    sb.append("<tr><td>").append(rs.getLong("complaint_id")).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("category"))).append("</td>")
                            .append("<td><span class='badge ").append("High".equals(rs.getString("priority")) ? "bg-danger" : "Medium".equals(rs.getString("priority")) ? "bg-warning" : "bg-info").append("'>")
                            .append(rs.getString("priority")).append("</span></td>")
                            .append("<td>").append(htmlEscape(rs.getString("description"))).append("</td>")
                            .append("<td><form method='post' action='/close-complaint' class='d-flex gap-2'>")
                            .append("<input type='hidden' name='complaintId' value='").append(rs.getLong("complaint_id")).append("'>")
                            .append("<input type='text' name='feedback' class='form-control form-control-sm' placeholder='Feedback' required>")
                            .append("<button type='submit' class='btn btn-success btn-sm'><i class='bi bi-check-circle'></i> Close</button>")
                            .append("</form></td></tr>");
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        sb.append("</tbody></table>")
                // ─── Chat Box for Open Complaints ────────────────────────
                .append("<div id='helpToggle' style='position:fixed;bottom:20px;right:20px;z-index:9999;cursor:pointer;background:#667eea;color:white;border-radius:50%;width:60px;height:60px;display:flex;align-items:center;justify-content:center;box-shadow:0 4px 15px rgba(0,0,0,0.3);font-size:30px;transition:0.3s;'>")
                .append("💬</div>")
                .append("<div id='helpBox' style='display:none;position:fixed;bottom:90px;right:20px;width:350px;height:450px;background:white;border-radius:15px;box-shadow:0 10px 40px rgba(0,0,0,0.3);z-index:9999;display:flex;flex-direction:column;overflow:hidden;font-family:\"Segoe UI\",sans-serif;'>")
                .append("<div style='background:#667eea;color:white;padding:15px;display:flex;justify-content:space-between;align-items:center;'>")
                .append("<span><b>🤖 AI Assistant</b></span>")
                .append("<span id='closeHelp' style='cursor:pointer;font-size:20px;'>&times;</span>")
                .append("</div>")
                .append("<div id='chatMessages' style='flex:1;padding:10px;overflow-y:auto;background:#f8f9fa;font-size:14px;display:flex;flex-direction:column;gap:5px;'>")
                .append("<div style='background:#e9ecef;padding:8px 12px;border-radius:10px;align-self:flex-start;max-width:80%;'>Hello! 👋 I'm your AI assistant. Ask me about closing complaints, feedback examples, or anything else.</div>")
                .append("</div>")
                .append("<div style='padding:10px;border-top:1px solid #ddd;display:flex;gap:8px;background:white;'>")
                .append("<input type='text' id='helpInput' placeholder='Ask me something...' style='flex:1;padding:8px;border:1px solid #ccc;border-radius:20px;outline:none;'>")
                .append("<button id='helpSend' style='background:#667eea;color:white;border:none;padding:8px 16px;border-radius:20px;cursor:pointer;'>Send</button>")
                .append("</div>")
                .append("</div>")
                .append("<script>")
                .append("document.getElementById('helpToggle').addEventListener('click', function() {")
                .append("  const box = document.getElementById('helpBox');")
                .append("  box.style.display = (box.style.display === 'none' || box.style.display === '') ? 'flex' : 'none';")
                .append("});")
                .append("document.getElementById('closeHelp').addEventListener('click', function() {")
                .append("  document.getElementById('helpBox').style.display = 'none';")
                .append("});")
                .append("function addMessage(text, isUser = false) {")
                .append("  const container = document.getElementById('chatMessages');")
                .append("  const div = document.createElement('div');")
                .append("  div.style.cssText = `padding:8px 12px;border-radius:10px;max-width:80%;margin-bottom:4px;${isUser ? 'background:#667eea;color:white;align-self:flex-end;' : 'background:#e9ecef;align-self:flex-start;'}`;")
                .append("  div.textContent = text;")
                .append("  container.appendChild(div);")
                .append("  container.scrollTop = container.scrollHeight;")
                .append("}")
                .append("document.getElementById('helpSend').addEventListener('click', function() {")
                .append("  const input = document.getElementById('helpInput');")
                .append("  const msg = input.value.trim();")
                .append("  if (!msg) return;")
                .append("  addMessage(msg, true);")
                .append("  input.value = '';")
                .append("  setTimeout(() => {")
                .append("    const reply = getBotReply(msg.toLowerCase());")
                .append("    addMessage(reply);")
                .append("  }, 500);")
                .append("});")
                .append("function getBotReply(input) {")
                .append("  if (input.includes('close') || input.includes('feedback')) {")
                .append("    return \"To close a complaint:\\n1. Login as Service Engineer.\\n2. Go to 'Open Complaints'.\\n3. Click 'Close' on a complaint.\\n4. Enter feedback (e.g., 'Replaced faulty capacitor, unit working fine now.').\\n5. Complaint status becomes CLOSED.\";")
                .append("  }")
                .append("  if (input.includes('asset')) {")
                .append("    return \"Sample asset numbers:\\n- 08091632-33 (BF-3 PCIR)\\n- 08091634-35 (SP-1 Main)\\n- 08091636-37 (TPP-2 Server)\";")
                .append("  }")
                .append("  if (input.includes('category')) {")
                .append("    return \"Complaint categories include:\\nDC Over voltage, Inverter Overvoltage, CPU fault, Battery discharging, etc.\";")
                .append("  }")
                .append("  if (input.includes('verify') || input.includes('pm')) {")
                .append("    return \"PM Verification steps:\\n1. Login as Coordinator.\\n2. Go to 'Verify PM' from the dashboard.\\n3. Review the PM tasks (20 checkboxes).\\n4. Click 'Verify' for a PM that has all tasks completed.\\n5. The PM status will change to VERIFIED.\";")
                .append("  }")
                .append("  if (input.includes('billing')) {")
                .append("    return \"Billing is visible only to EIC.\\n1. PMs must be APPROVED before they can be billed.\\n2. EIC goes to 'PM Billing' and clicks 'Mark Billed'.\\n3. Billed PMs appear in 'Quarterly Billing' for the last 3 months.\";")
                .append("  }")
                .append("  return \"I'm not sure about that. Try asking about: close complaint, asset number, category, verify PM, or billing.\";")
                .append("}")
                .append("document.getElementById('helpInput').addEventListener('keydown', function(e) {")
                .append("  if (e.key === 'Enter') document.getElementById('helpSend').click();")
                .append("});")
                .append("</script>")
                .append("<div class='mt-3 text-center'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div>")
                .append("</div></body></html>");
        return sb.toString();
    }

    static class CloseComplaintHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"ServiceEngineer".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String complaintIdStr = params.get("complaintId");
                String feedback = params.get("feedback");
                if (complaintIdStr != null && feedback != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "UPDATE complaints SET status = 'CLOSED', feedback = ?, closed_by_user_id = ? WHERE complaint_id = ? AND status = 'OPEN'";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, feedback);
                            pstmt.setLong(2, session.userId);
                            pstmt.setLong(3, Long.parseLong(complaintIdStr));
                            pstmt.executeUpdate();
                            System.out.println("✅ Complaint closed.");
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/open-complaints");
            }
        }
    }

    static class FeedbackHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String feedbackText = params.get("feedback");
                if (feedbackText != null && !feedbackText.isEmpty()) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "INSERT INTO feedback (user_id, feedback_text, created_at) VALUES (?, ?, NOW())";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setLong(1, session.userId);
                            pstmt.setString(2, feedbackText);
                            pstmt.executeUpdate();
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/dashboard"); return;
            }
            sendResponse(exchange, 200, getFeedbackPage());
        }
    }

    private static String getFeedbackPage() {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                + "<title>Feedback</title>"
                + "<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>"
                + "<link rel='stylesheet' href='/style.css'></head><body>"
                + "<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-info text-white'><h3><i class='bi bi-chat-dots'></i> Submit Feedback</h3></div><div class='card-body p-4'>"
                + "<form method='post' action='/feedback'>"
                + "<div class='mb-3'><label class='form-label'>Your Feedback</label><textarea name='feedback' class='form-control' rows='5' placeholder='Tell us how to improve...' required></textarea></div>"
                + "<button type='submit' class='btn btn-info w-100'><i class='bi bi-send'></i> Submit Feedback</button>"
                + "</form><div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div></div></div></body></html>";
    }

    static class ViewFeedbackHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }

            boolean isEIC = "EIC".equals(session.role);

            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                    .append("<title>All Feedback</title>")
                    .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                    .append("<link rel='stylesheet' href='/style.css'>")
                    .append("</head><body>")
                    .append("<div class='container mt-5'>")
                    .append("<div class='card shadow-lg'>")
                    .append("<div class='card-header bg-primary text-white'><h3><i class='bi bi-chat-dots'></i> All Feedback</h3></div>")
                    .append("<div class='card-body p-4'>")
                    .append("<table class='table table-hover'>")
                    .append("<thead><tr><th>User</th><th>Feedback</th><th>Date</th>")
                    .append(isEIC ? "<th>Action</th>" : "")
                    .append("</tr></thead><tbody>");

            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT f.feedback_id, u.name, f.feedback_text, f.created_at FROM feedback f JOIN users u ON f.user_id = u.user_id ORDER BY f.created_at DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        sb.append("<tr><td><strong>").append(htmlEscape(rs.getString("name"))).append("</strong></td>")
                                .append("<td>").append(htmlEscape(rs.getString("feedback_text"))).append("</td>")
                                .append("<td>").append(rs.getTimestamp("created_at")).append("</td>");
                        if (isEIC) {
                            sb.append("<td><form method='post' action='/delete-feedback'>")
                                    .append("<input type='hidden' name='feedbackId' value='").append(rs.getLong("feedback_id")).append("'>")
                                    .append("<button type='submit' class='btn btn-danger btn-sm'><i class='bi bi-trash'></i> Delete</button>")
                                    .append("</form></td>");
                        }
                        sb.append("</tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }

            sb.append("</tbody></table>")
                    .append("<div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back to Dashboard</a></div>")
                    .append("</div></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    static class DeleteFeedbackHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"EIC".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String feedbackIdStr = params.get("feedbackId");
                if (feedbackIdStr != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "DELETE FROM feedback WHERE feedback_id = ?";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setLong(1, Long.parseLong(feedbackIdStr));
                            int rows = pstmt.executeUpdate();
                            if (rows > 0) {
                                System.out.println("✅ Feedback " + feedbackIdStr + " deleted by EIC.");
                            } else {
                                System.out.println("❌ Feedback ID " + feedbackIdStr + " not found.");
                            }
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/view-feedback");
            }
        }
    }

    static class AssetsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
              .append("<title>Assets & Departments</title>")
              .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
              .append("<link rel='stylesheet' href='/style.css'></head><body>")
              .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-primary text-white'><h3><i class='bi bi-hdd-stack'></i> Assets & Departments</h3></div><div class='card-body p-4'>")
              .append("<div class='mb-3'><a href='/add-asset' class='btn btn-success'><i class='bi bi-plus-circle'></i> Add New Asset</a></div>")
              .append("<h4 class='mt-4'>Assets</h4>")
              .append("<table class='table table-hover'><thead><tr><th>Asset Number</th><th>Location</th><th>Department</th><th>Zone</th><th>Ratings</th></tr></thead><tbody>");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT * FROM assets ORDER BY asset_number";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        sb.append("<tr><td><strong>").append(rs.getString("asset_number")).append("</strong></td>")
                          .append("<td>").append(htmlEscape(rs.getString("location"))).append("</td>")
                          .append("<td>").append(htmlEscape(rs.getString("department"))).append("</td>")
                          .append("<td>").append(htmlEscape(rs.getString("zone"))).append("</td>")
                          .append("<td>").append(htmlEscape(rs.getString("ratings"))).append("</td></tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }
            sb.append("</tbody></table>")
              .append("<h4 class='mt-4'>Departments</h4>")
              .append("<table class='table table-hover'><thead><tr><th>Department Name</th><th>Zone</th></tr></thead><tbody>");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT DISTINCT department, zone FROM assets ORDER BY department";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        sb.append("<tr><td>").append(htmlEscape(rs.getString("department"))).append("</td>")
                          .append("<td>").append(htmlEscape(rs.getString("zone"))).append("</td></tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }
            sb.append("</tbody></table>")
              .append("<div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div>")
              .append("</div></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    static class AddAssetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String assetNumber = params.get("assetNumber");
                String location = params.get("location");
                String department = params.get("department");
                String zone = params.get("zone");
                String ratings = params.get("ratings");
                if (assetNumber != null && !assetNumber.isEmpty()) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "INSERT INTO assets (asset_number, location, department, zone, ratings) VALUES (?, ?, ?, ?, ?)";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, assetNumber);
                            pstmt.setString(2, location);
                            pstmt.setString(3, department);
                            pstmt.setString(4, zone);
                            pstmt.setString(5, ratings);
                            pstmt.executeUpdate();
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/assets"); return;
            }
            sendResponse(exchange, 200, getAddAssetPage());
        }
    }

    private static String getAddAssetPage() {
        return "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                + "<title>Add Asset</title>"
                + "<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>"
                + "<link rel='stylesheet' href='/style.css'></head><body>"
                + "<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-success text-white'><h3><i class='bi bi-plus-circle'></i> Add New Asset</h3></div><div class='card-body p-4'>"
                + "<form method='post' action='/add-asset'>"
                + "<div class='mb-3'><label class='form-label'>Asset Number</label><input type='text' name='assetNumber' class='form-control' required></div>"
                + "<div class='mb-3'><label class='form-label'>Location</label><input type='text' name='location' class='form-control'></div>"
                + "<div class='mb-3'><label class='form-label'>Department</label><input type='text' name='department' class='form-control'></div>"
                + "<div class='mb-3'><label class='form-label'>Zone</label><input type='text' name='zone' class='form-control'></div>"
                + "<div class='mb-3'><label class='form-label'>Ratings</label><input type='text' name='ratings' class='form-control'></div>"
                + "<button type='submit' class='btn btn-success w-100'><i class='bi bi-save'></i> Save Asset</button>"
                + "</form><div class='mt-3'><a href='/assets' class='btn btn-outline-secondary'>Back</a></div></div></div></body></html>";
    }

    static class PMHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            if (!"ServiceEngineer".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String assetNumber = params.get("assetNumber");
                StringBuilder completed = new StringBuilder();
                for (int i = 0; i < PM_TASKS.length; i++) {
                    String key = "task_" + i;
                    if (params.containsKey(key)) {
                        if (completed.length() > 0) completed.append(",");
                        completed.append(i);
                    }
                }
                String tasks = completed.toString();
                if (assetNumber != null && !assetNumber.isEmpty()) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String checkSql = "SELECT COUNT(*) FROM assets WHERE asset_number = ?";
                        try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                            checkStmt.setString(1, assetNumber);
                            ResultSet rs = checkStmt.executeQuery();
                            rs.next();
                            if (rs.getInt(1) == 0) {
                                sendRedirect(exchange, "/pm?error=Asset+not+found");
                                return;
                            }
                        }
                        String sql = "INSERT INTO pm (asset_number, raised_by_user_id, raised_date, tasks, status) VALUES (?, ?, CURDATE(), ?, 'RAISED')";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, assetNumber);
                            pstmt.setLong(2, session.userId);
                            pstmt.setString(3, tasks);
                            pstmt.executeUpdate();
                            System.out.println("✅ PM raised.");
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/my-pm");
                return;
            }
            String error = exchange.getRequestURI().getQuery() != null && exchange.getRequestURI().getQuery().contains("error") ? "Asset not found." : null;
            sendResponse(exchange, 200, getPMPage(error));
        }
    }

    private static String getPMPage(String error) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                .append("<title>Preventive Maintenance</title>")
                .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                .append("<link rel='stylesheet' href='/style.css'>")
                .append("</head><body>")
                .append("<div class='container mt-5'>")
                .append("<div class='card shadow-lg'>")
                .append("<div class='card-header bg-primary text-white'><h3><i class='bi bi-tools'></i> PM Entry</h3></div>")
                .append("<div class='card-body p-4'>")
                .append(error != null ? "<div class='alert alert-danger'>" + error + "</div>" : "")
                .append("<form method='post' action='/pm'>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Asset Number</label><input type='text' name='assetNumber' class='form-control' required></div>")
                .append("<div class='mb-3'><label class='form-label fw-bold'>Maintenance Tasks</label></div>")
                .append("<div class='row'>");
        for (int i = 0; i < PM_TASKS.length; i++) {
            sb.append("<div class='col-md-6 mb-2'><div class='form-check'>")
                    .append("<input class='form-check-input' type='checkbox' name='task_").append(i).append("' id='task_").append(i).append("'>")
                    .append("<label class='form-check-label' for='task_").append(i).append("'>").append(PM_TASKS[i]).append("</label>")
                    .append("</div></div>");
        }
        sb.append("</div>")
                .append("<button type='submit' class='btn btn-success w-100 mt-3'>Submit PM</button>")
                .append("</form>")
                .append("<div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div>")
                .append("</div></div></div></body></html>");
        return sb.toString();
    }

    static class MyPMHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            sendResponse(exchange, 200, getMyPMPage(session.userId));
        }
    }

    private static String getMyPMPage(long userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                .append("<title>My PM</title>")
                .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                .append("<link rel='stylesheet' href='/style.css'></head><body>")
                .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-primary text-white'><h3><i class='bi bi-clipboard-check'></i> My PM</h3></div><div class='card-body p-4'>")
                .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Date</th><th>Status</th><th>Tasks</th></tr></thead><tbody>");
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
            String sql = "SELECT pm_id, asset_number, raised_date, status, tasks FROM pm WHERE raised_by_user_id = ? ORDER BY pm_id DESC";
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, userId);
                ResultSet rs = pstmt.executeQuery();
                while (rs.next()) {
                    String tasksStr = rs.getString("tasks");
                    int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                    sb.append("<tr><td>").append(rs.getLong("pm_id")).append("</td>")
                            .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                            .append("<td>").append(rs.getDate("raised_date")).append("</td>")
                            .append("<td><span class='badge ").append(getPMStatusBadge(rs.getString("status"))).append("'>")
                            .append(rs.getString("status")).append("</span></td>")
                            .append("<td>").append(taskCount).append("/").append(PM_TASKS.length).append("</td></tr>");
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        sb.append("</tbody></table></div><div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div></div></body></html>");
        return sb.toString();
    }

    private static String getPMStatusBadge(String status) {
        switch (status) {
            case "RAISED": return "bg-warning";
            case "VERIFIED": return "bg-info";
            case "APPROVED": return "bg-success";
            case "BILLED": return "bg-primary";
            default: return "bg-secondary";
        }
    }

    static class VerifyPMHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"Coordinator".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String pmIdStr = params.get("pmId");
                if (pmIdStr != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "UPDATE pm SET status = 'VERIFIED', verified_by_user_id = ? WHERE pm_id = ? AND status = 'RAISED'";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setLong(1, session.userId);
                            pstmt.setLong(2, Long.parseLong(pmIdStr));
                            pstmt.executeUpdate();
                            System.out.println("✅ PM " + pmIdStr + " verified.");
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/verify-pm"); return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                    .append("<title>Verify PM</title>")
                    .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                    .append("<link rel='stylesheet' href='/style.css'></head><body>")
                    .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-info text-white'><h3><i class='bi bi-check-circle'></i> Verify PM</h3></div><div class='card-body p-4'>")
                    .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Date</th><th>Tasks</th><th>Action</th></tr></thead><tbody>");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT pm_id, asset_number, raised_date, tasks FROM pm WHERE status = 'RAISED' ORDER BY pm_id DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String tasksStr = rs.getString("tasks");
                        int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                        sb.append("<tr><td>").append(rs.getLong("pm_id")).append("</td>")
                                .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                                .append("<td>").append(rs.getDate("raised_date")).append("</td>")
                                .append("<td>").append(taskCount).append("/").append(PM_TASKS.length).append("</td>")
                                .append("<td><form method='post' action='/verify-pm'><input type='hidden' name='pmId' value='").append(rs.getLong("pm_id")).append("'>")
                                .append("<button type='submit' class='btn btn-success btn-sm'><i class='bi bi-check'></i> Verify</button></form></td></tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }
            sb.append("</tbody></table></div><div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    static class ApprovePMHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"In-charge".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String pmIdStr = params.get("pmId");
                if (pmIdStr != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "UPDATE pm SET status = 'APPROVED', approved_by_user_id = ? WHERE pm_id = ? AND status = 'VERIFIED'";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setLong(1, session.userId);
                            pstmt.setLong(2, Long.parseLong(pmIdStr));
                            pstmt.executeUpdate();
                            System.out.println("✅ PM " + pmIdStr + " approved.");
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                }
                sendRedirect(exchange, "/approve-pm"); return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                    .append("<title>Approve PM</title>")
                    .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                    .append("<link rel='stylesheet' href='/style.css'></head><body>")
                    .append("<div class='container mt-5'><div class='card shadow-lg'><div class='card-header bg-success text-white'><h3><i class='bi bi-check2-circle'></i> Approve PM</h3></div><div class='card-body p-4'>")
                    .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Date</th><th>Tasks</th><th>Action</th></tr></thead><tbody>");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT pm_id, asset_number, raised_date, tasks FROM pm WHERE status = 'VERIFIED' ORDER BY pm_id DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String tasksStr = rs.getString("tasks");
                        int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                        sb.append("<tr><td>").append(rs.getLong("pm_id")).append("</td>")
                                .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                                .append("<td>").append(rs.getDate("raised_date")).append("</td>")
                                .append("<td>").append(taskCount).append("/").append(PM_TASKS.length).append("</td>")
                                .append("<td><form method='post' action='/approve-pm'><input type='hidden' name='pmId' value='").append(rs.getLong("pm_id")).append("'>")
                                .append("<button type='submit' class='btn btn-success btn-sm'><i class='bi bi-check'></i> Approve</button></form></td></tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }
            sb.append("</tbody></table></div><div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    static class PMBillingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"EIC".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }

            if ("POST".equals(exchange.getRequestMethod())) {
                String body = readBody(exchange);
                Map<String, String> params = parseFormData(body);
                String pmIdStr = params.get("pmId");
                if (pmIdStr != null) {
                    try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                        String sql = "UPDATE pm SET status = 'BILLED', billed_by_user_id = ?, billed_date = CURDATE() WHERE pm_id = ? AND status = 'APPROVED'";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setLong(1, session.userId);
                            pstmt.setLong(2, Long.parseLong(pmIdStr));
                            int rows = pstmt.executeUpdate();
                            if (rows > 0) {
                                System.out.println("✅ PM " + pmIdStr + " marked as billed on " + LocalDate.now());
                            } else {
                                System.out.println("❌ PM " + pmIdStr + " could not be billed (not APPROVED or already BILLED).");
                            }
                        }
                    } catch (SQLException e) { 
                        System.err.println("❌ SQL Error in PMBilling: " + e.getMessage());
                        e.printStackTrace(); 
                    }
                }
                sendRedirect(exchange, "/pm-billing"); return;
            }

            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                    .append("<title>PM Billing</title>")
                    .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                    .append("<link rel='stylesheet' href='/style.css'>")
                    .append("</head><body>")
                    .append("<div class='container mt-5'>")
                    .append("<div class='card shadow-lg'>")
                    .append("<div class='card-header bg-primary text-white'><h3><i class='bi bi-currency-dollar'></i> PM Billing</h3></div>")
                    .append("<div class='card-body p-4'>")
                    .append("<table class='table table-hover'><thead><tr><th>ID</th><th>Asset</th><th>Date</th><th>Tasks</th><th>Action</th></tr></thead><tbody>");

            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT pm_id, asset_number, raised_date, tasks FROM pm WHERE status = 'APPROVED' ORDER BY pm_id DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String tasksStr = rs.getString("tasks");
                        int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                        sb.append("<tr><td>").append(rs.getLong("pm_id")).append("</td>")
                                .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                                .append("<td>").append(rs.getDate("raised_date")).append("</td>")
                                .append("<td>").append(taskCount).append("/").append(PM_TASKS.length).append("</td>")
                                .append("<td><form method='post' action='/pm-billing'>")
                                .append("<input type='hidden' name='pmId' value='").append(rs.getLong("pm_id")).append("'>")
                                .append("<button type='submit' class='btn btn-success btn-sm'><i class='bi bi-check-circle'></i> Mark Billed</button>")
                                .append("</form></td></tr>");
                    }
                }
            } catch (SQLException e) { 
                System.err.println("❌ SQL Error in PMBilling display: " + e.getMessage());
                e.printStackTrace(); 
            }

            sb.append("</tbody></table>")
                    .append("<div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back</a></div>")
                    .append("</div></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    static class BillingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null) { sendRedirect(exchange, "/login"); return; }
            if (!"EIC".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }

            String query = exchange.getRequestURI().getQuery();
            boolean showAll = query != null && query.contains("showAll=true");

            int approvedCount = 0, billedCount = 0;
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql1 = "SELECT COUNT(*) FROM pm WHERE status = 'APPROVED'";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql1)) {
                    if (rs.next()) approvedCount = rs.getInt(1);
                }
                String sql2 = "SELECT COUNT(*) FROM pm WHERE status = 'BILLED'";
                if (!showAll) {
                    sql2 += " AND billed_date >= DATE_SUB(CURDATE(), INTERVAL 3 MONTH)";
                }
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql2)) {
                    if (rs.next()) billedCount = rs.getInt(1);
                }
            } catch (SQLException e) { e.printStackTrace(); }

            double progress = (approvedCount > 0) ? (double) billedCount / approvedCount * 100 : 0;

            StringBuilder sb = new StringBuilder();
            sb.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>")
                    .append("<title>Quarterly Billing</title>")
                    .append("<link href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css' rel='stylesheet'>")
                    .append("<link rel='stylesheet' href='/style.css'>")
                    .append("</head><body>")
                    .append("<div class='container mt-5'>")
                    .append("<div class='card shadow-lg'>")
                    .append("<div class='card-header bg-primary text-white'><h3><i class='bi bi-piggy-bank'></i> Quarterly Billing</h3></div>")
                    .append("<div class='card-body p-4'>")
                    .append("<h4>Current Quarter: ").append(getCurrentQuarter()).append("</h4>")
                    .append("<div class='mb-3'>")
                    .append("<form method='get' action='/billing'>")
                    .append("<div class='form-check'>")
                    .append("<input class='form-check-input' type='checkbox' name='showAll' id='showAll' value='true' ")
                    .append(showAll ? "checked" : "")
                    .append(" onchange='this.form.submit()'>")
                    .append("<label class='form-check-label' for='showAll'>Show All Billed PMs (ignore 3‑month filter)</label>")
                    .append("</div>")
                    .append("</form>")
                    .append("</div>")
                    .append("<div class='mb-4'>")
                    .append("<label><strong>Billing Progress:</strong> ").append(String.format("%.1f", progress)).append("%</label>")
                    .append("<div class='progress' style='height:30px;'>")
                    .append("<div class='progress-bar bg-success' style='width:").append(progress).append("%;'>")
                    .append(String.format("%.1f", progress)).append("%")
                    .append("</div>")
                    .append("</div>")
                    .append("</div>")
                    .append("<table class='table table-hover'><thead><tr><th>PM ID</th><th>Asset</th><th>Raised Date</th><th>Billed Date</th><th>Tasks</th><th>Status</th></tr></thead><tbody>");
            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT pm_id, asset_number, raised_date, billed_date, tasks, status FROM pm WHERE status = 'BILLED'";
                if (!showAll) {
                    sql += " AND billed_date >= DATE_SUB(CURDATE(), INTERVAL 3 MONTH)";
                }
                sql += " ORDER BY billed_date DESC, pm_id DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String tasksStr = rs.getString("tasks");
                        int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                        sb.append("<tr><td>").append(rs.getLong("pm_id")).append("</td>")
                                .append("<td>").append(htmlEscape(rs.getString("asset_number"))).append("</td>")
                                .append("<td>").append(rs.getDate("raised_date")).append("</td>")
                                .append("<td>").append(rs.getDate("billed_date")).append("</td>")
                                .append("<td>").append(taskCount).append("/").append(PM_TASKS.length).append("</td>")
                                .append("<td><span class='badge bg-primary'>").append(rs.getString("status")).append("</span></td></tr>");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }
            sb.append("</tbody></table>")
                    .append("<div class='mt-3'><a href='/download-billing' class='btn btn-success'><i class='bi bi-download'></i> Download Billing Data (CSV)</a></div>")
                    .append("<div class='mt-3'><a href='/dashboard' class='btn btn-outline-secondary'>Back to Dashboard</a></div>")
                    .append("</div></div></div></body></html>");
            sendResponse(exchange, 200, sb.toString());
        }
    }

    private static String getCurrentQuarter() {
        LocalDate now = LocalDate.now();
        int month = now.getMonthValue();
        int year = now.getYear();
        int quarter = (month - 1) / 3 + 1;
        return "Q" + quarter + " " + year;
    }

    static class DownloadBillingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Session session = getSession(exchange);
            if (session == null || !"EIC".equals(session.role)) {
                sendRedirect(exchange, "/dashboard"); return;
            }

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            StringBuilder csv = new StringBuilder();
            csv.append("PM ID,Asset Number,Raised Date,Billed Date,Tasks Completed,Total Tasks,Status,Download Timestamp\n");

            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS)) {
                String sql = "SELECT pm_id, asset_number, raised_date, billed_date, tasks, status FROM pm WHERE status = 'BILLED' AND billed_date >= DATE_SUB(CURDATE(), INTERVAL 3 MONTH) ORDER BY billed_date DESC";
                try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        String tasksStr = rs.getString("tasks");
                        int taskCount = tasksStr == null || tasksStr.isEmpty() ? 0 : tasksStr.split(",").length;
                        csv.append(rs.getLong("pm_id")).append(",")
                           .append(rs.getString("asset_number")).append(",")
                           .append(rs.getDate("raised_date")).append(",")
                           .append(rs.getDate("billed_date")).append(",")
                           .append(taskCount).append(",")
                           .append(PM_TASKS.length).append(",")
                           .append(rs.getString("status")).append(",")
                           .append(timestamp).append("\n");
                    }
                }
            } catch (SQLException e) { e.printStackTrace(); }

            exchange.getResponseHeaders().set("Content-Type", "text/csv");
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=billing_data_" + timestamp + ".csv");
            byte[] bytes = csv.toString().getBytes("UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        }
    }

    static class LogoutHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            clearSession(exchange);
            sendRedirect(exchange, "/login");
        }
    }

    static class CSSHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String css = 
                "/* ─── Global Animations ─── */\n"
                + "@keyframes fadeInUp { from { opacity:0; transform:translateY(30px); } to { opacity:1; transform:translateY(0); } }\n"
                + "@keyframes slideInLeft { from { transform:translateX(-30px); opacity:0; } to { transform:translateX(0); opacity:1; } }\n"
                + "@keyframes pulseGlow { 0% { box-shadow:0 0 5px rgba(52,152,219,0.3); } 50% { box-shadow:0 0 25px rgba(52,152,219,0.6); } 100% { box-shadow:0 0 5px rgba(52,152,219,0.3); } }\n"
                + "@keyframes shimmer { 0% { background-position:-200px 0; } 100% { background-position:200px 0; } }\n"
                + "\n"
                + "body { font-family: 'Segoe UI', Arial, sans-serif; background: #f4f6f9; transition: background 0.3s, color 0.3s; }\n"
                + ".sidebar { background: #2c3e50 !important; min-height: 100vh; transition: background 0.3s; }\n"
                + ".nav-link { color: #bdc3c7 !important; transition: all 0.3s ease; }\n"
                + ".nav-link:hover, .nav-link.active { color: #fff !important; background: #34495e; transform: translateX(5px); }\n"
                + "\n"
                + "/* ─── Card Animations ─── */\n"
                + ".card { border: none; animation: fadeInUp 0.6s ease-out; transition: transform 0.3s ease, box-shadow 0.3s ease; }\n"
                + ".card:hover { transform: translateY(-5px); box-shadow: 0 10px 30px rgba(0,0,0,0.15); }\n"
                + ".card-header { background: linear-gradient(135deg, #667eea, #764ba2); color: #fff; }\n"
                + "\n"
                + "/* ─── Stat Cards ─── */\n"
                + ".stat-card { transition: transform 0.2s, box-shadow 0.2s; animation: fadeInUp 0.8s ease-out; }\n"
                + ".stat-card:hover { transform: scale(1.05); box-shadow: 0 8px 25px rgba(0,0,0,0.2); }\n"
                + "\n"
                + "/* ─── Table Animations ─── */\n"
                + ".table-hover tbody tr { transition: background 0.3s, transform 0.2s; animation: fadeInUp 0.5s ease-out; }\n"
                + ".table-hover tbody tr:hover { background: rgba(52,152,219,0.08); transform: scale(1.01); }\n"
                + "\n"
                + "/* ─── Buttons ─── */\n"
                + ".btn { transition: all 0.3s ease; position: relative; overflow: hidden; }\n"
                + ".btn:hover { transform: scale(1.05); box-shadow: 0 5px 15px rgba(0,0,0,0.2); }\n"
                + ".btn-primary { background: #667eea; border: none; }\n"
                + ".btn-primary:hover { background: #5b6cdb; }\n"
                + ".btn-success { background: #27ae60; border: none; }\n"
                + ".btn-info { background: #3498db; border: none; }\n"
                + ".btn-warning { background: #f39c12; border: none; }\n"
                + "\n"
                + "/* ─── Progress Bar ─── */\n"
                + ".progress { animation: fadeInUp 0.7s ease-out; border-radius: 10px; }\n"
                + ".progress-bar { transition: width 0.5s ease; border-radius: 10px; }\n"
                + "\n"
                + "/* ─── Dark Mode ─── */\n"
                + "body.dark-mode { background: #1a1a2e; color: #f0f0f0; }\n"
                + "body.dark-mode .sidebar { background: #0f0f1a !important; }\n"
                + "body.dark-mode .card-header { background: linear-gradient(135deg, #2c3e50, #34495e); }\n"
                + "body.dark-mode .card { background: #2c3e50; border-color: #34495e; }\n"
                + "body.dark-mode .btn-primary { background: #3498db; }\n"
                + "body.dark-mode .btn-primary:hover { background: #2980b9; }\n"
                + "body.dark-mode .btn-success { background: #27ae60; }\n"
                + "body.dark-mode .btn-info { background: #3498db; }\n"
                + "body.dark-mode .btn-warning { background: #f39c12; }\n"
                + "body.dark-mode .glass-card { background: rgba(0,0,0,0.5); border-color: #34495e; }\n"
                + "body.dark-mode .glass-card input, body.dark-mode .glass-card select { background: rgba(0,0,0,0.4); color: #f0f0f0; }\n"
                + "body.dark-mode .glass-card .btn { background: #3498db; color: #fff; }\n"
                + "body.dark-mode .glass-card .btn:hover { background: #2980b9; }\n"
                + "body.dark-mode .table { color: #f0f0f0; }\n"
                + "body.dark-mode .table-hover tbody tr:hover { color: #f0f0f0; background: #34495e; }\n"
                + "body.dark-mode .card.bg-light { background: #2c3e50 !important; color: #f0f0f0; }\n"
                + "body.dark-mode .card.bg-light .card-header { background: #34495e; color: #f0f0f0; }";
            exchange.getResponseHeaders().set("Content-Type", "text/css; charset=UTF-8");
            byte[] bytes = css.getBytes("UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        }
    }
}