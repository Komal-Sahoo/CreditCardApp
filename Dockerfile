# Builds and runs the Java server
FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY CreditCardApp.java CreditCardBill.html ./
RUN javac CreditCardApp.java
EXPOSE 8080
CMD ["java", "CreditCardApp"]
