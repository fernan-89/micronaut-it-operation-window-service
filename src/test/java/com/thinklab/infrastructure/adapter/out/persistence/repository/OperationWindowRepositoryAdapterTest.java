package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.domain.exception.WindowNotFoundException;
import com.thinklab.domain.model.OperationWindow;
import com.thinklab.domain.model.OperationWindow.WindowStatus;
import com.thinklab.domain.model.OperationWindow.WindowType;
import com.thinklab.infrastructure.adapter.out.persistence.entity.OperationWindowEntity;
import com.thinklab.kit.data.DeclaredIndexes;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.page.PageRequest;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.reactivestreams.Subscriber;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_SELF;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OperationWindowRepositoryAdapterTest {

    @Mock private OperationWindowMongoRepository repository;
    @Mock private ServiceDatabase database;

    private OperationWindowRepositoryAdapter adapter;
    private UUID organisationId;
    private UUID assetA;
    private UUID assetB;
    private Instant start;
    private Instant end;
    private OperationWindow window;
    private OperationWindowEntity entityA;
    private OperationWindowEntity entityB;

    @BeforeEach
    void setUp() {
        adapter = new OperationWindowRepositoryAdapter(repository, database);
        organisationId = UUID.randomUUID();
        assetA = UUID.randomUUID();
        assetB = UUID.randomUUID();
        start = Instant.now().plus(Duration.ofDays(1));
        end = start.plus(Duration.ofHours(1));
        window = OperationWindow.createNew(UUID.randomUUID(), organisationId, "Firmware", null, WindowType.PATCHING,
                Set.of(assetA), start, end, null, "planner");
        entityA = OperationWindowEntity.fromDomain(window);
        entityB = OperationWindowEntity.fromDomain(OperationWindow.createNew(UUID.randomUUID(), organisationId, "Other", null,
                WindowType.MIGRATION, Set.of(assetB), start, end, null, "planner"));
    }

    @Test
    @DisplayName("the constructor rejects a null collaborator")
    void constructor() {
        assertThrows(NullPointerException.class, () -> new OperationWindowRepositoryAdapter(null, database));
        assertThrows(NullPointerException.class, () -> new OperationWindowRepositoryAdapter(repository, null));
    }

    @Test
    @DisplayName("create maps the aggregate to an entity, saves it and maps the result back")
    void create() {
        when(repository.save(any(OperationWindowEntity.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        StepVerifier.create(adapter.create(window))
                .expectNextMatches(saved -> saved.getId().equals(window.getId()) && saved.getStatus() == WindowStatus.SCHEDULED)
                .verifyComplete();

        ArgumentCaptor<OperationWindowEntity> captor = ArgumentCaptor.forClass(OperationWindowEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(List.of(assetA), captor.getValue().targetAssetIds());
    }

    @Test
    @DisplayName("findById maps the entity, or completes empty")
    void findById() {
        when(repository.findByIdAndOrganisationId(window.getId(), window.getOrganisationId())).thenReturn(Mono.just(entityA)).thenReturn(Mono.empty());

        StepVerifier.create(adapter.findById(window.getId(), window.getOrganisationId()))
                .expectNextMatches(found -> found.getTitle().equals("Firmware"))
                .verifyComplete();
        StepVerifier.create(adapter.findById(window.getId(), window.getOrganisationId())).verifyComplete();
    }

    /** What the driver answers when it is asked which windows the part has. */
    @SuppressWarnings("unchecked")
    private MongoCollection<Document> part(OperationWindowEntity... read) {
        MongoCollection<Document> collection = mock(MongoCollection.class);
        FindPublisher<Document> found = mock(FindPublisher.class, RETURNS_SELF);
        doAnswer(call -> {
            Flux.fromArray(read).map(entity -> new Document("_id", entity.id()).append("createdAt", Date.from(entity.createdAt()))).subscribe(call.<Subscriber<Document>>getArgument(0));
            return null;
        }).when(found).subscribe(any());
        when(collection.find(any(Bson.class))).thenReturn(found);
        when(database.collection("operation_windows")).thenReturn(collection);
        return collection;
    }

    @Test
    @DisplayName("a part of the list is of the organisation, of one status or one asset only when it was asked, and comes in the order it was read")
    void findAll() {
        MongoCollection<Document> windows = part(entityB, entityA);
        when(repository.findByIdIn(List.of(entityB.id(), entityA.id()))).thenReturn(Flux.just(entityA, entityB));

        List<OperationWindow> read = adapter.findAllByOrganisationId(organisationId, WindowStatus.SCHEDULED, assetB, PageRequest.first()).block().items();
        adapter.findAllByOrganisationId(organisationId, null, null, PageRequest.first()).block();

        assertEquals(List.of(entityB.id(), entityA.id()), read.stream().map(OperationWindow::getId).toList());
        ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);
        verify(windows, times(2)).find(filter.capture());
        String full = filter.getAllValues().get(0).toString();
        assertTrue(full.contains(organisationId.toString()) && full.contains("SCHEDULED") && full.contains(assetB.toString()));
        String bare = filter.getAllValues().get(1).toString();
        assertTrue(bare.contains(organisationId.toString()) && !bare.contains("status") && !bare.contains("targetAssetIds"));
    }

    @Test
    @DisplayName("the indexes of the two lists are asked for")
    void indexes() {
        assertEquals("operation_windows", new OperationWindowIndexes().collection());
        assertEquals("maintenance_tickets", new MaintenanceTicketIndexes().collection());
        for (DeclaredIndexes declared : List.of(new OperationWindowIndexes(), new MaintenanceTicketIndexes())) {
            assertEquals(List.of("organisationId_1_createdAt_-1__id_-1"), declared.indexes().stream().map(index -> index.getOptions().getName()).toList());
        }
    }

    @Test
    @DisplayName("findActiveOverlapping asks for SCHEDULED/IN_PROGRESS windows with startAt < end and endAt > start")
    @SuppressWarnings("unchecked")
    void findActiveOverlapping() {
        when(repository.findByOrganisationIdAndStatusInAndStartAtLessThanAndEndAtGreaterThan(any(), any(), any(), any()))
                .thenReturn(Flux.just(entityA));

        StepVerifier.create(adapter.findActiveOverlapping(organisationId, start, end)).expectNextCount(1).verifyComplete();

        ArgumentCaptor<Collection<WindowStatus>> statuses = ArgumentCaptor.forClass(Collection.class);
        verify(repository).findByOrganisationIdAndStatusInAndStartAtLessThanAndEndAtGreaterThan(
                eq(organisationId), statuses.capture(), eq(end), eq(start));
        assertEquals(Set.of(WindowStatus.SCHEDULED, WindowStatus.IN_PROGRESS), Set.copyOf(statuses.getValue()));
    }

    @Test
    @DisplayName("updateSchedule rewrites only the interval, keeping status and version")
    void updateSchedule() {
        Instant newStart = start.plus(Duration.ofDays(1));
        Instant newEnd = newStart.plus(Duration.ofHours(2));
        when(repository.findById(window.getId())).thenReturn(Mono.just(entityA));
        when(repository.update(any(OperationWindowEntity.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        StepVerifier.create(adapter.updateSchedule(window.getId(), newStart, newEnd)).verifyComplete();

        ArgumentCaptor<OperationWindowEntity> captor = ArgumentCaptor.forClass(OperationWindowEntity.class);
        verify(repository).update(captor.capture());
        assertEquals(newStart, captor.getValue().startAt());
        assertEquals(newEnd, captor.getValue().endAt());
        assertEquals(WindowStatus.SCHEDULED, captor.getValue().status());
        assertTrue(captor.getValue().updatedAt().isAfter(entityA.updatedAt()) || captor.getValue().updatedAt().equals(entityA.updatedAt()));
    }

    @Test
    @DisplayName("updateStatus rewrites only the status")
    void updateStatus() {
        when(repository.findById(window.getId())).thenReturn(Mono.just(entityA));
        when(repository.update(any(OperationWindowEntity.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        StepVerifier.create(adapter.updateStatus(window.getId(), WindowStatus.CANCELLED)).verifyComplete();

        ArgumentCaptor<OperationWindowEntity> captor = ArgumentCaptor.forClass(OperationWindowEntity.class);
        verify(repository).update(captor.capture());
        assertEquals(WindowStatus.CANCELLED, captor.getValue().status());
        assertEquals(start, captor.getValue().startAt());
    }

    @Test
    @DisplayName("both updates fail with WindowNotFoundException when the window is missing and never write")
    void updatesFailWhenMissing() {
        UUID missing = UUID.randomUUID();
        when(repository.findById(missing)).thenReturn(Mono.empty());

        StepVerifier.create(adapter.updateSchedule(missing, start, end)).expectError(WindowNotFoundException.class).verify();
        StepVerifier.create(adapter.updateStatus(missing, WindowStatus.CANCELLED)).expectError(WindowNotFoundException.class).verify();

        verify(repository, never()).update(any(OperationWindowEntity.class));
    }
}
