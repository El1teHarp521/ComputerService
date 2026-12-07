package ru.mirea.computerservice.backend.service;

import jakarta.persistence.OptimisticLockException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import ru.mirea.computerservice.backend.error.BadRequestException;
import ru.mirea.computerservice.backend.error.ConflictException;
import ru.mirea.computerservice.backend.error.NotFoundException;

final class BatchFailure {
    private BatchFailure() {}

    static String message(RuntimeException error) {
        return switch (error) {
            case BadRequestException ex -> ex.getMessage();
            case ConflictException ex -> ex.getMessage();
            case NotFoundException ex -> ex.getMessage();
            case OptimisticLockingFailureException ex -> "Запись уже изменена";
            case OptimisticLockException ex -> "Запись уже изменена";
            case ConcurrencyFailureException ex -> "Конфликт одновременного изменения";
            case DataIntegrityViolationException ex -> "Конфликт данных при сохранении";
            default -> throw error;
        };
    }
}
