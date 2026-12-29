package com.thinklab.domain.exception;

import com.thinklab.application.mapper.MaintenanceTicketMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServiceGuardsTest {

    @Test
    @DisplayName("the ticket not-found exception accepts a free-form message")
    void notFoundMessage() {
        assertEquals("gone", new MaintenanceTicketNotFoundException("gone").getMessage());
    }

    @Test
    @DisplayName("the ticket mapper is a non-instantiable utility")
    void mapperUtility() throws Exception {
        Constructor<MaintenanceTicketMapper> constructor = MaintenanceTicketMapper.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        InvocationTargetException thrown = assertThrows(InvocationTargetException.class, constructor::newInstance);

        assertInstanceOf(UnsupportedOperationException.class, thrown.getCause());
    }
}
