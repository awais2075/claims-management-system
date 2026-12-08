package com.claims.backend;

import org.springframework.boot.SpringApplication;

public class TestClaimsBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(ClaimsBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
