package it.tlom.party;

public record
    Party(String id, String name, String createdByPlayerId, String createdAt, String revision, String joinCode) {}
