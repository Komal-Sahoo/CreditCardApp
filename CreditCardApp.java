import java.time.LocalDate;
import java.util.Scanner;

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

    void addPurchase(Category category, double amount) throws InvalidTransactionException {
        double outstanding = previousBalance - paymentMade + purchases;
        if (amount <= 0)
            throw new InvalidTransactionException("Amount must be positive.");
        if (amount > creditLimit - outstanding)
            throw new InvalidTransactionException("Declined: credit limit exceeded.");

        purchases += amount;
        int earned = (int) (amount / 100) * category.pointsPer100;
        rewardPoints += earned;
        System.out.println("Approved! +" + earned + " reward points");

        if (outstanding + amount >= 0.8 * creditLimit)
            System.out.println("WARNING: More than 80% of credit limit used!");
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

    public void displayStatement() {
        System.out.println("\n============ CREDIT CARD STATEMENT ============");
        System.out.println("Card Holder     : " + holderName);
        System.out.println("Card Number     : XXXX-XXXX-XXXX-" + cardNumber.substring(12));
        System.out.println("Due Date        : " + LocalDate.now().plusDays(20));
        System.out.println("-----------------------------------------------");
        System.out.printf("Previous Balance: %.2f%n", previousBalance);
        System.out.printf("Payment Made    : %.2f%n", paymentMade);
        System.out.printf("New Purchases   : %.2f%n", purchases);
        System.out.printf("Reward Credit   : %.2f%n", rewardCredit);
        System.out.printf("Interest (3.5%%) : %.2f%n", interest);
        System.out.printf("Late Fee        : %.2f%n", lateFee);
        System.out.printf("GST (18%%)       : %.2f%n", gst);
        System.out.println("-----------------------------------------------");
        System.out.printf("TOTAL DUE       : %.2f%n", totalDue);
        System.out.printf("MINIMUM DUE     : %.2f%n", minDue);
        System.out.printf("Available Limit : %.2f%n", Math.max(0, creditLimit - totalDue));
        System.out.println("Reward Points   : " + rewardPoints);
        System.out.println("===============================================");
    }
}

// Background thread that tracks how long the session runs
class SessionTracker extends Thread {
    private volatile boolean active = true;
    private long startTime = System.currentTimeMillis();

    SessionTracker(String name) {
        super(name);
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

// Main program
public class CreditCardApp {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        SessionTracker tracker = new SessionTracker("MonitorThread");

        System.out.println("===============================================");
        System.out.println("   CREDIT CARD BILL & REWARD POINTS SYSTEM     ");
        System.out.println("===============================================");

        try {
            System.out.print("Enter Card Holder Name: ");
            String name = sc.nextLine().trim();
            System.out.print("Enter 16-digit Card Number: ");
            String number = sc.nextLine().trim();
            System.out.print("Enter Credit Limit: ");
            double limit = sc.nextDouble();
            System.out.print("Enter Previous Balance: ");
            double prevBalance = sc.nextDouble();
            System.out.print("Enter Payment Made: ");
            double payment = sc.nextDouble();

            CreditCard card = new CreditCard(number, name, limit, prevBalance, payment);

            System.out.print("Number of transactions: ");
            int n = sc.nextInt();
            for (int i = 1; i <= n; i++) {
                System.out.print("\nTxn " + i + " Category (DINING/TRAVEL/GROCERY/FUEL/SHOPPING): ");
                String cat = sc.next().toUpperCase();
                System.out.print("Amount: ");
                double amount = sc.nextDouble();
                try {
                    card.addPurchase(Category.valueOf(cat), amount);
                } catch (InvalidTransactionException e) {
                    System.out.println(e.getMessage());
                } catch (IllegalArgumentException e) {
                    System.out.println("Invalid category. Transaction skipped.");
                }
            }

            System.out.print("\nPoints to redeem (0 to skip): ");
            card.redeemPoints(sc.nextInt());

            card.calculateBill();
            card.displayStatement();

        } catch (InvalidTransactionException e) {
            System.out.println("Error: " + e.getMessage());
        } catch (Exception e) {
            System.out.println("Error: Invalid input format.");
        } finally {
            tracker.stopTracker();
            sc.close();
        }
    }
}
