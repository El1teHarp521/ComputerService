package ru.mirea.computerservice.backend.domain;

public enum RequestStatus {
    NEW,
    DIAGNOSTICS,
    IN_PROGRESS,
    WAITING_PARTS,
    DONE,
    CANCELLED
}
