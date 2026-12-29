package com.thinklab.infrastructure.adapter.in.web.handler;

import com.thinklab.domain.exception.WindowCollisionException;
import com.thinklab.domain.service.WindowCollisionChecker.WindowConflict;
import com.thinklab.kit.domain.BusinessException;
import com.thinklab.kit.web.ProblemExtension;
import jakarta.inject.Singleton;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Adds the windows a requested one collides with (OPS-02) to the problem document, as the {@code conflicts} member. */
@Singleton
public class ConflictsProblemExtension implements ProblemExtension {

    @Override
    public Map<String, Object> membersFor(BusinessException exception) {
        return exception instanceof WindowCollisionException collision ? Map.of("conflicts", collision.getConflicts().stream().map(ConflictsProblemExtension::describe).toList()) : Map.of();
    }

    private static Map<String, Object> describe(WindowConflict conflict) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("windowId", conflict.windowId().toString());
        entry.put("title", conflict.title());
        entry.put("startAt", conflict.startAt().toString());
        entry.put("endAt", conflict.endAt().toString());
        entry.put("overlappingAssetIds", conflict.overlappingAssetIds().stream().map(UUID::toString).toList());
        return entry;
    }
}
