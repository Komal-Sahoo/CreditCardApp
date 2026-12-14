import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

// Spending categories with reward points per Rs 100
enum Category {
    DINING(5), TRAVEL(4), GROCERY(2), FUEL(0), SHOPPING(1);

    final int pointsPer100;

    Category(int pointsPer100) {
        this.pointsPer100 = pointsPer100;
    }
}

// Custom exception for invalid card details or transactions
class InvalidTransactionException extends Exception {
    InvalidTransactionException(String message) {
        super(message);
    }
}

// Interface for anything that can produce a bill
interface Billable {
    void calculateBill();
    void displayStatement();
}

// Credit card with billing and reward logic
class CreditCard implements Billable {
    private String cardNumber, holderName;
    private double creditLimit, previousBalance, paymentMade;
    private double purchases = 0, rewardCredit = 0;
    private int rewardPoints = 0;
    private double interest, lateFee, gst, totalDue, minDue;

    CreditCard(String cardNumber, String holderName, double creditLimit,
               double previousBalance, double paymentMade) throws InvalidTransactionException {
        if (!cardNumber.matches("\\d{16}"))
            throw new InvalidTransactionException("Card number must be 16 digits.");
        if (creditLimit <= 0 || previousBalance < 0 || paymentMade < 0)
            throw new InvalidTransactionException("Limit, balance and payment cannot be negative.");
        this.cardNumber = cardNumber;
        this.holderName = holderName;
        this.creditLimit = creditLimit;
        this.previousBalance = previousBalance;
        this.paymentMade = paymentMade;
    }

    double outstanding() {
        return previousBalance - paymentMade + purchases - rewardCredit;
    }

    // Returns reward points earned, or throws if the purchase is declined
    int addPurchase(Category category, double amount) throws InvalidTransactionException {
        if (amount <= 0)
            throw new InvalidTransactionException("Amount must be positive.");
        double available = creditLimit - outstanding();
        if (amount > available)
            throw new InvalidTransactionException(String.format(Locale.US,
                    "Declined: credit limit exceeded (available Rs %.2f).", available));
        purchases += amount;
        int earned = (int) (amount / 100) * category.pointsPer100;
        rewardPoints += earned;
        return earned;
    }

    boolean isNearLimit() {
        return outstanding() >= 0.8 * creditLimit;
    }

    void redeemPoints(int points) throws InvalidTransactionException {
        if (points < 0 || points > rewardPoints)
            throw new InvalidTransactionException("Only " + rewardPoints + " points available.");
        rewardPoints -= points;
        rewardCredit = points * 0.25;   // 1 point = Rs 0.25
    }

    public void calculateBill() {
        double carried = previousBalance - paymentMade;
        double lastMinDue = Math.max(200, previousBalance * 0.05);

        interest = Math.max(0, carried) * 0.035;                         // 3.5% per month
        lateFee = (previousBalance > 0 && paymentMade < lastMinDue) ? 500 : 0;
        gst = (interest + lateFee) * 0.18;                               // 18% GST on charges
        totalDue = Math.max(0, carried + purchases - rewardCredit + interest + lateFee + gst);
        minDue = Math.min(totalDue, Math.max(200, totalDue * 0.05));     // 5% or Rs 200
    }

    // Prints the statement in the server console (log of every bill generated)
    public void displayStatement() {
        System.out.println("\n============ CREDIT CARD STATEMENT ============");
        System.out.println("Card Holder : " + holderName);
        System.out.println("Card Number : XXXX-XXXX-XXXX-" + cardNumber.substring(12));
        System.out.printf(Locale.US, "Total Due   : %.2f%n", totalDue);
        System.out.printf(Locale.US, "Minimum Due : %.2f%n", minDue);
        System.out.println("Reward Pts  : " + rewardPoints);
        System.out.println("===============================================");
    }

    // Bill details as JSON for the frontend
    String toJson() {
        return String.format(Locale.US,
            "\"previousBalance\":%.2f,\"paymentMade\":%.2f,\"purchases\":%.2f,\"rewardCredit\":%.2f," +
            "\"interest\":%.2f,\"lateFee\":%.2f,\"gst\":%.2f,\"totalDue\":%.2f,\"minDue\":%.2f," +
            "\"creditLimit\":%.2f,\"outstanding\":%.2f,\"rewardPoints\":%d,\"dueDate\":\"%s\"",
            previousBalance, paymentMade, purchases, rewardCredit, interest, lateFee, gst,
            totalDue, minDue, creditLimit, Math.max(0, outstanding()), rewardPoints,
            LocalDate.now().plusDays(20));
    }
}

// Background thread that tracks how long the server has been running
class SessionTracker extends Thread {
    private volatile boolean active = true;
    private long startTime = System.currentTimeMillis();

    SessionTracker(String name) {
        super(name);
        setDaemon(true);
        start();
    }

