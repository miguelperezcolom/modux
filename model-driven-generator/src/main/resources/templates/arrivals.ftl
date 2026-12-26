package ${project.packageName}.${module.slug}.infra.in.arrival;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * How far what arrives has been read. What is missing «did not arrive in time» only when everything
 * published in that time has been read: after a stop, or with a queue to go through, it may already be
 * there, waiting to be read, however long ago that was by the clock.
 */
@Component("${module.slug}Arrivals")
public class Arrivals implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(Arrivals.class);

    /** The end of a topic written in transactions is never quite reached (its last mark is not a message). */
    private static final Duration STILL = Duration.ofMinutes(5);

    private record Seen(long position, Instant since) {}

    private final Environment environment;
    private final KafkaAdmin kafka;
    private final Map<String, Seen> seen = new ConcurrentHashMap<>();
    private Admin admin;

    public Arrivals(Environment environment, KafkaAdmin kafka) {
        this.environment = environment;
        this.kafka = kafka;
    }

    /**
     * Whether all that had been published by then in what these functions listen to has been read, by
     * whichever instance reads it. False too when it cannot be known: who asks can wait a little more.
     */
    public boolean readUntil(Instant then, String... functions) {
        try {
            for (var function : functions) {
                var binding = "spring.cloud.stream.bindings." + function + "-in-0.";
                var group = environment.getProperty(binding + "group");
                if (group == null) continue; // it keeps no position: it only hears what is published while it listens
                for (var topic : environment.getProperty(binding + "destination", function).split(",")) {
                    if (!readUntil(then, topic.trim(), group)) return false;
                }
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.debug("How far it has been read is not known", e);
            return false;
        }
    }

    private boolean readUntil(Instant then, String topic, String group) throws ExecutionException, InterruptedException {
        List<TopicPartition> partitions;
        try {
            partitions = admin().describeTopics(List.of(topic)).allTopicNames().get().get(topic).partitions().stream()
                    .map(p -> new TopicPartition(topic, p.partition())).toList();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UnknownTopicOrPartitionException) return true; // nothing was ever published
            throw e;
        }
        var read = admin().listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get();
        var first = offsets(partitions, OffsetSpec.earliest());
        var after = offsets(partitions, OffsetSpec.forTimestamp(then.toEpochMilli()));
        var end = offsets(partitions, OffsetSpec.latest());
        for (var partition : partitions) {
            // the first one published after that moment, or the end when there is none yet
            var until = after.get(partition).offset() >= 0 ? after.get(partition).offset() : end.get(partition).offset();
            var position = read.get(partition) == null ? first.get(partition).offset() : read.get(partition).offset();
            if (position >= until) continue;
            var now = Instant.now();
            var still = seen.merge(group + "/" + partition, new Seen(position, now), (a, b) -> a.position() == b.position() ? a : b);
            if (position < until - 1 || still.since().isAfter(now.minus(STILL))) return false;
        }
        return true;
    }

    private Map<TopicPartition, ListOffsetsResultInfo> offsets(List<TopicPartition> partitions, OffsetSpec which) throws ExecutionException, InterruptedException {
        return admin().listOffsets(partitions.stream().collect(Collectors.toMap(p -> p, p -> which))).all().get();
    }

    private synchronized Admin admin() {
        if (admin == null) {
            var settings = new HashMap<String, Object>(kafka.getConfigurationProperties());
            Binder.get(environment).bind("spring.cloud.stream.kafka.binder.configuration", Bindable.mapOf(String.class, String.class)).ifBound(settings::putAll);
            settings.put("default.api.timeout.ms", "5000");
            settings.put("request.timeout.ms", "3000");
            admin = Admin.create(settings);
        }
        return admin;
    }

    @Override
    public synchronized void destroy() {
        if (admin != null) admin.close(Duration.ofSeconds(2));
    }
}
