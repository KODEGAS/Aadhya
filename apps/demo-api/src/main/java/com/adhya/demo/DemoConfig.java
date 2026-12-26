package com.adhya.demo;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
class DemoConfig {
    @Bean(destroyMethod = "close")
    @Profile("!care-operations")
    HikariDataSource clinicalSource(@Value("${adhya.clinical-db}") String url,
                                    @Value("${adhya.clinical-db-user}") String user,
                                    @Value("${adhya.clinical-db-password}") String password) {
        return source("clinical", url, user, password);
    }

    @Bean(destroyMethod = "close")
    @Profile("!clinical")
    HikariDataSource opsSource(@Value("${adhya.ops-db}") String url,
                               @Value("${adhya.ops-db-user}") String user,
                               @Value("${adhya.ops-db-password}") String password) {
        return source("ops", url, user, password);
    }

    @Bean @Profile("!care-operations")
    Store clinicalStore(HikariDataSource clinicalSource) { return store(clinicalSource); }

    @Bean @Profile("!clinical")
    Store opsStore(HikariDataSource opsSource) { return store(opsSource); }

    private static HikariDataSource source(String owner, String url, String user, String password) {
        var source = new HikariDataSource();
        source.setJdbcUrl(url);
        source.setUsername(user);
        source.setPassword(password);
        source.setPoolName("adhya-" + owner);
        source.setMaximumPoolSize(5);
        Flyway.configure().dataSource(source).locations("classpath:db/" + owner).load().migrate();
        return source;
    }

    private static Store store(HikariDataSource source) {
        return new Store(JdbcClient.create(source),
            new TransactionTemplate(new DataSourceTransactionManager(source)));
    }

    record Store(JdbcClient db, TransactionTemplate tx) {}
}
