# Credit Card Bill Generator with Reward Points Tracker

A Java web app that generates a monthly credit card bill: credit limit checks,
category-based reward points, points redemption, interest, late fee, GST,
total due and minimum due.

- `CreditCardApp.java` – backend (Java built-in HttpServer, no libraries)
- `CreditCardBill.html` – frontend; it sends every action to `POST /api/bill` and shows what the Java backend calculates

## Run locally
```
javac CreditCardApp.java
java CreditCardApp
```
Then open http://localhost:8080
