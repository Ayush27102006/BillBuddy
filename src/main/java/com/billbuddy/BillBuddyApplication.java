package com.billbuddy;

import com.billbuddy.util.DBConnection;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point of the website.
 *
 * <p>{@code DataSourceAutoConfiguration} is excluded on purpose: the project uses
 * its own plain-JDBC {@link DBConnection} (HikariCP) so the console application
 * and the web application share exactly the same data-access layer. There is no
 * Hibernate/JPA anywhere.</p>
 */
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
@EnableScheduling
public class BillBuddyApplication {

    public static void main(String[] args) {
        SpringApplication.run(BillBuddyApplication.class, args);
        System.out.println();
        System.out.println("  BillBuddy web server started");
        System.out.println("  Console version       ->  mvn compile exec:java");
        System.out.println();
    }
}
