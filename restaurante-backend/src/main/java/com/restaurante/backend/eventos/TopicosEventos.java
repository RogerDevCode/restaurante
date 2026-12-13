package com.restaurante.backend.eventos;

/** Tópicos del bus de eventos; mismos nombres que usa el bus Swing {@code RefrescoVistas}. */
public final class TopicosEventos {

    public static final String PLATOS = "platos";
    public static final String CATEGORIAS = "categorias";
    public static final String SALAS = "salas";
    public static final String MESAS = "mesas";
    public static final String PEDIDOS = "pedidos";
    public static final String COMANDAS = "comandas";
    public static final String HISTORIAL = "historial";
    public static final String USUARIOS = "usuarios";
    public static final String CONFIGURACION = "configuracion";
    public static final String DASHBOARD = "dashboard";
    public static final String STOCK = "stock";

    private TopicosEventos() {
    }
}
