package com.rishik.fileuploadsystem;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(exclude = {SecurityAutoConfiguration.class})
@EnableAsync
public class FileuploadsystemApplication {

	public static void main(String[] args) {
		SpringApplication.run(FileuploadsystemApplication.class, args);
	}

}