    public void run() {
        while (active) {
            try { Thread.sleep(500); } catch (InterruptedException e) { break; }
        }
    }

    void stopTracker() {
        active = false;
        interrupt();
        long elapsed = (System.currentTimeMillis() - startTime) / 1000;
        System.out.println("[System]: Session duration: " + elapsed + "s (" + getName() + " completed)");
    }
}

// Main program: a small web server
public class CreditCardApp {
    // Hosting sites (like Render) give the port in the PORT variable; 8080 when run locally
    static final int PORT = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

    public static void main(String[] args) throws IOException {
        SessionTracker tracker = new SessionTracker("MonitorThread");
        Runtime.getRuntime().addShutdownHook(new Thread(tracker::stopTracker));

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", CreditCardApp::servePage);
        server.createContext("/api/bill", CreditCardApp::handleBill);
        server.start();

        System.out.println("===============================================");
        System.out.println("   CREDIT CARD BILL & REWARD POINTS SERVER     ");
        System.out.println("   Open http://localhost:" + PORT + " in your browser");
        System.out.println("   Press Ctrl + C to stop");
        System.out.println("===============================================");
    }

    // GET /  ->  sends CreditCardBill.html from the same folder
    static void servePage(HttpExchange ex) throws IOException {
        Path page = Paths.get("CreditCardBill.html");
        if (Files.exists(page)) {
            send(ex, 200, "text/html", new String(Files.readAllBytes(page), StandardCharsets.UTF_8));
        } else {
            send(ex, 404, "text/plain", "CreditCardBill.html not found. Keep it in the same folder as CreditCardApp.java.");
        }
    }

    // POST /api/bill  ->  validates everything and returns the bill as JSON
    static void handleBill(HttpExchange ex) throws IOException {
        if (ex.getRequestMethod().equals("OPTIONS")) { send(ex, 204, "text/plain", ""); return; }

        Map<String, String> p = parseForm(readBody(ex.getRequestBody()));
        StringBuilder json = new StringBuilder("{");

        try {
            CreditCard card = new CreditCard(p.getOrDefault("number", ""), p.getOrDefault("name", ""),
                    num(p, "limit"), num(p, "prev"), num(p, "pay"));

            // Transactions come as "DINING:2400;TRAVEL:15000"
            json.append("\"ok\":true,\"txns\":[");
            String txns = p.getOrDefault("txns", "");
            boolean first = true;
            for (String t : txns.isEmpty() ? new String[0] : txns.split(";")) {
                String[] parts = t.split(":");
                String cat = parts[0];
                double amount = parts.length > 1 ? Double.parseDouble(parts[1]) : 0;
                String status;
                try {
                    int pts = card.addPurchase(Category.valueOf(cat), amount);
                    status = "\"approved\":true,\"points\":" + pts + ",\"message\":\"Approved! +" + pts + " reward points.\"";
                } catch (InvalidTransactionException e) {
                    status = "\"approved\":false,\"points\":0,\"message\":\"" + esc(e.getMessage()) + "\"";
                } catch (IllegalArgumentException e) {
                    status = "\"approved\":false,\"points\":0,\"message\":\"Invalid category.\"";
                }
                json.append(first ? "" : ",").append(String.format(Locale.US,
                        "{\"category\":\"%s\",\"amount\":%.2f,%s}", esc(cat), amount, status));
                first = false;
            }
            json.append("],\"nearLimit\":").append(card.isNearLimit());

            // Reward points redemption
            try {
                card.redeemPoints((int) num(p, "redeem"));
                json.append(",\"redeemError\":null");
            } catch (InvalidTransactionException e) {
                json.append(",\"redeemError\":\"").append(esc(e.getMessage())).append("\"");
            }

            card.calculateBill();
            if ("true".equals(p.get("final"))) card.displayStatement();
            json.append(",").append(card.toJson());

        } catch (InvalidTransactionException e) {
            json.append("\"ok\":false,\"error\":\"").append(esc(e.getMessage())).append("\"");
        } catch (NumberFormatException e) {
            json.append("\"ok\":false,\"error\":\"Please enter valid numbers.\"");
        }

        send(ex, 200, "application/json", json.append("}").toString());
    }

    // ---------- Small helpers ----------
    static Map<String, String> parseForm(String body) {
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2)
                map.put(decode(kv[0]), decode(kv[1]));
        }
        return map;
    }

    // Works on Java 8 (URLDecoder.decode(String, Charset) needs Java 10+)
    static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    // Works on Java 8 (InputStream.readAllBytes needs Java 9+)
    static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    static double num(Map<String, String> p, String key) {
        String v = p.getOrDefault(key, "0").trim();
        return v.isEmpty() ? 0 : Double.parseDouble(v);
    }

    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=UTF-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        ex.sendResponseHeaders(code, code == 204 ? -1 : bytes.length);
        if (code != 204) try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        ex.close();
    }
}
