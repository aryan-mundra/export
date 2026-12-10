package com.bnpp.export;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.task.DelegatingSecurityContextAsyncTaskExecutor;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.Executor;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableAsync
public class ExportApplication {

    private static final Logger log = LoggerFactory.getLogger(ExportApplication.class);

    /**
     * Starts the module. {@code java -jar export-module.jar hash-password} instead prints the BCrypt hash of a password
     * typed in (or given on standard input), for db/oracle/create-user.sql, and starts nothing.
     */
    public static void main(String[] args) throws IOException {
        if (args.length > 0 && "hash-password".equals(args[0])) {
            System.out.println(hashPassword());
            return;
        }
        SpringApplication.run(ExportApplication.class, args);
    }

    private static String hashPassword() throws IOException {
        Console console = System.console();
        String password;
        if (console != null) {
            char[] typed = console.readPassword("Password: ");
            password = typed == null ? "" : new String(typed);
        } else {
            password = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("No password given");
        }
        return new BCryptPasswordEncoder().encode(password);
    }

    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(6);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("export-job-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        // Carry the signed-in user into background export runs so audit rows name who started them.
        return new DelegatingSecurityContextAsyncTaskExecutor(executor);
    }

    @Bean
    public CommandLineRunner startup(Environment environment) {
        return args -> log.info("REGLISS Export Module ready on port {} (profiles={})",
                environment.getProperty("local.server.port", environment.getProperty("server.port", "8082")),
                Arrays.toString(environment.getActiveProfiles()));
    }
}
