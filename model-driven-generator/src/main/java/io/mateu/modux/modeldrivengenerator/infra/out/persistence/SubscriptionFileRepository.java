package io.mateu.modux.modeldrivengenerator.infra.out.persistence;

import io.mateu.modux.modeldrivengenerator.application.out.repositories.SubscriptionRepository;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.Subscription;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionAction;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.subscription.vo.SubscriptionId;
import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionActionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SubscriptionFileRepository implements SubscriptionRepository {

    final ModelStore repository;

    @Override
    public Optional<Subscription> findById(SubscriptionId id) {
        return repository.findById(id.id(), SubscriptionEntity.class)
                .map(entity -> Subscription.load(
                        entity.id(),
                        entity.name(),
                        entity.eventName(),
                        entity.sourceService(),
                        entity.inputModelId(),
                        entity.topicName(),
                        entity.consumerGroup(),
                        entity.retryCount(),
                        entity.deadLetterTopic(),
                        toActions(entity.actions()),
                        entity.scalingStrategy(),
                        entity.filterExpression(),
                        entity.batchSize(), entity.batchTimeout(), entity.offsetResetStrategy(),
                        entity.consumerTimeout(),
                        entity.idempotencyEnabled(), entity.idempotencyKeyField()));
    }

    @Override
    public Subscription save(Subscription entity) {
        // what the domain Subscription does not model survives a save
        var existing = repository.findById(entity.getId().id(), SubscriptionEntity.class).orElse(null);
        repository.save(new SubscriptionEntity(
                entity.getId().id(),
                entity.getName().name(),
                entity.getEventName(),
                entity.getSourceService(),
                entity.getInputModelId(),
                entity.getTopicName(),
                entity.getConsumerGroup(),
                entity.getRetryCount(),
                entity.getDeadLetterTopic(),
                toActionEntities(entity.getActions(), existing),
                entity.getScalingStrategy() != null ? entity.getScalingStrategy().name() : null,
                entity.getFilterExpression(),
                entity.getBatchSize(), entity.getBatchTimeout(), entity.getOffsetResetStrategy(),
                entity.getConsumerTimeout(),
                entity.isIdempotencyEnabled(), entity.getIdempotencyKeyField(),
                existing != null ? existing.projectId() : null, existing != null ? existing.description() : null,
                existing != null ? existing.externalTableId() : null, existing != null && existing.includeExisting(),
                existing != null ? existing.ordering() : null));
        return entity;
    }

    @Override
    public void deleteAllById(List<SubscriptionId> selectedIds) {
        repository.deleteAllById(selectedIds.stream().map(SubscriptionId::id).toList(), SubscriptionEntity.class);
    }

    private List<SubscriptionAction> toActions(List<SubscriptionActionEntity> actions) {
        if (actions == null) return List.of();
        return actions.stream()
                .map(a -> new SubscriptionAction(a.id(), a.name(), a.type(),
                        a.useCaseId(), a.sagaId(), a.projectionId(), a.modelMappingId()))
                .toList();
    }

    private List<SubscriptionActionEntity> toActionEntities(List<SubscriptionAction> actions, SubscriptionEntity existing) {
        if (actions == null) return List.of();
        return actions.stream()
                .map(a -> {
                    // what this form does not show stays as it was
                    var before = existing == null || existing.actions() == null ? null
                            : existing.actions().stream().filter(x -> java.util.Objects.equals(x.id(), a.id())).findFirst().orElse(null);
                    return new SubscriptionActionEntity(a.id(), a.name(), a.type(),
                            a.useCaseId(), a.sagaId(), a.projectionId(), a.modelMappingId(),
                            before == null ? null : before.aggregateId(), before == null ? null : before.roles());
                })
                .toList();
    }
}
