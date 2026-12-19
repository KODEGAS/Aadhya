package com.adhya.demo;

import com.adhya.demo.DemoConfig.Store;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!care-operations")
class DemoEventWorker {
    private final String topic;
    private final Store clinical;
    private final KafkaTemplate<String, String> kafka;
    private final Admin broker;

    DemoEventWorker(@Qualifier("clinicalStore") Store clinical, KafkaTemplate<String, String> kafka, Admin broker,
                    @Value("${adhya.events-topic}") String topic) {
        this.clinical = clinical;
        this.kafka = kafka;
        this.broker = broker;
        this.topic = topic;
    }

    @Bean static NewTopic eventsTopic(@Value("${adhya.events-topic}") String topic) {
        return TopicBuilder.name(topic).partitions(1).replicas(1).build();
    }
    @Bean static NewTopic eventDeadLetters(@Value("${adhya.events-topic}") String topic) {
        return TopicBuilder.name(topic + ".DLT").partitions(1).replicas(1).build();
    }
    @Bean(destroyMethod = "close") static Admin demoBroker(@Value("${spring.kafka.bootstrap-servers}") String bootstrap) {
        return Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,bootstrap));
    }

    @Scheduled(fixedDelay = 1700)
    void deliver() {
        var pending = clinical.db().sql("""
            SELECT id,partition_key,payload FROM event_outbox
            WHERE published_at IS NULL AND dead_lettered_at IS NULL AND retry_at <= now()
            ORDER BY created_at,id LIMIT 12
            """).query((rs, row) -> new Event(rs.getObject("id", UUID.class), rs.getString("partition_key"),
            rs.getString("payload"))).list();
        for (Event event : pending) {
            try {
                kafka.send(topic, event.key(), event.payload()).get(9, TimeUnit.SECONDS);
                clinical.db().sql("UPDATE event_outbox SET published_at=now() WHERE id=?")
                    .param(event.id()).update();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception unavailable) {
                clinical.db().sql("""
                    UPDATE event_outbox SET attempts=attempts+1,retry_at=now()+interval '15 seconds',
                     dead_lettered_at=CASE WHEN attempts >= 9 THEN now() ELSE NULL END WHERE id=?
                    """).param(event.id()).update();
                LoggerFactory.getLogger(getClass()).warn("Delivery of clinical event {} deferred", event.id());
                return;
            }
        }
    }

    int pending() {
        return clinical.db().sql("SELECT count(*) FROM event_outbox WHERE published_at IS NULL AND dead_lettered_at IS NULL")
            .query(Integer.class).single();
    }

    int deadLetters() {
        return clinical.db().sql("SELECT count(*) FROM event_outbox WHERE dead_lettered_at IS NOT NULL")
            .query(Integer.class).single();
    }

    boolean brokerReady() {
        try {
            return !broker.describeCluster(new DescribeClusterOptions().timeoutMs(1200)).nodes()
                .get(1400, TimeUnit.MILLISECONDS).isEmpty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception unavailable) {
            return false;
        }
    }

    private record Event(UUID id, String key, String payload) {}
}
