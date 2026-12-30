package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.IndexModel;
import com.thinklab.infrastructure.adapter.out.persistence.entity.OperationWindowEntity;
import com.thinklab.kit.data.DeclaredIndexes;
import jakarta.inject.Singleton;

import java.util.List;

/** The index of the list, which the kit creates at startup (kit ADR-018). The others are on {@link OperationWindowEntity}. */
@Singleton
public class OperationWindowIndexes implements DeclaredIndexes {

    @Override
    public String collection() {
        return OperationWindowRepositoryAdapter.COLLECTION_NAME;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(OperationWindowRepositoryAdapter.NEWEST_FIRST.index("organisationId"));
    }
}
