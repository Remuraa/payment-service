package com.estudos.paymentservice.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.mysql.MySQLContainer;

/** Sobe a aplicação inteira contra um MySQL real. Container único, reaproveitado por todas as classes. */
@SpringBootTest
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("payment_db");

    static {
        MYSQL.start();
    }
}
