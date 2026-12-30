package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.Filters;
import com.thinklab.domain.exception.WindowNotFoundException;
import com.thinklab.domain.model.OperationWindow;
import com.thinklab.domain.model.OperationWindow.WindowStatus;
import com.thinklab.domain.repository.OperationWindowRepository;
import com.thinklab.infrastructure.adapter.out.persistence.entity.OperationWindowEntity;
import com.thinklab.kit.data.ListOrder;
import com.thinklab.kit.data.MongoPages;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import jakarta.inject.Singleton;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Micronaut Data Mongo Repository Adapter.
 * Implements the pure Domain Port using the AOT-generated {@link OperationWindowMongoRepository}.
 *
 * @author ThinkLab
 * @since 1.0
 */
@Singleton
public class OperationWindowRepositoryAdapter implements OperationWindowRepository {

    private static final Logger log = LoggerFactory.getLogger(OperationWindowRepositoryAdapter.class);
    static final String COLLECTION_NAME = "operation_windows";
    static final ListOrder<Document> NEWEST_FIRST = ListOrder.newestFirst("createdAt");

    private static final List<WindowStatus> ACTIVE_STATUSES = List.of(WindowStatus.SCHEDULED, WindowStatus.IN_PROGRESS);

    private final OperationWindowMongoRepository repository;
    private final ServiceDatabase database;

    public OperationWindowRepositoryAdapter(OperationWindowMongoRepository repository, ServiceDatabase database) {
        this.repository = Objects.requireNonNull(repository, "Infrastructure constraint violated: OperationWindowMongoRepository cannot be null.");
        this.database = Objects.requireNonNull(database, "Infrastructure constraint violated: ServiceDatabase cannot be null.");
    }

    @Override
    public Mono<OperationWindow> create(OperationWindow window) {
        log.debug("[PERSISTENCE] Creating OperationWindow Aggregate: {}", window.getId());

        return repository.save(OperationWindowEntity.fromDomain(window))
                .map(OperationWindowEntity::toDomain);
    }

    @Override
    public Mono<OperationWindow> findById(UUID id, UUID organisationId) {
        log.debug("[PERSISTENCE] Fetching OperationWindow Aggregate by ID: {}", id);

        return repository.findByIdAndOrganisationId(id, organisationId).map(OperationWindowEntity::toDomain);
    }

    @Override
    public Mono<Page<OperationWindow>> findAllByOrganisationId(UUID organisationId, WindowStatus status, UUID assetId, PageRequest part) {
        log.debug("[PERSISTENCE] Listing OperationWindows for Organisation: {} [status={}] [asset={}]", organisationId, status, assetId);

        List<Bson> filters = new ArrayList<>();
        filters.add(Filters.eq("organisationId", organisationId));
        if (status != null) {
            filters.add(Filters.eq("status", status.name()));
        }
        if (assetId != null) {
            filters.add(Filters.eq("targetAssetIds", assetId));
        }

        return MongoPages.readMapped(database.collection(COLLECTION_NAME), Filters.and(filters), NEWEST_FIRST, part, repository::findByIdIn, OperationWindowEntity::id)
                .map(page -> page.map(OperationWindowEntity::toDomain));
    }

    @Override
    public Flux<OperationWindow> findActiveOverlapping(UUID organisationId, Instant startAt, Instant endAt) {
        log.debug("[PERSISTENCE] Fetching active windows of Organisation {} overlapping [{}, {})", organisationId, startAt, endAt);

        return repository
                .findByOrganisationIdAndStatusInAndStartAtLessThanAndEndAtGreaterThan(organisationId, ACTIVE_STATUSES, endAt, startAt)
                .map(OperationWindowEntity::toDomain);
    }

    @Override
    public Mono<Void> updateSchedule(UUID id, Instant startAt, Instant endAt) {
        log.debug("[PERSISTENCE] Updating schedule of OperationWindow {} to [{}, {})", id, startAt, endAt);

        return repository.findById(id)
                .switchIfEmpty(Mono.error(new WindowNotFoundException(id)))
                .flatMap(entity -> repository.update(entity.withSchedule(startAt, endAt)))
                .then();
    }

    @Override
    public Mono<Void> updateStatus(UUID id, WindowStatus status) {
        log.debug("[PERSISTENCE] Updating status of OperationWindow {} to {}", id, status);

        return repository.findById(id)
                .switchIfEmpty(Mono.error(new WindowNotFoundException(id)))
                .flatMap(entity -> repository.update(entity.withStatus(status)))
                .then();
    }
}
