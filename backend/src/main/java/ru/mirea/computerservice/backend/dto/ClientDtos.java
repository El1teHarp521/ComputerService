package ru.mirea.computerservice.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class ClientDtos {
    private ClientDtos() {}

    public record Input(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Size(max = 40) String phone,
            @Size(max = 100) String email,
            Long version) {
        public Input {
            if (fullName != null) fullName = fullName.trim();
            if (phone != null) phone = phone.trim();
            if (email != null) email = email.isBlank() ? null : email.trim();
        }
    }

    public record Card(UUID id, String fullName, String phone, String email,
                       boolean emailConfirmed, boolean active, long version) {}
}
