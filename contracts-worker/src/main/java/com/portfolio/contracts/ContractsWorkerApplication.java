package com.portfolio.contracts;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ContractsWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContractsWorkerApplication.class, args);
    }
}
