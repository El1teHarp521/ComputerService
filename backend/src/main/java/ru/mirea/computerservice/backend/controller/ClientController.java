package ru.mirea.computerservice.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import ru.mirea.computerservice.backend.dto.ClientDtos.*;
import ru.mirea.computerservice.backend.service.ClientService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/clients")
@SecurityRequirement(name = "bearerAuth")
public class ClientController {
    private final ClientService clients;

    public ClientController(ClientService clients) { this.clients = clients; }

    @GetMapping
    public List<Card> list(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return clients.list(activeOnly);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Card create(@Valid @RequestBody Input input) {
        return clients.create(input);
    }

    @PutMapping("/{id}")
    public Card update(@PathVariable UUID id, @Valid @RequestBody Input input) {
        return clients.update(id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Удалить клиента без заявок", description = "Доступно администратору.")
    @ApiResponse(responseCode = "204", description = "Клиент удалён")
    @ApiResponse(responseCode = "409", description = "У клиента есть связанные заявки, включая архивные")
    public void delete(@PathVariable UUID id) {
        clients.delete(id);
    }

    @PatchMapping("/{id}/active")
    public Card active(@PathVariable UUID id, @RequestParam boolean active, @RequestParam long version) {
        return clients.active(id, active, version);
    }

    @PatchMapping("/{id}/email-confirmed")
    public Card confirm(@PathVariable UUID id, @RequestParam boolean confirmed, @RequestParam long version) {
        return clients.confirm(id, confirmed, version);
    }
}
