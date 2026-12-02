package com.restaurante.backend.http;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.javalin.json.JavalinJackson;

/** Factoría centralizada de serialización JSON compatible con Javalin 7 y Jackson JavaTime. */
public final class FabricaJackson {

    private FabricaJackson() {
    }

    public static ObjectMapper crearObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        return mapper;
    }

    public static JavalinJackson crearJsonMapper(boolean usarVirtualThreads) {
        return new JavalinJackson(crearObjectMapper(), usarVirtualThreads);
    }
}
