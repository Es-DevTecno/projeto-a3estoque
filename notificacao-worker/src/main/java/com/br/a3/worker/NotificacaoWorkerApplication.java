package com.br.a3.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NotificacaoWorkerApplication {

	public static void main(String[] args) {
		SpringApplication.run(NotificacaoWorkerApplication.class, args);
	}

}
