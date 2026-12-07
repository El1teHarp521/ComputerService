package ru.mirea.computerservice.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.domain.Client;
import ru.mirea.computerservice.backend.dto.ClientDtos.Card;
import ru.mirea.computerservice.backend.dto.ClientDtos.Input;
import ru.mirea.computerservice.backend.error.BadRequestException;
import ru.mirea.computerservice.backend.error.ConflictException;
import ru.mirea.computerservice.backend.error.NotFoundException;
import ru.mirea.computerservice.backend.repository.ClientRepository;
import ru.mirea.computerservice.backend.repository.RepairRequestRepository;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@Transactional
public class ClientService {
    private final ClientRepository clients;
    private final RepairRequestRepository requests;
    private final AuditService audit;

    public ClientService(ClientRepository clients, RepairRequestRepository requests, AuditService audit) {
        this.clients = clients;
        this.requests = requests;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Card> list(boolean activeOnly) {
        var rows = activeOnly ? clients.findByActiveTrueOrderByFullNameAscIdAsc() : clients.findAllByOrderByFullNameAscIdAsc();
        return rows.stream().map(ClientService::toCard).toList();
    }

    public Card create(Input input) {
        Client client = new Client(UUID.randomUUID(), Validation.personName(input.fullName()),
                Validation.phone(input.phone()), Validation.emailOrNull(input.email()));
        return save(client, "CLIENT_CREATED", "Создан клиент");
    }

    public Card update(UUID id, Input input) {
        Client client = lock(id, input.version());
        client.setFullName(Validation.personName(input.fullName()));
        client.setPhone(Validation.phone(input.phone()));
        String email = Validation.emailOrNull(input.email());
        if (!Objects.equals(client.getEmail(), email)) client.setEmailConfirmed(false);
        client.setEmail(email);
        return save(client, "CLIENT_UPDATED", "Изменены контакты клиента");
    }

    public void delete(UUID id) {
        Client client = requireForUpdate(id);
        if (requests.existsByClientId(id)) {
            throw new ConflictException("Нельзя удалить клиента: у него есть связанные заявки");
        }
        clients.delete(client);
        audit.record("CLIENT_DELETED", "CLIENT", id, "Удалён клиент", Map.of());
    }

    public Card active(UUID id, boolean active, long version) {
        Client client = lock(id, version);
        client.setActive(active);
        return save(client, "CLIENT_ACTIVE", "Изменена активность клиента");
    }

    public Card confirm(UUID id, boolean confirmed, long version) {
        Client client = lock(id, version);
        if (confirmed && client.getEmail() == null) throw new BadRequestException("У клиента отсутствует email");
        client.setEmailConfirmed(confirmed);
        return save(client, "CLIENT_EMAIL_CONFIRMED", "Изменена отметка проверки email");
    }

    private static Card toCard(Client client) {
        return new Card(client.getId(), client.getFullName(), client.getPhone(), client.getEmail(),
                client.isEmailConfirmed(), client.isActive(), client.getVersion());
    }

    private Client lock(UUID id, Long version) {
        Client client = requireForUpdate(id);
        Validation.version(version, client.getVersion());
        return client;
    }

    private Client requireForUpdate(UUID id) {
        return clients.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    private Card save(Client client, String event, String message) {
        Client saved = clients.saveAndFlush(client);
        audit.record(event, "CLIENT", saved.getId(), message, Map.of());
        return toCard(saved);
    }
}
