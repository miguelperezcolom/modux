package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Append-only event log for the event-sourced ${javaComment(aggregate.name)} aggregate. */
@Entity
@Table(name = "${jstr(aggregate.name?lower_case)}_event")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class ${aggregate.name}EventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "${jstr(aggregate.name?lower_case)}_event_seq_gen")
    @SequenceGenerator(
            name = "${jstr(aggregate.name?lower_case)}_event_seq_gen",
            sequenceName = "${jstr(aggregate.name?lower_case)}_event_sequence",
            allocationSize = 1
    )
    Long id;

    @Column(name = "aggregate_id")
    String aggregateId;

    @Column(name = "sequence_number")
    Long sequenceNumber;

    @Column(name = "event_type")
    String eventType;

    /** The event or saved state, as JSON or as an authenticated envelope. */
    @Column(name = "payload", columnDefinition = "text")
    String payload;

    @Column(name = "occurred_at")
    LocalDateTime occurredAt;

    /** The actor. Protected rows carry this inside the encrypted payload and leave this column null. */
    @Column(name = "recorded_by")
    String recordedBy;
}
