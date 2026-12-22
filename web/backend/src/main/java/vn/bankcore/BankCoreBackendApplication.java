package vn.bankcore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
public class BankCoreBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankCoreBackendApplication.class, args);
    }
}
